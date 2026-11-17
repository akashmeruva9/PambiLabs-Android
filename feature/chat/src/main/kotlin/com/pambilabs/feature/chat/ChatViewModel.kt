package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatUiState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
) {
    val canSend: Boolean get() = input.isNotBlank()
}

@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chat: ChatRepository,
    ) : ViewModel() {
        private val input = MutableStateFlow(savedStateHandle.get<String>("initialPrompt").orEmpty())

        val uiState: StateFlow<ChatUiState> =
            combine(chat.messages(), input) { messages, text ->
                ChatUiState(messages = messages, input = text)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatUiState())

        fun onInputChanged(text: String) {
            input.update { text }
        }

        fun onSend() {
            val text = input.value
            if (text.isBlank()) return
            // Clear at once so the field is ready for the next message; the outbox now owns delivery.
            input.update { "" }
            send(text)
        }

        /** Quick-action chips send their text directly, without touching what the user is typing. */
        fun onQuickAction(text: String) = send(text)

        fun onRetry(messageId: String) {
            viewModelScope.launch { chat.retry(messageId) }
        }

        private fun send(text: String) {
            viewModelScope.launch { chat.send(text) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
