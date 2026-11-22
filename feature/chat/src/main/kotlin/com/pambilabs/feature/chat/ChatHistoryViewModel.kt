package com.pambilabs.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.ChatSummary
import com.pambilabs.core.data.chat.DeleteResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Why a chat was not deleted, so the screen can say so in the user's language. */
enum class DeleteNotice { Busy, Offline }

data class ChatHistoryUiState(
    /** Today, Yesterday, the previous seven days and older, each newest first. */
    val groups: List<ChatGroup> = emptyList(),
    /** The chat the user is being asked to confirm deleting. */
    val deleting: ChatSummary? = null,
    val notice: DeleteNotice? = null,
    /** False until the history has been read once, so "no chats yet" is not flashed at the start. */
    val loaded: Boolean = false,
) {
    val isEmpty: Boolean get() = groups.isEmpty()
}

/** The past chats in the menu on the left. */
@HiltViewModel
class ChatHistoryViewModel
    @Inject
    constructor(
        private val chat: ChatRepository,
    ) : ViewModel() {
        private val deleting = MutableStateFlow<ChatSummary?>(null)
        private val notice = MutableStateFlow<DeleteNotice?>(null)

        val uiState: StateFlow<ChatHistoryUiState> =
            combine(chat.chats(), deleting, notice) { chats, asked, why ->
                ChatHistoryUiState(
                    groups = groupByRecency(chats, System.currentTimeMillis()),
                    deleting = asked,
                    notice = why,
                    loaded = true,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatHistoryUiState())

        fun onDeleteClicked(summary: ChatSummary) {
            notice.value = null
            deleting.value = summary
        }

        fun onDeleteDismissed() {
            deleting.value = null
        }

        /** [afterDeleted] is told which chat went, so the screen can leave it if it was the one being read. */
        fun onDeleteConfirmed(afterDeleted: (chatId: String) -> Unit) {
            val summary = deleting.value ?: return
            deleting.value = null
            viewModelScope.launch {
                val result = chat.deleteChat(summary.id)
                notice.value =
                    when (result) {
                        DeleteResult.Deleted -> null
                        DeleteResult.Busy -> DeleteNotice.Busy
                        DeleteResult.Offline -> DeleteNotice.Offline
                    }
                if (result == DeleteResult.Deleted) afterDeleted(summary.id)
            }
        }

        fun onNoticeShown() {
            notice.update { null }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
