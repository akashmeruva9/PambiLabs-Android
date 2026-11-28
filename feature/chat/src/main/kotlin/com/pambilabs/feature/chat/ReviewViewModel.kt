package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.review.ReviewOpen
import com.pambilabs.core.data.review.ReviewPass
import com.pambilabs.core.data.review.ReviewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ReviewUiState {
    data object Loading : ReviewUiState

    data class Ready(
        val pass: ReviewPass,
        val sending: Boolean = false,
        val failed: Boolean = false,
    ) : ReviewUiState

    /** The review is over or was never open; nothing to show. */
    data object Closed : ReviewUiState

    data object Offline : ReviewUiState

    /** The user said done or cancelled, and the backend took it. */
    data object Finished : ReviewUiState
}

/** The final page of a task, opened in the app's own browser for the user to check, change and finish. */
@HiltViewModel
class ReviewViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val reviews: ReviewRepository,
    ) : ViewModel() {
        private val taskId: String = savedState.get<String>("taskId").orEmpty()
        private val state = MutableStateFlow<ReviewUiState>(ReviewUiState.Loading)
        val uiState: StateFlow<ReviewUiState> = state.asStateFlow()

        init {
            load()
        }

        fun onRetry() = load()

        private fun load() {
            state.value = ReviewUiState.Loading
            viewModelScope.launch {
                state.value =
                    when (val r = reviews.open(taskId)) {
                        is ReviewOpen.Ready -> ReviewUiState.Ready(r.pass)
                        ReviewOpen.Closed -> ReviewUiState.Closed
                        ReviewOpen.Offline -> ReviewUiState.Offline
                    }
            }
        }

        /**
         * The user closed the page, after paying or not. Pambi checks the site itself and tells them in the chat
         * whether the order went through, so the app never asks. [seenReference] is a government form's
         * acknowledgement number the app read on the portal's page.
         */
        fun onClose(seenReference: String? = null) {
            val ready = state.value as? ReviewUiState.Ready ?: return
            if (ready.sending) return
            state.value = ready.copy(sending = true, failed = false)
            viewModelScope.launch {
                state.value =
                    if (reviews.close(taskId, seenReference)) {
                        ReviewUiState.Finished
                    } else {
                        ready.copy(sending = false, failed = true)
                    }
            }
        }
    }
