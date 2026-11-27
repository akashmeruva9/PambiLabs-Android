package com.pambilabs.feature.health

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthLimits
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.core.data.health.ReminderProposal
import com.pambilabs.core.data.health.SkippedLine
import com.pambilabs.feature.health.reminders.MedicineReminders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

/** One proposal while the user edits its times. */
@Immutable
data class ProposalEdit(
    val proposal: ReminderProposal,
    val times: List<LocalTime>,
    val include: Boolean = true,
)

@Immutable
data class ScheduleUiState(
    val loading: Boolean = true,
    val loadError: HealthError? = null,
    val proposals: List<ProposalEdit> = emptyList(),
    val skipped: List<SkippedLine> = emptyList(),
    val courses: List<MedicineCourse> = emptyList(),
    val saving: Boolean = false,
    val busyCourses: Set<String> = emptySet(),
    val confirmingDelete: MedicineCourse? = null,
    val message: HealthError? = null,
    val remindersSet: Boolean = false,
) {
    val canTurnOn: Boolean get() = !saving && proposals.any { it.include && it.times.isNotEmpty() }
}

@HiltViewModel
class ScheduleViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val repository: HealthRepository,
        private val reminders: MedicineReminders,
    ) : ViewModel() {
        private val prescriptionId: String? = savedStateHandle.get<String>("prescriptionId")
        private val state = MutableStateFlow(ScheduleUiState())
        val uiState: StateFlow<ScheduleUiState> = state.asStateFlow()

        /** One key per line for this screen, so a retry after no answer never makes a second course. */
        private val keys = mutableMapOf<Int, String>()

        init {
            load()
        }

        fun load() {
            viewModelScope.launch {
                state.update { it.copy(loading = true, loadError = null) }
                val courses =
                    when (val r = reminders.sync()) {
                        is HealthResult.Success -> {
                            r.value
                        }

                        is HealthResult.Failure -> {
                            state.update { it.copy(loading = false, loadError = r.error) }
                            return@launch
                        }
                    }
                state.update { it.copy(courses = courses) }
                val id = prescriptionId
                if (id == null) {
                    state.update { it.copy(loading = false) }
                    return@launch
                }
                when (val plan = repository.reminderPlan(id)) {
                    is HealthResult.Success -> {
                        // A line that already has reminders is not offered again.
                        val done = courses.filter { it.prescriptionId == id }.map { it.line }.toSet()
                        state.update {
                            it.copy(
                                loading = false,
                                proposals =
                                    plan.value.proposals
                                        .filter { p -> p.line !in done && p.times.isNotEmpty() }
                                        .map { p -> ProposalEdit(p, p.times) },
                                skipped = plan.value.skipped,
                            )
                        }
                    }

                    is HealthResult.Failure -> {
                        state.update { it.copy(loading = false, message = plan.error) }
                    }
                }
            }
        }

        fun onTimeChanged(
            line: Int,
            index: Int,
            time: LocalTime,
        ) = editProposal(line) { p ->
            val times = p.times.toMutableList().also { if (index in it.indices) it[index] = time }
            p.copy(times = times.distinct().sorted())
        }

        fun onTimeAdded(
            line: Int,
            time: LocalTime,
        ) = editProposal(line) { p ->
            if (p.times.size >= HealthLimits.MAX_TIMES) p else p.copy(times = (p.times + time).distinct().sorted())
        }

        fun onTimeRemoved(
            line: Int,
            index: Int,
        ) = editProposal(line) { p -> p.copy(times = p.times.filterIndexed { i, _ -> i != index }) }

        fun onIncludeChanged(
            line: Int,
            include: Boolean,
        ) = editProposal(line) { it.copy(include = include) }

        private fun editProposal(
            line: Int,
            change: (ProposalEdit) -> ProposalEdit,
        ) = state.update { s ->
            s.copy(proposals = s.proposals.map { if (it.proposal.line == line) change(it) else it })
        }

        /** The user's own tap on "Turn on reminders": one course per included line, each with its own key. */
        fun onTurnOn() {
            val id = prescriptionId ?: return
            val chosen = state.value.proposals.filter { it.include && it.times.isNotEmpty() }
            if (chosen.isEmpty() || state.value.saving) return
            state.update { it.copy(saving = true, message = null) }
            viewModelScope.launch {
                var failure: HealthError? = null
                val left = mutableListOf<ProposalEdit>()
                for (edit in chosen) {
                    val p = edit.proposal
                    val key = keys.getOrPut(p.line) { UUID.randomUUID().toString() }
                    when (val r = repository.addMedicine(key, id, p.line, edit.times, p.startDate, p.endDate)) {
                        is HealthResult.Success -> {
                            keys.remove(p.line)
                        }

                        is HealthResult.Failure -> {
                            failure = failure ?: r.error
                            left += edit
                        }
                    }
                }
                val courses = (reminders.sync() as? HealthResult.Success)?.value ?: state.value.courses
                state.update { s ->
                    s.copy(
                        saving = false,
                        courses = courses,
                        proposals = s.proposals.filter { it in left || !it.include },
                        message = failure,
                        remindersSet = failure == null,
                    )
                }
            }
        }

        fun onPausedChanged(
            course: MedicineCourse,
            paused: Boolean,
        ) = changeCourse(course) { repository.setPaused(course.id, paused) }

        fun onDeleteClicked(course: MedicineCourse) = state.update { it.copy(confirmingDelete = course) }

        fun onDeleteDismissed() = state.update { it.copy(confirmingDelete = null) }

        fun onDeleteConfirmed() {
            val course = state.value.confirmingDelete ?: return
            state.update { it.copy(confirmingDelete = null) }
            changeCourse(course) { repository.deleteMedicine(course.id) }
        }

        private fun changeCourse(
            course: MedicineCourse,
            call: suspend () -> HealthResult<*>,
        ) {
            if (course.id in state.value.busyCourses) return
            state.update { it.copy(busyCourses = it.busyCourses + course.id) }
            viewModelScope.launch {
                val error = (call() as? HealthResult.Failure)?.error
                // The alarms follow the server's list after every change.
                val courses = (reminders.sync() as? HealthResult.Success)?.value ?: state.value.courses
                state.update { it.copy(busyCourses = it.busyCourses - course.id, courses = courses, message = error) }
            }
        }

        fun onMessageShown() = state.update { it.copy(message = null, remindersSet = false) }
    }
