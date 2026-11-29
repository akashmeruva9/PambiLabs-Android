package com.pambilabs.feature.health

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthEvents
import com.pambilabs.core.data.health.HealthLimits
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.Prescription
import com.pambilabs.core.data.health.ReadFailure
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.SpeechPart
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.feature.health.reminders.MedicineReminders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/** What the read-aloud panel shows. */
sealed interface SpeechState {
    data object Idle : SpeechState

    data object Loading : SpeechState

    /** [current] is the part being spoken, or null when it has finished (Replay is offered). */
    data class Speaking(
        val parts: List<SpeechPart>,
        val current: Int?,
        /** The server cannot speak: the words are shown instead. */
        val silent: Boolean = false,
    ) : SpeechState

    data class Failed(
        val error: HealthError,
    ) : SpeechState
}

enum class RxPhase { Loading, Reading, Failed, Checking, Confirmed, LoadError }

sealed interface RxEffect {
    data class OpenChat(
        val chatId: String,
    ) : RxEffect

    data object Closed : RxEffect
}

@Immutable
data class PrescriptionUiState(
    val id: String = "",
    val phase: RxPhase = RxPhase.Loading,
    val loadError: HealthError? = null,
    val failure: ReadFailure? = null,
    val slow: Boolean = false,
    val date: LocalDate? = null,
    val lines: List<EditableLine> = emptyList(),
    /** The line open in the edit sheet, by key; null when no sheet is open. */
    val editing: Long? = null,
    val confirmedAt: Instant? = null,
    /** Editing a confirmed list; saving it needs a new confirmation. */
    val changing: Boolean = false,
    val saving: Boolean = false,
    /** Tried to confirm with a line that has no medicine name: the empty names are marked. */
    val showMissing: Boolean = false,
    val message: HealthError? = null,
    val photoPath: String? = null,
    val speech: SpeechState = SpeechState.Idle,
    val ordering: Boolean = false,
    val confirmingDelete: Boolean = false,
    val effect: RxEffect? = null,
) {
    val canReorder: Boolean get() = lines.any { it.reorder == Reorder.Ok }

    /** The medicines Pambi may reorder, with strength, for the order message: "Pantocid 40 mg, Dolo 650 mg". */
    val orderMedicines: String
        get() =
            lines
                .filter { it.reorder == Reorder.Ok && it.medicine.isNotBlank() }
                .joinToString(", ") { "${it.medicine.trim()} ${it.strength.trim()}".trim() }

    val canConfirm: Boolean get() = lines.isNotEmpty() && lines.size <= HealthLimits.MAX_LINES && !saving
}

@HiltViewModel
class PrescriptionViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val repository: HealthRepository,
        private val reminders: MedicineReminders,
        private val photos: PrescriptionPhotos,
        private val chat: ChatRepository,
        private val player: AudioPlayer,
        events: HealthEvents,
    ) : ViewModel() {
        private val id: String = savedStateHandle.get<String>("id").orEmpty()
        private val state = MutableStateFlow(PrescriptionUiState(id = id, photoPath = photos.photoPath(id)))
        val uiState: StateFlow<PrescriptionUiState> = state.asStateFlow()

        private var nextKey = 0L
        private var saved: Prescription? = null
        private var polling: Job? = null
        private var speaking: Job? = null

        init {
            load()
            // The stream says when the photo has been read, so the screen does not wait for the next poll.
            viewModelScope.launch {
                events.prescriptionRead.filter { it == id }.collect {
                    if (state.value.phase ==
                        RxPhase.Reading
                    ) {
                        fetch()
                    }
                }
            }
        }

        fun load() {
            viewModelScope.launch {
                if (saved == null) state.update { it.copy(phase = RxPhase.Loading, loadError = null) }
                fetch()
            }
        }

        private suspend fun fetch() {
            when (val r = repository.prescription(id)) {
                is HealthResult.Success -> {
                    show(r.value)
                }

                is HealthResult.Failure -> {
                    if (saved == null) {
                        state.update { it.copy(phase = RxPhase.LoadError, loadError = r.error) }
                    } else if (state.value.phase != RxPhase.Reading) {
                        state.update { it.copy(message = r.error) }
                    }
                }
            }
        }

        private fun show(rx: Prescription) {
            saved = rx
            when (rx.status) {
                ReadStatus.Reading, ReadStatus.Unknown -> {
                    state.update { it.copy(phase = RxPhase.Reading, date = rx.date) }
                    poll()
                }

                ReadStatus.Failed -> {
                    if (rx.lines.isEmpty()) {
                        state.update { it.copy(phase = RxPhase.Failed, failure = rx.failure, date = rx.date) }
                    } else {
                        showLines(rx)
                    }
                }

                ReadStatus.Ready -> {
                    showLines(rx)
                }
            }
        }

        private fun showLines(rx: Prescription) {
            state.update {
                it.copy(
                    phase = if (rx.confirmed) RxPhase.Confirmed else RxPhase.Checking,
                    date = rx.date,
                    lines = rx.lines.map { line -> EditableLine.from(line, nextKey++) },
                    confirmedAt = rx.confirmedAt,
                    changing = false,
                    showMissing = false,
                    editing = null,
                )
            }
        }

        /** Every 2 seconds while Pambi reads (the contract's rhythm), until it is ready or has failed. */
        private fun poll() {
            if (polling?.isActive == true) return
            polling =
                viewModelScope.launch {
                    var rounds = 0
                    while (state.value.phase == RxPhase.Reading) {
                        delay(POLL_MS)
                        rounds++
                        if (rounds == SLOW_AFTER_ROUNDS) state.update { it.copy(slow = true) }
                        fetch()
                    }
                }
        }

        // --- checking ---

        fun onLineChanged(
            key: Long,
            change: LineChange,
        ) = state.update { s -> s.copy(lines = s.lines.map { if (it.key == key) it.apply(change) else it }) }

        /** A new, empty line, opened straight in the edit sheet so the user can type it. */
        fun onAddLine() =
            state.update { s ->
                if (s.lines.size >=
                    HealthLimits.MAX_LINES
                ) {
                    s
                } else {
                    val line = EditableLine(key = nextKey++)
                    s.copy(lines = s.lines + line, editing = line.key)
                }
            }

        fun onRemoveLine(key: Long) =
            state.update { s ->
                s.copy(lines = s.lines.filterNot { it.key == key }, editing = s.editing.takeUnless { it == key })
            }

        /** Opens the edit sheet for one line. */
        fun onEditLine(key: Long) =
            state.update { s -> if (s.lines.any { it.key == key }) s.copy(editing = key) else s }

        /** Closes the edit sheet. The changes are already in the list; nothing is saved until Confirm. */
        fun onEditDone() = state.update { it.copy(editing = null) }

        /** The photo could not be read: the user types the lines in from the paper. */
        fun onTypeLines() {
            val line = EditableLine(key = nextKey++)
            state.update { it.copy(phase = RxPhase.Checking, lines = listOf(line), editing = line.key) }
        }

        fun onChangeLines() = state.update { it.copy(phase = RxPhase.Checking, changing = true) }

        fun onCancelChanges() {
            saved?.let { showLines(it) }
        }

        /** The user's own tap on Confirm. Every line needs a medicine name; nothing else is filled in for them. */
        fun onConfirm() {
            val current = state.value
            if (!current.canConfirm) return
            if (current.lines.any { it.medicine.isBlank() }) {
                state.update { it.copy(showMissing = true) }
                return
            }
            state.update { it.copy(saving = true, message = null, editing = null) }
            viewModelScope.launch {
                when (val r = repository.save(id, current.lines.map { it.toEdit() }, confirm = true)) {
                    is HealthResult.Success -> {
                        state.update { it.copy(saving = false) }
                        showLines(r.value)
                        // Courses made from this prescription may have changed on the server.
                        reminders.sync()
                    }

                    is HealthResult.Failure -> {
                        state.update { it.copy(saving = false, message = r.error) }
                    }
                }
            }
        }

        // --- reading aloud ---

        /** [lang] is the app's language as "xx-IN". */
        fun onReadAloud(lang: String) {
            stopSpeaking()
            speaking =
                viewModelScope.launch {
                    state.update { it.copy(speech = SpeechState.Loading) }
                    val parts =
                        when (val r = repository.speech(id, lang)) {
                            is HealthResult.Success -> {
                                r.value
                            }

                            is HealthResult.Failure -> {
                                state.update { it.copy(speech = SpeechState.Failed(r.error)) }
                                return@launch
                            }
                        }
                    speak(parts, lang)
                }
        }

        fun onReplay(lang: String) {
            val current = state.value.speech as? SpeechState.Speaking ?: return onReadAloud(lang)
            stopSpeaking()
            speaking = viewModelScope.launch { speak(current.parts, lang) }
        }

        private suspend fun speak(
            parts: List<SpeechPart>,
            lang: String,
        ) {
            for ((index, part) in parts.withIndex()) {
                state.update { it.copy(speech = SpeechState.Speaking(parts, index)) }
                when (val audio = repository.speechAudio(id, part.n, lang)) {
                    is HealthResult.Success -> {
                        player.play(audio.value.bytes, audio.value.mimeType)
                    }

                    is HealthResult.Failure -> {
                        // The words are still shown; the user reads them.
                        state.update { it.copy(speech = SpeechState.Speaking(parts, null, silent = true)) }
                        return
                    }
                }
            }
            state.update { it.copy(speech = SpeechState.Speaking(parts, null)) }
        }

        fun onStopSpeaking() {
            stopSpeaking()
            state.update { s ->
                val speech = s.speech
                s.copy(speech = if (speech is SpeechState.Speaking) speech.copy(current = null) else SpeechState.Idle)
            }
        }

        private fun stopSpeaking() {
            speaking?.cancel()
            speaking = null
            player.stop()
        }

        // --- after confirming ---

        /**
         * Sends the reorder request as an ordinary chat message in a new chat, then opens it. Pambi stops at the
         * pharmacy's final page for the user to check and pay; nothing is bought here. [text] is the localised
         * message: the prescription's date and its medicines (see
         * [PrescriptionUiState.orderMedicines]), never the internal id; the backend finds the prescription itself.
         */
        fun onOrder(text: String) {
            val current = state.value
            if (current.phase != RxPhase.Confirmed || !current.canReorder || current.ordering) return
            state.update { it.copy(ordering = true) }
            viewModelScope.launch {
                val chatId = UUID.randomUUID().toString()
                chat.send(chatId, text)
                state.update { it.copy(ordering = false, effect = RxEffect.OpenChat(chatId)) }
            }
        }

        fun onDeleteClicked() = state.update { it.copy(confirmingDelete = true) }

        fun onDeleteDismissed() = state.update { it.copy(confirmingDelete = false) }

        fun onDeleteConfirmed() {
            state.update { it.copy(confirmingDelete = false, saving = true) }
            viewModelScope.launch {
                when (val r = repository.delete(id)) {
                    is HealthResult.Success -> {
                        photos.forget(id)
                        reminders.sync()
                        state.update { it.copy(saving = false, effect = RxEffect.Closed) }
                    }

                    is HealthResult.Failure -> {
                        state.update { it.copy(saving = false, message = r.error) }
                    }
                }
            }
        }

        fun onMessageShown() = state.update { it.copy(message = null) }

        fun onEffectHandled() = state.update { it.copy(effect = null) }

        override fun onCleared() {
            player.stop()
        }

        private companion object {
            const val POLL_MS = 2_000L
            const val SLOW_AFTER_ROUNDS = 30
        }
    }
