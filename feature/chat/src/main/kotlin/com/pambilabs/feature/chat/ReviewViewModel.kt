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

        /** [done]: the user finished (paid, ordered or submitted); otherwise they backed out. */
        fun onFinish(done: Boolean) {
            val ready = state.value as? ReviewUiState.Ready ?: return
            state.value = ready.copy(sending = true, failed = false)
            viewModelScope.launch {
                state.value =
                    if (reviews.finish(
                            taskId,
                            done,
                        )
                    ) {
                        ReviewUiState.Finished
                    } else {
                        ready.copy(sending = false, failed = true)
                    }
            }
        }
    }
