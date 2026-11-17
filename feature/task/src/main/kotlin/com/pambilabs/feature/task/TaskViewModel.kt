package com.pambilabs.feature.task

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.task.TaskDetail
import com.pambilabs.core.data.task.TaskRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TaskProblem { CouldNotSend, NoUpiApp, BadPaymentLink }

data class TaskUiState(
    val task: TaskDetail? = null,
    val isLoaded: Boolean = false,
    val isActing: Boolean = false,
    val problem: TaskProblem? = null,
)

@HiltViewModel
class TaskViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val tasks: TaskRepository,
    ) : ViewModel() {
        private val taskId: String = checkNotNull(savedStateHandle["taskId"])
        private val local = MutableStateFlow(Local())

        val uiState: StateFlow<TaskUiState> =
            combine(tasks.task(taskId), local) { task, local ->
                TaskUiState(task = task, isLoaded = true, isActing = local.isActing, problem = local.problem)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TaskUiState())

        fun onChoose(optionId: String) = act { tasks.chooseOption(taskId, optionId) }

        fun onCancel() = act { tasks.cancel(taskId) }

        /** The screen asks first, so a link that is not a plain UPI payment never reaches another app. */
        fun isPaymentLinkSafe(link: String): Boolean {
            val safe = isSafeUpiLink(link)
            if (!safe) local.update { it.copy(problem = TaskProblem.BadPaymentLink) }
            return safe
        }

        fun onNoUpiApp() = local.update { it.copy(problem = TaskProblem.NoUpiApp) }

        fun onProblemDismissed() = local.update { it.copy(problem = null) }

        private fun act(action: suspend () -> SendResult) {
            if (local.value.isActing) return
            local.update { it.copy(isActing = true, problem = null) }
            viewModelScope.launch {
                val result = action()
                local.update {
                    it.copy(
                        isActing = false,
                        problem = if (result == SendResult.Delivered) null else TaskProblem.CouldNotSend,
                    )
                }
            }
        }

        private data class Local(
            val isActing: Boolean = false,
            val problem: TaskProblem? = null,
        )

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
