package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.PaymentsPrompt
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.DEFAULT_CHAT
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.location.LocationExplained
import com.pambilabs.core.data.voice.VoiceRecorder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the microphone is doing. */
sealed interface VoiceState {
    data object Idle : VoiceState

    data class Recording(
        val seconds: Int,
    ) : VoiceState

    /** The recording is on its way to the backend. */
    data object Sending : VoiceState
}

/** Why a spoken message did not go, so the screen can say so in the user's language. */
enum class VoiceNotice { TooShort, NoConnection, Failed, MicUnavailable, PermissionDenied }

data class ChatUiState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val voice: VoiceState = VoiceState.Idle,
    val notice: VoiceNotice? = null,
    /** False until the user has been told why Pambi wants the location. Starts true so nothing flashes up early. */
    val locationExplained: Boolean = true,
) {
    /** The user has had the last word and Pambi has not answered yet: show that it is working on it. */
    val isThinking: Boolean get() = messages.isAwaitingReply()

    val canSend: Boolean get() = input.isNotBlank()
}

@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chat: ChatRepository,
        private val recorder: VoiceRecorder,
        private val location: LocationExplained,
        private val paymentsPrompt: PaymentsPrompt,
    ) : ViewModel() {
        /** Which chat this screen is: part of the route, so it survives the process being recreated. */
        private val chatId: String = savedStateHandle.get<String>("chatId") ?: DEFAULT_CHAT
        private val input = MutableStateFlow(savedStateHandle.get<String>("initialPrompt").orEmpty())
        private val voice = MutableStateFlow<VoiceState>(VoiceState.Idle)
        private val notice = MutableStateFlow<VoiceNotice?>(null)
        private var timer: Job? = null
        private val explained = MutableStateFlow(true)
        private val _showPaymentsPrompt = MutableStateFlow(false)

        /** Offer once, on a new chat, to save a UPI ID so Pambi can pay without asking. */
        val showPaymentsPrompt: StateFlow<Boolean> = _showPaymentsPrompt.asStateFlow()

        init {
            viewModelScope.launch { explained.value = location.isExplained() }
            // Only this chat's replies are spoken while it is on screen.
            chat.setActiveChat(chatId)
        }

        val uiState: StateFlow<ChatUiState> =
            combine(
                chat.messages(chatId),
                input,
                voice,
                notice,
                explained,
            ) { messages, text, voiceState, voiceNotice, known ->
                ChatUiState(
                    messages = messages,
                    input = text,
                    voice = voiceState,
                    notice = voiceNotice,
                    locationExplained = known,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatUiState())

        /** Looks again, e.g. when the user comes back from setting up payments. */
        fun refreshPaymentsPrompt() {
            viewModelScope.launch { _showPaymentsPrompt.value = paymentsPrompt.shouldShow() }
        }

        fun onPaymentsPromptDismissed() {
            _showPaymentsPrompt.value = false
            viewModelScope.launch { paymentsPrompt.dismiss() }
        }

        fun onInputChanged(text: String) {
            notice.value = null
            input.update { text }
        }

        fun onSend() {
            val text = input.value
            if (text.isBlank()) return
            chat.stopSpeaking()
            // Clear at once so the field is ready for the next message; the outbox now owns delivery.
            input.update { "" }
            send(text)
        }

        fun onRetry(messageId: String) {
            viewModelScope.launch { chat.retry(messageId) }
        }

        /** The microphone was tapped and the permission is granted: start listening. */
        fun onMicTapped() {
            if (voice.value != VoiceState.Idle) return
            chat.stopSpeaking() // the user's turn: Pambi stops talking
            notice.value = null
            if (!recorder.start()) {
                notice.value = VoiceNotice.MicUnavailable
                return
            }
            voice.value = VoiceState.Recording(0)
            timer =
                viewModelScope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(TICK_MS)
                        elapsed += TICK_MS
                        if (elapsed >= VoiceRecorder.MAX_MILLIS) {
                            // The speech service takes 30 seconds at most, so send what there is.
                            onStopRecording()
                            return@launch
                        }
                        voice.value = VoiceState.Recording((elapsed / TICK_MS).toInt())
                    }
                }
        }

        /** The user has been told why the location is wanted; whatever they answered, do not ask again. */
        fun onLocationExplained() {
            explained.value = true
            viewModelScope.launch { location.markExplained() }
        }

        fun onPermissionDenied() {
            notice.value = VoiceNotice.PermissionDenied
        }

        /** Stop listening and send what was said. */
        fun onStopRecording() {
            if (voice.value !is VoiceState.Recording) return
            timer?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                voice.value = VoiceState.Idle
                notice.value = VoiceNotice.TooShort
                return
            }
            voice.value = VoiceState.Sending
            viewModelScope.launch {
                notice.value =
                    when (chat.sendVoice(chatId, recording)) {
                        SendResult.Delivered -> null
                        SendResult.Retryable -> VoiceNotice.NoConnection
                        SendResult.Rejected -> VoiceNotice.Failed
                    }
                voice.value = VoiceState.Idle
            }
        }

        fun onCancelRecording() {
            timer?.cancel()
            recorder.cancel()
            voice.value = VoiceState.Idle
        }

        override fun onCleared() {
            recorder.cancel()
            chat.setActiveChat(null)
        }

        /** A one-tap answer, such as "I've paid" after paying in the merchant's app. */
        fun onQuickReply(text: String) {
            chat.stopSpeaking()
            send(text)
        }

        private fun send(text: String) {
            viewModelScope.launch { chat.send(chatId, text) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val TICK_MS = 1_000L
        }
    }
