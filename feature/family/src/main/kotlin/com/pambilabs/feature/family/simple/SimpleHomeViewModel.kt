package com.pambilabs.feature.family.simple

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.DEFAULT_CHAT
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.family.CallContact
import com.pambilabs.core.data.family.CallContactStore
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.WaitingTask
import com.pambilabs.core.data.family.WaitingTasksRepository
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.feature.family.FamilyClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

sealed interface SimpleVoice {
    data object Idle : SimpleVoice

    data class Listening(
        val seconds: Int,
    ) : SimpleVoice

    data object Sending : SimpleVoice
}

/** A message that stays on screen until the user taps OK: simple mode has no auto-dismissing toasts. */
sealed interface SimpleNotice {
    data class AskedFamily(
        val reached: Int,
    ) : SimpleNotice

    data class SosSent(
        val reached: Int,
    ) : SimpleNotice

    data object TooShort : SimpleNotice

    data object MicUnavailable : SimpleNotice

    data object PermissionDenied : SimpleNotice

    data object NoConnection : SimpleNotice

    data object VoiceFailed : SimpleNotice

    data class Failed(
        val error: FamilyError,
    ) : SimpleNotice
}

/** The last thing said to the owner: Pambi's reply, or a helper's ("From Riya"). */
data class LastReply(
    val text: String,
    /** The helper's name when a helper wrote it; null for Pambi. */
    val fromHelper: String?,
)

data class SimpleHomeUiState(
    val name: String = "",
    val voice: SimpleVoice = SimpleVoice.Idle,
    val speaking: Boolean = false,
    val lastReply: LastReply? = null,
    val waiting: List<WaitingTask> = emptyList(),
    /** Active helpers on the owner's side of a link. */
    val helpers: List<FamilyLink> = emptyList(),
    /** A helper added today whose 24-hour undo window is open: "Keep / Remove". */
    val undo: FamilyLink? = null,
    /** Code path: the wait is over and the owner must say yes again (or no). */
    val confirmDue: FamilyLink? = null,
    val suggestions: Int = 0,
    val contact: CallContact? = null,
    val notice: SimpleNotice? = null,
    val sosOpen: Boolean = false,
    val busy: Boolean = false,
    /** A number to open in the dialler, once. */
    val dial: String? = null,
) {
    val firstHelper: FamilyLink? get() = helpers.firstOrNull()
    val canRepeat: Boolean get() = lastReply != null
}

@HiltViewModel
class SimpleHomeViewModel
    @Inject
    constructor(
        private val chat: ChatRepository,
        private val recorder: VoiceRecorder,
        waitingTasks: WaitingTasksRepository,
        private val family: FamilyRepository,
        private val events: FamilyEvents,
        private val contacts: CallContactStore,
        private val account: AccountRepository,
        private val speaker: LocalSpeaker,
        private val clock: FamilyClock,
    ) : ViewModel() {
        private val local = MutableStateFlow(SimpleHomeUiState())
        private var timer: Job? = null

        init {
            // Replies to what the owner says here are spoken: this is the chat on screen.
            chat.setActiveChat(DEFAULT_CHAT)
            refresh()
            viewModelScope.launch { events.changes.collect { refresh() } }
            viewModelScope.launch {
                (account.profileName() as? AuthResult.Success)?.let { r -> local.update { it.copy(name = r.value) } }
            }
        }

        private val lastReply =
            chat.messages(DEFAULT_CHAT).map { messages ->
                messages
                    .lastOrNull { it.sender != Sender.User && !it.text.startsWith(VOICE_MARK) && it.text.isNotBlank() }
                    ?.let { LastReply(it.text, if (it.sender == Sender.Helper) it.senderName.orEmpty() else null) }
            }

        private val speaking = combine(chat.speaking, speaker.speaking) { a, b -> a || b }

        val uiState: StateFlow<SimpleHomeUiState> =
            combine(
                local,
                lastReply,
                waitingTasks.waiting(),
                contacts.contact,
                speaking,
            ) { s, reply, waiting, contact, talk ->
                s.copy(lastReply = reply, waiting = waiting, contact = contact, speaking = talk)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SimpleHomeUiState())

        /** Fetches the family state again: on open, on a family event, and when the user comes back to the screen. */
        fun refresh() {
            viewModelScope.launch {
                val links =
                    (family.links() as? FamilyResult.Success)?.value.orEmpty().filter {
                        it.role ==
                            LinkRole.Owner
                    }
                val now = clock.now()
                local.update {
                    it.copy(
                        helpers = links.filter { l -> l.state == LinkState.Active },
                        undo = links.firstOrNull { l -> l.undoOpen(now) },
                        confirmDue = links.firstOrNull { l -> l.confirmDue(now) },
                    )
                }
            }
            viewModelScope.launch {
                val count = (family.pendingProposals() as? FamilyResult.Success)?.value?.size ?: return@launch
                local.update { it.copy(suggestions = count) }
            }
        }

        /** Tap to talk, tap again to stop and send. Called once the microphone permission is granted. */
        fun onMicTap() {
            when (local.value.voice) {
                SimpleVoice.Idle -> startListening()
                is SimpleVoice.Listening -> stopAndSend()
                SimpleVoice.Sending -> Unit
            }
        }

        private fun startListening() {
            chat.stopSpeaking()
            speaker.stop()
            local.update { it.copy(notice = null) }
            if (!recorder.start()) {
                local.update { it.copy(notice = SimpleNotice.MicUnavailable) }
                return
            }
            local.update { it.copy(voice = SimpleVoice.Listening(0)) }
            timer =
                viewModelScope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(TICK_MS)
                        elapsed += TICK_MS
                        if (elapsed >= VoiceRecorder.MAX_MILLIS) {
                            stopAndSend()
                            return@launch
                        }
                        local.update { it.copy(voice = SimpleVoice.Listening((elapsed / TICK_MS).toInt())) }
                    }
                }
        }

        private fun stopAndSend() {
            timer?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                local.update { it.copy(voice = SimpleVoice.Idle, notice = SimpleNotice.TooShort) }
                return
            }
            local.update { it.copy(voice = SimpleVoice.Sending) }
            viewModelScope.launch {
                val notice =
                    when (chat.sendVoice(DEFAULT_CHAT, recording)) {
                        SendResult.Delivered -> null
                        SendResult.Retryable -> SimpleNotice.NoConnection
                        SendResult.Rejected -> SimpleNotice.VoiceFailed
                    }
                local.update { it.copy(voice = SimpleVoice.Idle, notice = notice) }
            }
        }

        fun onPermissionDenied() = local.update { it.copy(notice = SimpleNotice.PermissionDenied) }

        /** Says the last reply again: Pambi's own audio when there is one, otherwise the phone's voice reads it. */
        fun onRepeat(locale: Locale) {
            viewModelScope.launch {
                if (!chat.repeatLastSpoken()) uiState.value.lastReply?.let { speaker.speak(it.text, locale) }
            }
        }

        /** Reads the app's own words aloud (a confirmation, a notice). */
        fun speak(
            text: String,
            locale: Locale,
        ) = speaker.speak(text, locale)

        fun onAskFamily() {
            if (local.value.busy) return
            local.update { it.copy(busy = true, notice = null) }
            viewModelScope.launch {
                val notice =
                    when (val r = family.askForHelp()) {
                        is FamilyResult.Success -> SimpleNotice.AskedFamily(r.value)
                        is FamilyResult.Failure -> SimpleNotice.Failed(r.error)
                    }
                local.update { it.copy(busy = false, notice = notice) }
            }
        }

        fun onHelpTapped() = local.update { it.copy(sosOpen = true) }

        fun onSosDismissed() = local.update { it.copy(sosOpen = false) }

        /**
         * The owner said yes to "Are you okay? Calling Riya". Every helper is alerted and the dialler opens on the
         * chosen contact (the owner presses call). Nothing fires without this tap: there is no countdown.
         */
        fun onSosConfirmed() {
            val contact = uiState.value.contact
            local.update { it.copy(sosOpen = false, busy = true, dial = contact?.number) }
            viewModelScope.launch {
                val notice =
                    when (val r = family.sos()) {
                        is FamilyResult.Success -> SimpleNotice.SosSent(r.value)
                        is FamilyResult.Failure -> SimpleNotice.Failed(r.error)
                    }
                local.update { it.copy(busy = false, notice = notice) }
            }
        }

        fun onCall() {
            val number = uiState.value.contact?.number ?: return
            local.update { it.copy(dial = number) }
        }

        fun onDialNumber(number: String) = local.update { it.copy(dial = number) }

        fun onDialHandled() = local.update { it.copy(dial = null) }

        /** [read] looks the picked entry up (disk I/O), so it runs off the main thread. */
        fun onContactPicked(read: () -> CallContact?) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { read() }?.let { contacts.save(it) }
            }
        }

        fun onNoticeDismissed() = local.update { it.copy(notice = null) }

        fun onKeep(linkId: String) {
            viewModelScope.launch {
                when (val r = family.keep(linkId)) {
                    is FamilyResult.Success -> refresh()
                    is FamilyResult.Failure -> local.update { it.copy(notice = SimpleNotice.Failed(r.error)) }
                }
            }
        }

        /** Remove during the undo window: quiet, like any removal. */
        fun onRemove(linkId: String) {
            viewModelScope.launch {
                when (val r = family.end(linkId)) {
                    is FamilyResult.Success -> refresh()
                    is FamilyResult.Failure -> local.update { it.copy(notice = SimpleNotice.Failed(r.error)) }
                }
            }
        }

        override fun onCleared() {
            recorder.cancel()
            speaker.stop()
            chat.setActiveChat(null)
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val TICK_MS = 1_000L

            /** The backend shows back what it heard of a spoken message as "🎤 …": the owner's own words. */
            const val VOICE_MARK = "🎤"
        }
    }
