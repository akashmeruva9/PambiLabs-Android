package com.pambilabs.feature.chat.voice

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.DEFAULT_CHAT
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.feature.chat.activity.isVoiceEcho
import com.pambilabs.feature.chat.activity.spokenText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject

/** Where a hands-free conversation is. [Off] means voice mode is closed. */
enum class VoicePhase {
    Off,
    Listening,
    Sending,
    Thinking,
    Speaking,

    /** Waiting for the user to tap Talk: after Stop, after silence, or after a problem. */
    Paused,

    /** A task needs the user's OK. Voice mode never gives it: the user opens the review and decides there. */
    NeedsYou,
}

enum class VoiceModeNotice { NothingHeard, NoConnection, Failed, MicUnavailable, SlowReply }

@Immutable
data class VoiceModeUiState(
    val phase: VoicePhase = VoicePhase.Off,
    /** Microphone loudness, 0..1, while listening. */
    val level: Float = 0f,
    /** The user's last words, as the backend heard them. */
    val heard: String? = null,
    /** Pambi's last reply. */
    val reply: String? = null,
    /** The newest Pambi message asks the user to check something; [reviewLink] opens it when there is one. */
    val needsYou: Boolean = false,
    val reviewLink: MessageLink? = null,
    val notice: VoiceModeNotice? = null,
) {
    val isOpen: Boolean get() = phase != VoicePhase.Off

    /** Something is going on that Stop would interrupt. */
    val isBusy: Boolean get() = phase in BUSY
}

private val BUSY = setOf(VoicePhase.Listening, VoicePhase.Sending, VoicePhase.Thinking, VoicePhase.Speaking)

/**
 * Hands-free conversation in a chat: Pambi listens, sends what was said as a voice message, speaks the reply, and
 * listens again. The end of speech is found by [SilenceDetector] (1.8 s of quiet, as in the bubble).
 *
 * Replies are spoken with the backend's own voice (Sarvam, the "audio" event that [ChatRepository] plays for the chat
 * on screen after a voice message). When no audio starts within [AUDIO_WAIT_MILLIS] (speech turned off on the server,
 * a reply too long to be spoken, a slow network), the phone's own text-to-speech reads it in the app's language.
 *
 * It never approves anything: when a reply needs the user's OK, the loop stops and the screen offers to open the
 * review, where the user decides with their own tap.
 */
@HiltViewModel
class VoiceModeViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chat: ChatRepository,
        private val recorder: VoiceRecorder,
        private val speaker: LocalSpeaker,
    ) : ViewModel() {
        private val chatId: String = savedStateHandle.get<String>("chatId") ?: DEFAULT_CHAT
        private val state = MutableStateFlow(VoiceModeUiState())
        val uiState: StateFlow<VoiceModeUiState> = state.asStateFlow()
        private var turn: Job? = null
        private var watch: Job? = null
        private var locale: Locale = Locale.getDefault()
        private var needsYouLine: String = ""

        /**
         * Opens voice mode and starts listening. Called once the microphone is allowed. [needsYouLine] is the app's
         * own sentence, said when a task needs the user's OK; [locale] is the app's language for the phone's voice.
         */
        fun onOpen(
            locale: Locale,
            needsYouLine: String,
        ) {
            if (state.value.isOpen) return
            this.locale = locale
            this.needsYouLine = needsYouLine
            state.value = VoiceModeUiState(phase = VoicePhase.Paused)
            watch =
                viewModelScope.launch {
                    chat.messages(chatId).collect { all ->
                        val last = all.lastOrNull { it.sender == Sender.Pambi && !it.isVoiceEcho() }
                        val needs = last?.needsYou() == true
                        state.update { it.copy(needsYou = needs, reviewLink = if (needs) last.link else null) }
                    }
                }
            start()
        }

        /** Talk again after a pause. */
        fun onTalk() {
            if (!state.value.isOpen || state.value.isBusy) return
            start()
        }

        /** Stops whatever is happening (listening, waiting, speaking) and waits for Talk. Nothing is sent. */
        fun onStop() {
            if (!state.value.isOpen) return
            halt()
            state.update { it.copy(phase = VoicePhase.Paused, level = 0f) }
        }

        /** Closes voice mode. The conversation stays in the chat. */
        fun onEnd() {
            if (!state.value.isOpen) return
            halt()
            watch?.cancel()
            watch = null
            state.value = VoiceModeUiState()
        }

        override fun onCleared() {
            if (state.value.isOpen) halt()
        }

        private fun halt() {
            turn?.cancel()
            turn = null
            recorder.cancel()
            chat.stopSpeaking()
            speaker.stop()
        }

        private fun start() {
            turn?.cancel()
            turn = viewModelScope.launch { converse() }
        }

        /** Listen, send, speak the reply, and again, until something needs the user. */
        private suspend fun converse() {
            while (true) {
                val said = hear() ?: return
                val before = chat.messages(chatId).first().mapTo(HashSet()) { it.id }
                state.update { it.copy(phase = VoicePhase.Sending, level = 0f) }
                val problem =
                    when (chat.sendVoice(chatId, said)) {
                        SendResult.Delivered -> null
                        SendResult.Retryable -> VoiceModeNotice.NoConnection
                        SendResult.Rejected -> VoiceModeNotice.Failed
                    }
                if (problem != null) return pause(problem)
                state.update { it.copy(phase = VoicePhase.Thinking) }
                val reply = awaitReply(before) ?: return pause(VoiceModeNotice.SlowReply)
                state.update { it.copy(phase = VoicePhase.Speaking, reply = reply.text) }
                speak(reply.text)
                val fresh = chat.messages(chatId).first().filter { it.id !in before }
                if (fresh.any { it.sender == Sender.Pambi && it.needsYou() }) {
                    state.update { it.copy(phase = VoicePhase.NeedsYou) }
                    if (needsYouLine.isNotBlank()) speaker.speak(needsYouLine, locale)
                    return
                }
            }
        }

        /** Listens until the user has finished speaking. Null when nothing usable was said (the phase is then set). */
        private suspend fun hear(): Recording? {
            chat.stopSpeaking() // the user's turn: Pambi stops talking
            speaker.stop()
            if (!recorder.start()) {
                pause(VoiceModeNotice.MicUnavailable)
                return null
            }
            state.update { it.copy(phase = VoicePhase.Listening, level = 0f, notice = null) }
            val detector = SilenceDetector(noSpeechMillis = NO_SPEECH_MILLIS)
            var elapsed = 0L
            while (true) {
                delay(POLL_MILLIS)
                elapsed += POLL_MILLIS
                val level = recorder.level()
                state.update { it.copy(level = (level / LOUD).coerceIn(0f, 1f)) }
                when (detector.feed(level, elapsed)) {
                    SilenceDetector.Verdict.Continue -> {
                        Unit
                    }

                    SilenceDetector.Verdict.Done -> {
                        break
                    }

                    SilenceDetector.Verdict.NothingSaid -> {
                        recorder.cancel()
                        pause(VoiceModeNotice.NothingHeard)
                        return null
                    }
                }
            }
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                pause(VoiceModeNotice.NothingHeard)
                return null
            }
            return recording
        }

        /** Pambi's first answer after [before]; shows what the backend heard on the way. Null if none came in time. */
        private suspend fun awaitReply(before: Set<String>): ChatMessage? =
            withTimeoutOrNull(REPLY_WAIT_MILLIS) {
                chat
                    .messages(chatId)
                    .map { all ->
                        val fresh = all.filter { it.id !in before }
                        fresh.lastOrNull { it.isVoiceEcho() }?.let { echo ->
                            state.update { it.copy(heard = echo.spokenText()) }
                        }
                        fresh.firstOrNull { it.sender == Sender.Pambi && !it.isVoiceEcho() && it.text.isNotBlank() }
                    }.filterNotNull()
                    .first()
            }

        /** Waits for the backend's spoken reply to end; without one, the phone reads [text] in the app language. */
        private suspend fun speak(text: String) {
            val backend = withTimeoutOrNull(AUDIO_WAIT_MILLIS) { chat.speaking.first { it } } != null
            if (backend) {
                // A reply can come in more than one piece: wait until the speaking has really stopped.
                do {
                    withTimeoutOrNull(MAX_SPEAK_MILLIS) { chat.speaking.first { !it } }
                    delay(SETTLE_MILLIS)
                } while (chat.speaking.first())
                return
            }
            val words = forSpeaking(text)
            if (words.isBlank()) return
            speaker.speak(words, locale)
            val started = withTimeoutOrNull(LOCAL_START_MILLIS) { speaker.speaking.first { it } } != null
            if (started) withTimeoutOrNull(MAX_SPEAK_MILLIS) { speaker.speaking.first { !it } }
        }

        private fun pause(notice: VoiceModeNotice) {
            state.update { it.copy(phase = VoicePhase.Paused, level = 0f, notice = notice) }
        }

        internal companion object {
            const val POLL_MILLIS = 100L

            /** Nothing said for this long after listening starts: stop and wait for Talk (saves battery). */
            const val NO_SPEECH_MILLIS = 10_000L

            /** How long Pambi's first answer may take before voice mode stops waiting (it still lands in the chat). */
            const val REPLY_WAIT_MILLIS = 45_000L

            /** How long to wait for the backend's spoken reply before the phone reads it instead. */
            const val AUDIO_WAIT_MILLIS = 7_000L
            const val LOCAL_START_MILLIS = 3_000L
            const val MAX_SPEAK_MILLIS = 90_000L
            const val SETTLE_MILLIS = 700L

            /** Loudness at which the level shows full. */
            const val LOUD = 12_000f

            /** The phone reads at most this much of a long reply; the rest is on screen. */
            const val MAX_LOCAL_CHARS = 400
        }
    }

private val ReviewKinds = setOf(LinkKind.Review, LinkKind.SecurePage, LinkKind.MerchantApp)

/** Pambi is waiting for the user to check something: a review, a take-over, or paying in the merchant's app. */
internal fun ChatMessage.needsYou(): Boolean =
    sender == Sender.Pambi && (task?.status == TaskStatus.NeedsYou || link?.kind in ReviewKinds)

/** A reply as the phone's voice reads it: no markdown marks, and at most a few sentences of a long one. */
internal fun forSpeaking(text: String): String {
    val plain = text.replace(Regex("[*_`#>]"), "").replace(Regex("\\s+"), " ").trim()
    if (plain.length <= VoiceModeViewModel.MAX_LOCAL_CHARS) return plain
    val cut = plain.take(VoiceModeViewModel.MAX_LOCAL_CHARS)
    val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?', '।'))
    return if (end > 0) cut.substring(0, end + 1) else cut
}
