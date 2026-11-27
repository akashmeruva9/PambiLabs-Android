package com.pambilabs.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineChanges
import com.pambilabs.core.data.routines.RoutineLimits
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutineSuggestion
import com.pambilabs.core.data.routines.RoutinesError
import com.pambilabs.core.data.routines.RoutinesRepository
import com.pambilabs.core.data.routines.RoutinesResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

/** The schedule kinds the editor offers. A kind the app does not know is kept as is and not offered. */
enum class ScheduleKind { Manual, Once, Daily, Weekdays, Weekly, Monthly }

/** A routine being made or changed in the sheet. Every schedule field is kept, so switching kinds loses nothing. */
data class RoutineEditor(
    /** Null for a new routine. */
    val id: String? = null,
    val chatId: String = "",
    val title: String = "",
    val prompt: String = "",
    val kind: ScheduleKind = ScheduleKind.Manual,
    val time: LocalTime = DEFAULT_TIME,
    val days: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY),
    val dayOfMonth: Int = 1,
    val date: LocalDate = LocalDate.MIN,
    /** Set when the routine has a schedule kind this app does not know: it is shown, never sent back. */
    val customKind: String? = null,
    val enabled: Boolean = true,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val confirmingDelete: Boolean = false,
    val error: RoutinesError? = null,
    /** Kept for a retry after no answer, so the backend does not create it twice; new after any other answer. */
    val attemptKey: String = UUID.randomUUID().toString(),
) {
    val isNew: Boolean get() = id == null

    /** The schedule to send; null for an unknown kind (left as it is) or a weekly one with no day chosen. */
    val schedule: RoutineSchedule?
        get() =
            if (customKind != null) {
                null
            } else {
                when (kind) {
                    ScheduleKind.Manual -> RoutineSchedule.Manual
                    ScheduleKind.Once -> RoutineSchedule.Once(date, time)
                    ScheduleKind.Daily -> RoutineSchedule.Daily(time)
                    ScheduleKind.Weekdays -> RoutineSchedule.Weekdays(time)
                    ScheduleKind.Weekly -> if (days.isEmpty()) null else RoutineSchedule.Weekly(days, time)
                    ScheduleKind.Monthly -> RoutineSchedule.Monthly(dayOfMonth, time)
                }
            }

    val titleOk: Boolean get() = title.trim().length in 1..RoutineLimits.MAX_TITLE
    val promptOk: Boolean get() = prompt.trim().length in RoutineLimits.MIN_PROMPT..RoutineLimits.MAX_PROMPT

    val canSave: Boolean
        get() = titleOk && promptOk && (customKind != null || schedule != null) && !isSaving && !isDeleting

    companion object {
        val DEFAULT_TIME: LocalTime = LocalTime.of(8, 0)
    }
}

/** A one-off note for the snackbar, cleared with [ExploreViewModel.onMessageShown]. */
sealed interface ExploreMessage {
    /** A run started; Pambi reports in [chatId]. */
    data class Started(
        val title: String,
        val chatId: String,
    ) : ExploreMessage

    /** The previous run is still going or waiting for the user. */
    data class Busy(
        val title: String,
        val chatId: String,
    ) : ExploreMessage

    /** Accepted, but not started: the user has started as many tasks today as allowed. It runs next time. */
    data class LimitReached(
        val title: String,
    ) : ExploreMessage

    data class Saved(
        val title: String,
    ) : ExploreMessage

    data class Deleted(
        val title: String,
    ) : ExploreMessage

    data class Failed(
        val error: RoutinesError,
    ) : ExploreMessage
}

/** The two halves of the tab. */
enum class ExploreTab { Routines, Discover }

/** What the routines list is narrowed to. [All] shows every group. */
enum class RoutineFilter { All, NeedsYou, Scheduled, Manual, Paused }

data class ExploreUiState(
    val today: LocalDate = LocalDate.MIN,
    val now: Instant = Instant.EPOCH,
    val routines: List<Routine> = emptyList(),
    /** True once the list was read at least once, so "none yet" can be told apart from "not loaded yet". */
    val loaded: Boolean = false,
    val isLoading: Boolean = false,
    /** Why the list could not be read; with [loaded] the old list stays on screen. */
    val loadError: RoutinesError? = null,
    val isOffline: Boolean = false,
    val suggestions: List<RoutineSuggestion> = emptyList(),
    /** Routines whose Run call is in flight. */
    val starting: Set<String> = emptySet(),
    val editor: RoutineEditor? = null,
    val message: ExploreMessage? = null,
    /** The tab the user picked; null until they pick one, and [selectedTab] decides. */
    val tab: ExploreTab? = null,
    val routineFilter: RoutineFilter = RoutineFilter.All,
    val routineQuery: String = "",
    val category: WorkflowCategory? = null,
    val catalogueQuery: String = "",
) {
    /** The tab on screen: the one picked, else Routines when there are some (or they are still loading), else Discover. */
    val selectedTab: ExploreTab
        get() = tab ?: if (loaded && routines.isEmpty()) ExploreTab.Discover else ExploreTab.Routines
}

@HiltViewModel
class ExploreViewModel
    @Inject
    constructor(
        private val repository: RoutinesRepository,
        private val network: NetworkMonitor,
        private val clock: Clock,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ExploreUiState(today = LocalDate.now(clock), now = clock.instant()))
        val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

        private var load: Job? = null

        /** Suggestions the user dismissed; they stay hidden until the app is closed. */
        private val dismissed = mutableSetOf<String>()

        /** A Run attempt's key per routine, kept after no answer so a second tap is not a second run. */
        private val runKeys = mutableMapOf<String, String>()

        init {
            viewModelScope.launch {
                network.isOnline.distinctUntilChanged().collect { online ->
                    val wasOffline = _uiState.value.isOffline
                    _uiState.update { it.copy(isOffline = !online) }
                    // Back online after a failed read: read again without waiting to be asked.
                    if (online && wasOffline && _uiState.value.loadError != null) refresh()
                }
            }
        }

        /** Reads the routines and suggestions again. Called each time the tab is shown, by pull-to-refresh and Retry. */
        fun refresh() {
            load?.cancel()
            _uiState.update {
                it.copy(isLoading = true, loadError = null, today = LocalDate.now(clock), now = clock.instant())
            }
            load =
                viewModelScope.launch {
                    val suggestions = launch { loadSuggestions() }
                    when (val r = repository.routines()) {
                        is RoutinesResult.Success -> {
                            _uiState.update { it.copy(routines = r.value, loaded = true, isLoading = false) }
                        }

                        is RoutinesResult.Failure -> {
                            _uiState.update { it.copy(isLoading = false, loadError = r.error) }
                        }
                    }
                    suggestions.join()
                }
        }

        private suspend fun loadSuggestions() {
            // Suggestions are a nice extra: a failure leaves the last ones and says nothing.
            val r = repository.suggestions()
            if (r is RoutinesResult.Success) {
                _uiState.update { it.copy(suggestions = r.value.filter { s -> s.prompt !in dismissed }) }
            }
        }

        fun onMessageShown() = _uiState.update { it.copy(message = null) }

        // --- tabs, filters and search; kept for as long as the app is open ---

        fun onTabSelected(tab: ExploreTab) = _uiState.update { it.copy(tab = tab) }

        fun onRoutineFilter(filter: RoutineFilter) = _uiState.update { it.copy(routineFilter = filter) }

        fun onRoutineQuery(text: String) = _uiState.update { it.copy(routineQuery = text.take(MAX_QUERY)) }

        fun onCategory(category: WorkflowCategory?) = _uiState.update { it.copy(category = category) }

        fun onCatalogueQuery(text: String) = _uiState.update { it.copy(catalogueQuery = text.take(MAX_QUERY)) }

        // --- one tap ---

        /** Runs the routine now. Pambi stops before paying or submitting, as in any chat task. */
        fun onRun(routine: Routine) {
            if (routine.id in _uiState.value.starting) return
            val key = runKeys.getOrPut(routine.id) { UUID.randomUUID().toString() }
            _uiState.update { it.copy(starting = it.starting + routine.id) }
            viewModelScope.launch {
                val r = repository.run(key, routine.id)
                if (!(r is RoutinesResult.Failure && r.error == RoutinesError.Network)) runKeys.remove(routine.id)
                _uiState.update { state ->
                    val after = state.copy(starting = state.starting - routine.id)
                    when (r) {
                        is RoutinesResult.Success -> {
                            val chat = r.value.chatId.ifEmpty { routine.chatId }
                            if (!r.value.started) {
                                // Today's task limit is reached: nothing started, and it is not an error.
                                return@update after.copy(message = ExploreMessage.LimitReached(routine.title))
                            }
                            after.copy(
                                routines =
                                    after.routines.map {
                                        if (it.id == routine.id) {
                                            it.copy(lastStatus = RoutineStatus.Running, chatId = chat)
                                        } else {
                                            it
                                        }
                                    },
                                message = ExploreMessage.Started(routine.title, chat),
                            )
                        }

                        is RoutinesResult.Failure -> {
                            after.copy(
                                message =
                                    if (r.error == RoutinesError.Busy) {
                                        ExploreMessage.Busy(routine.title, routine.chatId)
                                    } else {
                                        ExploreMessage.Failed(r.error)
                                    },
                            )
                        }
                    }
                }
            }
        }

        // --- suggestions ---

        fun onSuggestionDismissed(suggestion: RoutineSuggestion) {
            dismissed += suggestion.prompt
            _uiState.update { it.copy(suggestions = it.suggestions - suggestion) }
        }

        fun onSuggestionAccepted(suggestion: RoutineSuggestion) =
            onNewRoutine(titleFrom(suggestion.prompt), suggestion.prompt, suggestion.scheduleHint)

        // --- the editor sheet ---

        /** Opens the sheet for a new routine, filled in with whatever is known. */
        fun onNewRoutine(
            title: String = "",
            prompt: String = "",
            schedule: RoutineSchedule? = null,
        ) {
            val today = LocalDate.now(clock)
            val blank =
                RoutineEditor(
                    title = title.take(RoutineLimits.MAX_TITLE),
                    prompt = prompt.take(RoutineLimits.MAX_PROMPT),
                    days = setOf(today.dayOfWeek),
                    dayOfMonth = today.dayOfMonth.coerceAtMost(RoutineLimits.MAX_DAY_OF_MONTH),
                    date = today.plusDays(1),
                )
            _uiState.update { it.copy(editor = blank.with(schedule ?: RoutineSchedule.Manual)) }
        }

        fun onRoutineOpened(routine: Routine) {
            val today = LocalDate.now(clock)
            val editor =
                RoutineEditor(
                    id = routine.id,
                    chatId = routine.chatId,
                    title = routine.title,
                    prompt = routine.prompt,
                    enabled = routine.enabled,
                    days = setOf(today.dayOfWeek),
                    dayOfMonth = today.dayOfMonth.coerceAtMost(RoutineLimits.MAX_DAY_OF_MONTH),
                    date = today.plusDays(1),
                ).with(routine.schedule)
            _uiState.update { it.copy(editor = editor) }
        }

        fun onEditorDismissed() = _uiState.update { it.copy(editor = null) }

        fun onTitleChanged(text: String) = edit { it.copy(title = text.take(RoutineLimits.MAX_TITLE), error = null) }

        fun onPromptChanged(text: String) = edit { it.copy(prompt = text.take(RoutineLimits.MAX_PROMPT), error = null) }

        fun onKindChanged(kind: ScheduleKind) = edit { it.copy(kind = kind, error = null) }

        fun onTimeChanged(time: LocalTime) = edit { it.copy(time = time, error = null) }

        fun onDayToggled(day: DayOfWeek) =
            edit { it.copy(days = if (day in it.days) it.days - day else it.days + day, error = null) }

        fun onDayOfMonthChanged(day: Int) =
            edit { it.copy(dayOfMonth = day.coerceIn(1, RoutineLimits.MAX_DAY_OF_MONTH), error = null) }

        fun onDateChanged(date: LocalDate) = edit { it.copy(date = date, error = null) }

        fun onEnabledChanged(enabled: Boolean) = edit { it.copy(enabled = enabled) }

        fun onSave() {
            val editor = _uiState.value.editor ?: return
            if (!editor.canSave) return
            edit { it.copy(isSaving = true, error = null) }
            viewModelScope.launch {
                val id = editor.id
                val r =
                    if (id == null) {
                        val schedule = editor.schedule ?: return@launch
                        repository.create(editor.attemptKey, editor.title, editor.prompt, schedule, editor.enabled)
                    } else {
                        repository.update(
                            id,
                            RoutineChanges(
                                title = editor.title,
                                prompt = editor.prompt,
                                schedule = editor.schedule,
                                enabled = editor.enabled,
                            ),
                        )
                    }
                when (r) {
                    is RoutinesResult.Success -> {
                        _uiState.update { state ->
                            val saved = r.value
                            val list =
                                if (state.routines.any { it.id == saved.id }) {
                                    state.routines.map { if (it.id == saved.id) saved else it }
                                } else {
                                    listOf(saved) + state.routines
                                }
                            state.copy(
                                routines = list,
                                loaded = true,
                                editor = null,
                                suggestions = state.suggestions.filterNot { it.prompt == saved.prompt },
                                message = ExploreMessage.Saved(saved.title),
                            )
                        }
                        // The backend orders the list by next run; read it back in that order.
                        refresh()
                    }

                    is RoutinesResult.Failure -> {
                        edit {
                            it.copy(
                                isSaving = false,
                                error = r.error,
                                attemptKey =
                                    if (r.error == RoutinesError.Network) {
                                        it.attemptKey
                                    } else {
                                        UUID.randomUUID().toString()
                                    },
                            )
                        }
                    }
                }
            }
        }

        fun onDeleteClicked() = edit { if (it.isNew) it else it.copy(confirmingDelete = true) }

        fun onDeleteDismissed() = edit { it.copy(confirmingDelete = false) }

        fun onDeleteConfirmed() {
            val editor = _uiState.value.editor ?: return
            val id = editor.id ?: return
            edit { it.copy(confirmingDelete = false, isDeleting = true, error = null) }
            viewModelScope.launch {
                val r = repository.delete(id)
                // Already gone elsewhere is what the user wanted too.
                if (r is RoutinesResult.Success || (r is RoutinesResult.Failure && r.error == RoutinesError.NotFound)) {
                    _uiState.update { state ->
                        state.copy(
                            routines = state.routines.filterNot { it.id == id },
                            editor = null,
                            message = ExploreMessage.Deleted(editor.title),
                        )
                    }
                } else if (r is RoutinesResult.Failure) {
                    edit { it.copy(isDeleting = false, error = r.error) }
                }
            }
        }

        private fun edit(change: (RoutineEditor) -> RoutineEditor) =
            _uiState.update { state -> state.editor?.let { state.copy(editor = change(it)) } ?: state }

        internal companion object {
            private const val TITLE_WORDS = 40
            private const val MAX_QUERY = 100

            /** A short title from a request: its first words, at most 40 characters, cut at a space. */
            fun titleFrom(prompt: String): String {
                val text = prompt.trim().replace(Regex("\\s+"), " ")
                if (text.length <= TITLE_WORDS) return text
                val cut = text.take(TITLE_WORDS)
                val space = cut.lastIndexOf(' ')
                return (if (space > TITLE_WORDS / 2) cut.take(space) else cut).trimEnd() + "…"
            }
        }
    }

/** The editor with its schedule fields taken from [schedule]; the other fields keep their defaults. */
private fun RoutineEditor.with(schedule: RoutineSchedule): RoutineEditor =
    when (schedule) {
        RoutineSchedule.Manual -> {
            copy(kind = ScheduleKind.Manual)
        }

        is RoutineSchedule.Once -> {
            copy(kind = ScheduleKind.Once, date = schedule.date, time = schedule.time)
        }

        is RoutineSchedule.Daily -> {
            copy(kind = ScheduleKind.Daily, time = schedule.time)
        }

        is RoutineSchedule.Weekdays -> {
            copy(kind = ScheduleKind.Weekdays, time = schedule.time)
        }

        is RoutineSchedule.Weekly -> {
            copy(kind = ScheduleKind.Weekly, days = schedule.days, time = schedule.time)
        }

        is RoutineSchedule.Monthly -> {
            copy(
                kind = ScheduleKind.Monthly,
                dayOfMonth = schedule.dayOfMonth,
                time = schedule.time,
            )
        }

        is RoutineSchedule.Custom -> {
            copy(customKind = schedule.kind)
        }
    }
