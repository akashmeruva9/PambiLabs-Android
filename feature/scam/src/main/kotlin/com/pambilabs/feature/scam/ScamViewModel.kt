package com.pambilabs.feature.scam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.scam.ScamAudio
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamImage
import com.pambilabs.core.data.scam.ScamMedium
import com.pambilabs.core.data.scam.ScamReportError
import com.pambilabs.core.data.scam.ScamReportPortal
import com.pambilabs.core.data.scam.ScamReportRequest
import com.pambilabs.core.data.scam.ScamReportResult
import com.pambilabs.core.data.scam.ScamRepository
import com.pambilabs.core.data.scam.ScamResult
import com.pambilabs.core.data.scam.ScamSource
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.i18n.LocaleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/** Where the screen is: typing the message, waiting for Pambi, the verdict, or a problem to recover from. */
enum class ScamPhase { Editing, Checking, Result, Failed }

data class ScamUiState(
    val text: String = "",
    val image: ScamImage? = null,
    val readingImage: Boolean = false,
    val phase: ScamPhase = ScamPhase.Editing,
    val check: ScamCheck? = null,
    val error: ScamError? = null,
    /** The spoken summary is playing. */
    val speaking: Boolean = false,
    val blockGuideOpen: Boolean = false,
    /** The "Report it with Pambi" confirm sheet, while it is open. */
    val report: ReportDraft? = null,
    /** A report started: open this chat once, then call [ScamViewModel.onReportChatOpened]. */
    val openChat: String? = null,
    /** Opened from the bubble's "Report scam": the report sheet opens by itself once the check is here. */
    val reportWhenReady: Boolean = false,
) {
    val canCheck: Boolean get() = (text.isNotBlank() || image != null) && !readingImage && phase != ScamPhase.Checking
    val canListen: Boolean get() = check?.audioId != null
}

/**
 * What will be reported, as the user confirms or edits it. [chosen] is the row they tapped; with [moneyLost] the
 * report becomes the complaint text for cybercrime.gov.in instead, after a call to 1930.
 */
data class ReportDraft(
    val chosen: ScamReportPortal,
    val medium: ScamMedium,
    val sender: String,
    val link: String,
    val receivedOn: LocalDate,
    val today: LocalDate,
    val description: String,
    val moneyLost: Boolean = false,
    val amount: String = "",
    val transactionId: String = "",
    /** The checked screenshot can go with the report (saved to the user's Pambi files first). */
    val canAttach: Boolean = false,
    /** Off until the user turns it on: saving the screenshot is their choice, never pre-ticked. */
    val attach: Boolean = false,
    /** How the check showed the numbers (masked), so the user knows which one to type. */
    val maskedNumbers: List<String> = emptyList(),
    val busy: Boolean = false,
    val error: ScamReportError? = null,
) {
    val portal: ScamReportPortal get() = if (moneyLost) ScamReportPortal.NcrpComplaint else chosen

    /** Chakshu acts on the last 30 days only. */
    val earliest: LocalDate get() =
        if (portal ==
            ScamReportPortal.Chakshu
        ) {
            today.minusDays(CHAKSHU_DAYS)
        } else {
            today.minusYears(1)
        }

    val descriptionLength: Int get() = description.trim().length

    val canStart: Boolean
        get() {
            val p = portal
            val enough = descriptionLength in p.minDescription..p.maxDescription
            val who =
                if (p ==
                    ScamReportPortal.Chakshu
                ) {
                    sender.isNotBlank()
                } else {
                    sender.isNotBlank() || link.isNotBlank()
                }
            val medium = p != ScamReportPortal.Chakshu || medium != ScamMedium.Other
            return !busy && enough && who && medium && receivedOn in earliest..today
        }

    private companion object {
        const val CHAKSHU_DAYS = 30L
    }
}

/**
 * Scam Shield. The user shares or pastes a message or screenshot; Pambi answers with a verdict, the reasons and
 * what to do, and reads the summary out loud when the user has spoken replies on. Nothing is kept on the device:
 * the text, picture and audio live only in this screen's memory.
 */
@HiltViewModel
class ScamViewModel
    @Inject
    internal constructor(
        private val repository: ScamRepository,
        private val images: ScamImageReader,
        private val player: AudioPlayer,
        private val speakReplies: SpeakReplies,
        private val locales: LocaleManager,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ScamUiState())
        val uiState: StateFlow<ScamUiState> = _uiState.asStateFlow()

        private var source = ScamSource.Manual
        private var startedShare = false

        // Kept while the same input is retried, so a retry after no answer is the same request to the backend.
        private var idempotencyKey: String? = null
        private var audio: ScamAudio? = null
        private var speech: Job? = null

        // Kept while the same report is retried after no answer, so it is started once.
        private var reportKey: String? = null

        fun onTextChanged(text: String) {
            idempotencyKey = null
            _uiState.update { it.copy(text = text) }
        }

        fun onImagePicked(uri: String) {
            idempotencyKey = null
            _uiState.update { it.copy(readingImage = true) }
            viewModelScope.launch {
                val image = images.read(uri)
                _uiState.update {
                    if (image == null) {
                        it.copy(readingImage = false, phase = ScamPhase.Failed, error = ScamError.BadImage)
                    } else {
                        it.copy(readingImage = false, image = image)
                    }
                }
            }
        }

        fun onImageRemoved() {
            idempotencyKey = null
            _uiState.update { it.copy(image = null) }
        }

        /** What another app shared with Pambi. Checked at once: the user already asked by sharing. Once only. */
        fun onShared(
            text: String?,
            imageUri: String?,
        ) {
            if (startedShare) return
            startedShare = true
            source = ScamSource.ShareSheet
            _uiState.update { it.copy(text = text.orEmpty().take(MAX_TEXT)) }
            viewModelScope.launch {
                if (imageUri != null) {
                    _uiState.update { it.copy(readingImage = true) }
                    val image = images.read(imageUri)
                    _uiState.update { it.copy(readingImage = false, image = image) }
                    if (image == null && text.isNullOrBlank()) {
                        _uiState.update { it.copy(phase = ScamPhase.Failed, error = ScamError.BadImage) }
                        return@launch
                    }
                }
                if (_uiState.value.canCheck) check()
            }
        }

        /**
         * The bubble's "Report scam": the screen-help verdict [checkId] is opened here, and the report sheet then
         * opens on it ([ScamUiState.reportWhenReady]). Nothing is reported until the user confirms. Once only.
         */
        fun onOpenCheck(checkId: String) {
            if (startedShare) return
            startedShare = true
            viewModelScope.launch {
                _uiState.update { it.copy(phase = ScamPhase.Checking, error = null, check = null) }
                when (val r = repository.recent(checkId)) {
                    is ScamResult.Success -> {
                        _uiState.update { it.copy(phase = ScamPhase.Result, check = r.value, reportWhenReady = true) }
                    }

                    is ScamResult.Failure -> {
                        _uiState.update { it.copy(phase = ScamPhase.Failed, error = r.error) }
                    }
                }
            }
        }

        fun onCheck() {
            if (!_uiState.value.canCheck) return
            viewModelScope.launch { check() }
        }

        fun onRetry() = onCheck()

        /** Back to an empty form, for the next message. */
        fun onCheckAnother() {
            stopSpeaking()
            idempotencyKey = null
            audio = null
            source = ScamSource.Manual
            _uiState.value = ScamUiState()
        }

        /** From a problem screen back to the message, to change it. */
        fun onEdit() {
            _uiState.update { it.copy(phase = ScamPhase.Editing, error = null) }
        }

        fun onListen() {
            if (_uiState.value.speaking) {
                stopSpeaking()
                return
            }
            val id = _uiState.value.check?.audioId ?: return
            speech =
                viewModelScope.launch {
                    val clip = audio ?: repository.audio(id)?.also { audio = it } ?: return@launch
                    play(clip)
                }
        }

        fun onBlockGuide(open: Boolean) {
            _uiState.update { it.copy(blockGuideOpen = open) }
        }

        /**
         * Opens the confirm sheet for [portal], pre-filled from the check: the link as it was found (made
         * clickable again), today's date and [description], which the screen writes from the verdict's own words.
         * The full sender number is not known (the check masks it): the user types it.
         */
        fun onReportOpen(
            portal: ScamReportPortal,
            description: String,
        ) {
            val check = _uiState.value.check ?: return
            if (check.checkId.isBlank()) return
            reportKey = null
            val today = LocalDate.now()
            _uiState.update {
                it.copy(
                    reportWhenReady = false,
                    report =
                        ReportDraft(
                            chosen = portal,
                            medium =
                                if (check.foundNumbers.isEmpty() &&
                                    check.foundLinks.isEmpty()
                                ) {
                                    ScamMedium.Call
                                } else {
                                    ScamMedium.Sms
                                },
                            sender = "",
                            link =
                                check.foundLinks
                                    .firstOrNull()
                                    ?.let(::refang)
                                    .orEmpty(),
                            receivedOn = today,
                            today = today,
                            description = description.take(portal.maxDescription),
                            canAttach = it.image != null,
                            maskedNumbers = check.foundNumbers,
                        ),
                )
            }
        }

        fun onReportChange(change: (ReportDraft) -> ReportDraft) {
            reportKey = null
            _uiState.update { s -> s.copy(report = s.report?.let { change(it).copy(error = null) }) }
        }

        fun onReportDismiss() {
            if (_uiState.value.report?.busy == true) return
            reportKey = null
            _uiState.update { it.copy(report = null) }
        }

        /** Starts the report; on success the chat opens, where the live steps, the code box and the review are. */
        fun onReportStart() {
            val state = _uiState.value
            val draft = state.report ?: return
            val checkId = state.check?.checkId ?: return
            if (!draft.canStart) return
            val key = reportKey ?: UUID.randomUUID().toString().also { reportKey = it }
            _uiState.update { it.copy(report = draft.copy(busy = true, error = null)) }
            viewModelScope.launch {
                val request =
                    ScamReportRequest(
                        portal = draft.portal,
                        medium = draft.medium,
                        sender = draft.sender,
                        link = draft.link,
                        receivedOn = draft.receivedOn.toString(),
                        description = draft.description,
                        moneyLost = draft.moneyLost,
                        amount = draft.amount,
                        transactionId = draft.transactionId,
                    )
                val screenshot = if (draft.canAttach && draft.attach) state.image else null
                when (val r = repository.report(key, checkId, request, screenshot)) {
                    is ScamReportResult.Started -> {
                        reportKey = null
                        _uiState.update { it.copy(report = null, openChat = r.value.chatId) }
                    }

                    is ScamReportResult.Failed -> {
                        if (r.error != ScamReportError.Network) reportKey = null
                        _uiState.update { s -> s.copy(report = s.report?.copy(busy = false, error = r.error)) }
                    }
                }
            }
        }

        fun onReportChatOpened() {
            _uiState.update { it.copy(openChat = null) }
        }

        override fun onCleared() {
            player.stop()
        }

        private suspend fun check() {
            val state = _uiState.value
            val key = idempotencyKey ?: UUID.randomUUID().toString().also { idempotencyKey = it }
            stopSpeaking()
            audio = null
            _uiState.update { it.copy(phase = ScamPhase.Checking, error = null, check = null) }
            val speak = runCatching { speakReplies.isEnabled() }.getOrDefault(false)
            val result =
                repository.check(
                    idempotencyKey = key,
                    text = state.text.take(MAX_TEXT),
                    image = state.image,
                    source = source,
                    language = locales.currentLanguage()?.tag,
                    speak = speak,
                )
            when (result) {
                is ScamResult.Success -> {
                    idempotencyKey = null
                    _uiState.update { it.copy(phase = ScamPhase.Result, check = result.value) }
                    // Speak first: the summary plays once by itself, and the Listen button replays it.
                    val id = result.value.audioId
                    if (speak && id != null) {
                        speech =
                            viewModelScope.launch {
                                val clip = repository.audio(id) ?: return@launch
                                audio = clip
                                play(clip)
                            }
                    }
                }

                is ScamResult.Failure -> {
                    // Only a check that may not have reached the server is retried under the same key.
                    if (result.error != ScamError.Network) idempotencyKey = null
                    _uiState.update { it.copy(phase = ScamPhase.Failed, error = result.error) }
                }
            }
        }

        private suspend fun play(clip: ScamAudio) {
            _uiState.update { it.copy(speaking = true) }
            try {
                player.play(clip.bytes, clip.mimeType)
            } finally {
                _uiState.update { it.copy(speaking = false) }
            }
        }

        private fun stopSpeaking() {
            speech?.cancel()
            speech = null
            player.stop()
            _uiState.update { it.copy(speaking = false) }
        }

        private companion object {
            const val MAX_TEXT = 4000
        }
    }

/** The link as the check showed it (hxxps://a[.]b) made into a real one, for the portal's form. */
internal fun refang(link: String): String =
    link
        .trim()
        .replace("[.]", ".")
        .replace("(.)", ".")
        .let { if (it.startsWith("hxxp", ignoreCase = true)) "http" + it.substring(HXXP) else it }

private const val HXXP = 4
