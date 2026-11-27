package com.pambilabs.feature.approval

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.WaitingTasksRepository
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.data.voice.LocalSpeaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** What happened when the owner asked family or said "Don't pay"; shown until the next action. */
sealed interface ApprovalHelpNotice {
    data class Asked(
        val reached: Int,
    ) : ApprovalHelpNotice

    data object NoHelpers : ApprovalHelpNotice

    data object Offline : ApprovalHelpNotice

    data object Failed : ApprovalHelpNotice
}

data class ApprovalHelpUiState(
    /** The first active family helper's name, for "Ask Riya"; empty when there is none or no name. */
    val helper: String = "",
    val busy: Boolean = false,
    val notice: ApprovalHelpNotice? = null,
    /** The owner said "Don't pay" and the task was stopped: leave the screen. */
    val declined: Boolean = false,
)

/**
 * The simple approval screen's extras, beside [ApprovalViewModel] (which alone signs and approves): reading the card
 * aloud, "Don't pay" (stops the task; always safe), and "Ask Riya" (a help request about this one task). None of
 * these can pay.
 */
@HiltViewModel
class ApprovalHelpViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val tasks: TaskRepository,
        private val waiting: WaitingTasksRepository,
        private val family: FamilyRepository,
        private val speaker: LocalSpeaker,
    ) : ViewModel() {
        private val taskId: String = checkNotNull(savedStateHandle["taskId"])
        private val state = MutableStateFlow(ApprovalHelpUiState())
        val uiState: StateFlow<ApprovalHelpUiState> = state.asStateFlow()

        init {
            viewModelScope.launch {
                val helper =
                    (family.links() as? FamilyResult.Success)
                        ?.value
                        ?.firstOrNull { it.role == LinkRole.Owner && it.state == LinkState.Active }
                        ?.let { it.label.ifBlank { it.other.name } }
                        .orEmpty()
                state.update { it.copy(helper = helper) }
            }
        }

        fun onAskFamily() {
            if (state.value.busy) return
            state.update { it.copy(busy = true, notice = null) }
            viewModelScope.launch {
                val backendTask = waiting.backendTaskId(taskId)
                val notice =
                    when (val r = family.askForHelp(taskId = backendTask)) {
                        is FamilyResult.Success -> {
                            ApprovalHelpNotice.Asked(r.value)
                        }

                        is FamilyResult.Failure -> {
                            when (r.error) {
                                FamilyError.NoHelpers -> ApprovalHelpNotice.NoHelpers
                                FamilyError.Network -> ApprovalHelpNotice.Offline
                                else -> ApprovalHelpNotice.Failed
                            }
                        }
                    }
                state.update { it.copy(busy = false, notice = notice) }
            }
        }

        /** "Don't pay": stops the task, so nothing is ordered or paid. */
        fun onDecline() {
            if (state.value.busy) return
            speaker.stop()
            state.update { it.copy(busy = true, notice = null) }
            viewModelScope.launch {
                when (tasks.cancel(taskId)) {
                    SendResult.Delivered -> state.update { it.copy(busy = false, declined = true) }
                    SendResult.Retryable -> state.update { it.copy(busy = false, notice = ApprovalHelpNotice.Offline) }
                    SendResult.Rejected -> state.update { it.copy(busy = false, notice = ApprovalHelpNotice.Failed) }
                }
            }
        }

        fun speak(
            text: String,
            locale: Locale,
        ) = speaker.speak(text, locale)

        fun stopSpeaking() = speaker.stop()

        override fun onCleared() = speaker.stop()
    }
