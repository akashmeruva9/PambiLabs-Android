package com.pambilabs.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.secret.SecretRequests
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** What the bottom bar shows besides the tabs. */
data class NavBarUiState(
    /** A task is waiting for the user (an answer, an approval, a code or a login): the Chat tab gets a dot. */
    val chatNeedsYou: Boolean = false,
)

/** Feeds the bottom bar from state the app already keeps on the device; it adds no network calls. */
@HiltViewModel
class NavBarViewModel
    @Inject
    constructor(
        chats: ChatRepository,
        secretRequests: SecretRequests,
    ) : ViewModel() {
        val state: StateFlow<NavBarUiState> =
            combine(chats.chats(), secretRequests.request) { list, request ->
                NavBarUiState(chatNeedsYou = request != null || list.any { it.status == TaskStatus.NeedsYou })
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NavBarUiState())

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
