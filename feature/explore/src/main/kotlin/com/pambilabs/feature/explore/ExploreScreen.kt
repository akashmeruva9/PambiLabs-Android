package com.pambilabs.feature.explore

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutineSuggestion
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The Explore tab: the user's routines, each one tap to run, suggestions for new ones, and everything Pambi can do.
 * [onTry] opens a new chat with a request typed in (the user decides whether to send it); [onOpenChat] opens a chat.
 */
@Composable
fun ExploreRoute(
    onTry: (prompt: String) -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Read the routines each time the tab is shown or the app comes back to it: runs change their status.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val actions = remember(viewModel) { ExploreActions.from(viewModel, onTry, onOpenChat) }
    ExploreScreen(state = state, actions = actions, modifier = modifier)
}

/** What the screen can ask for. */
internal data class ExploreActions(
    val onRefresh: () -> Unit,
    val onRun: (Routine) -> Unit,
    val onOpenRoutine: (Routine) -> Unit,
    val onNewRoutine: (title: String, prompt: String, schedule: RoutineSchedule?) -> Unit,
    val onOpenChat: (String) -> Unit,
    val onTry: (String) -> Unit,
    val onSuggestionAccepted: (RoutineSuggestion) -> Unit,
    val onSuggestionDismissed: (RoutineSuggestion) -> Unit,
    val onTitle: (String) -> Unit,
    val onPrompt: (String) -> Unit,
    val onKind: (ScheduleKind) -> Unit,
    val onTime: (LocalTime) -> Unit,
    val onDayToggled: (DayOfWeek) -> Unit,
    val onDayOfMonth: (Int) -> Unit,
    val onDate: (LocalDate) -> Unit,
    val onEnabled: (Boolean) -> Unit,
    val onSave: () -> Unit,
    val onEditorDismissed: () -> Unit,
    val onDelete: () -> Unit,
    val onDeleteConfirmed: () -> Unit,
    val onDeleteDismissed: () -> Unit,
    val onMessageShown: () -> Unit,
) {
    companion object {
        fun from(
            vm: ExploreViewModel,
            onTry: (String) -> Unit,
            onOpenChat: (String) -> Unit,
        ) = ExploreActions(
            onRefresh = vm::refresh,
            onRun = vm::onRun,
            onOpenRoutine = vm::onRoutineOpened,
            onNewRoutine = vm::onNewRoutine,
            onOpenChat = onOpenChat,
            onTry = onTry,
            onSuggestionAccepted = vm::onSuggestionAccepted,
            onSuggestionDismissed = vm::onSuggestionDismissed,
            onTitle = vm::onTitleChanged,
            onPrompt = vm::onPromptChanged,
            onKind = vm::onKindChanged,
            onTime = vm::onTimeChanged,
            onDayToggled = vm::onDayToggled,
            onDayOfMonth = vm::onDayOfMonthChanged,
            onDate = vm::onDateChanged,
            onEnabled = vm::onEnabledChanged,
            onSave = vm::onSave,
            onEditorDismissed = vm::onEditorDismissed,
            onDelete = vm::onDeleteClicked,
            onDeleteConfirmed = vm::onDeleteConfirmed,
            onDeleteDismissed = vm::onDeleteDismissed,
            onMessageShown = vm::onMessageShown,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreScreen(
    state: ExploreUiState,
    actions: ExploreActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val formatter = rememberScheduleFormatter(zone)
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { messageText(it) }
    val openChatLabel = stringResource(R.string.explore_open_chat)
    LaunchedEffect(state.message) {
        val shown = state.message ?: return@LaunchedEffect
        val chat =
            when (shown) {
                is ExploreMessage.Started -> shown.chatId
                is ExploreMessage.Busy -> shown.chatId
                else -> ""
            }
        val result =
            snackbar.showSnackbar(
                message = message.orEmpty(),
                actionLabel = openChatLabel.takeIf { chat.isNotEmpty() },
                withDismissAction = chat.isEmpty(),
                duration = SnackbarDuration.Long,
            )
        actions.onMessageShown()
        if (result == SnackbarResult.ActionPerformed) actions.onOpenChat(chat)
    }
    // The workflow whose details are open, by its id.
    var openWorkflow by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<WorkflowCategory?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = state.isLoading && state.loaded,
            onRefresh = actions.onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().testTag(EXPLORE_LIST_TAG),
            ) {
                item(key = "header") { Header() }
                if (state.isOffline) {
                    item(key = "offline") {
                        InfoNote(stringResource(R.string.explore_offline), icon = ExploreIcons.Offline)
                    }
                }
                routines(state, formatter, actions)
                suggestions(state.suggestions, formatter, actions)
                catalogue(
                    today = state.today,
                    category = category,
                    onCategory = { category = it },
                    onOpen = { openWorkflow = it.id },
                )
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    CATALOGUE.firstOrNull { it.id == openWorkflow }?.let { workflow ->
        WorkflowSheet(
            workflow = workflow,
            today = state.today,
            onDismiss = { openWorkflow = null },
            onTry = { prompt ->
                openWorkflow = null
                actions.onTry(prompt)
            },
            onMakeRoutine = { title, prompt ->
                openWorkflow = null
                actions.onNewRoutine(title, prompt, workflow.routineHint)
            },
        )
    }
    state.editor?.let { RoutineSheet(it, state.today, formatter, actions) }
}

internal const val EXPLORE_LIST_TAG = "explore-list"

@Composable
private fun messageText(message: ExploreMessage): String =
    when (message) {
        is ExploreMessage.Started -> stringResource(R.string.explore_msg_started, message.title)
        is ExploreMessage.Busy -> stringResource(R.string.explore_msg_busy, message.title)
        is ExploreMessage.LimitReached -> stringResource(R.string.explore_msg_limit, message.title)
        is ExploreMessage.Saved -> stringResource(R.string.explore_msg_saved, message.title)
        is ExploreMessage.Deleted -> stringResource(R.string.explore_msg_deleted, message.title)
        is ExploreMessage.Failed -> stringResource(message.error.messageRes())
    }

/** The phone's own date and time patterns for its language and 12 or 24-hour setting. */
@Composable
internal fun rememberScheduleFormatter(zone: ZoneId): ScheduleFormatter {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24 = DateFormat.is24HourFormat(context)
    val words =
        ScheduleWords(
            manual = stringResource(R.string.explore_schedule_manual),
            daily = stringResource(R.string.explore_schedule_daily),
            weekdays = stringResource(R.string.explore_schedule_weekdays),
            weekly = stringResource(R.string.explore_schedule_weekly),
            monthly = stringResource(R.string.explore_schedule_monthly),
            once = stringResource(R.string.explore_schedule_once),
            custom = stringResource(R.string.explore_schedule_custom),
            listPair = stringResource(R.string.explore_list_pair),
            listSeparator = stringResource(R.string.explore_list_separator),
            next = stringResource(R.string.explore_next),
            nextToday = stringResource(R.string.explore_next_today),
            nextTomorrow = stringResource(R.string.explore_next_tomorrow),
            paused = stringResource(R.string.explore_paused),
        )
    return remember(words, locale, is24, zone) {
        ScheduleFormatter(
            words = words,
            locale = locale,
            zone = zone,
            timePattern = DateFormat.getBestDateTimePattern(locale, if (is24) "Hm" else "hm"),
            datePattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMM"),
        )
    }
}

@Composable
private fun Header() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.explore_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.explore_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// --- your routines ---

private fun LazyListScope.routines(
    state: ExploreUiState,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    item(key = "routines-title") {
        GroupTitle(
            text =
                stringResource(R.string.explore_routines_title).let {
                    if (state.routines.isNotEmpty()) "$it · ${state.routines.size}" else it
                },
        )
    }
    val error = state.loadError
    when {
        !state.loaded && error != null -> {
            item(key = "routines-error") { LoadError(stringResource(error.messageRes()), actions.onRefresh) }
        }

        !state.loaded -> {
            item(key = "routines-loading") { Loading() }
        }

        state.routines.isEmpty() -> {
            item(key = "routines-empty") { EmptyRoutines(actions) }
        }

        else -> {
            if (error != null) {
                item(key = "routines-stale") { LoadError(stringResource(error.messageRes()), actions.onRefresh) }
            }
            item(key = "routines-list") {
                Grouped {
                    state.routines.forEachIndexed { i, r ->
                        RoutineRow(
                            routine = r,
                            schedule = formatter.schedule(r.schedule),
                            next = formatter.nextRun(r, state.now),
                            starting = r.id in state.starting,
                            last = i == state.routines.lastIndex,
                            actions = actions,
                        )
                    }
                }
            }
            item(key = "routines-new") { NewRoutineButton { actions.onNewRoutine("", "", null) } }
        }
    }
}

@Composable
private fun NewRoutineButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Icon(ExploreIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.explore_new_routine),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun RoutineRow(
    routine: Routine,
    schedule: String,
    next: String?,
    starting: Boolean,
    last: Boolean,
    actions: ExploreActions,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = { actions.onOpenRoutine(routine) })
                    .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        ) {
            InitialAvatar(routine.title, size = 40.dp, faded = !routine.enabled)
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            ) {
                Text(
                    text = routine.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color =
                        if (routine.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                Text(
                    text = schedule,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val status = routine.lastStatus?.takeIf { it != RoutineStatus.Unknown }
                if (status != null || next != null) {
                    FlowRowLine(status, next)
                }
            }
            RunButton(routine, starting, actions)
        }
        if (!last) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowLine(
    status: RoutineStatus?,
    next: String?,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        if (status != null) StatusChip(status)
        if (next != null) {
            Text(
                text = next,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The one-tap action. Run starts it now; while a run waits for the user it is Review, and while one is going it
 * is Open, both opening the routine's chat, since the backend would refuse a second run then.
 */
@Composable
private fun RunButton(
    routine: Routine,
    starting: Boolean,
    actions: ExploreActions,
) {
    val colors = MaterialTheme.colorScheme
    val chat = routine.chatId
    when {
        routine.lastStatus == RoutineStatus.NeedsYou && chat.isNotEmpty() -> {
            val a11y = stringResource(R.string.explore_review_a11y, routine.title)
            Button(
                onClick = { actions.onOpenChat(chat) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y },
            ) { Text(stringResource(R.string.explore_review), style = MaterialTheme.typography.labelLarge) }
        }

        routine.lastStatus == RoutineStatus.Running && chat.isNotEmpty() -> {
            val a11y = stringResource(R.string.explore_open_a11y, routine.title)
            OutlinedButton(
                onClick = { actions.onOpenChat(chat) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y },
            ) { Text(stringResource(R.string.explore_open), style = MaterialTheme.typography.labelLarge) }
        }

        else -> {
            val a11y =
                if (starting) {
                    stringResource(R.string.explore_starting)
                } else {
                    stringResource(R.string.explore_run_a11y, routine.title)
                }
            Button(
                onClick = { actions.onRun(routine) },
                enabled = !starting,
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.onSurface,
                        contentColor = colors.surface,
                        disabledContainerColor = colors.onSurface.copy(alpha = 0.5f),
                        disabledContentColor = colors.surface,
                    ),
                contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y },
            ) {
                if (starting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.surface,
                    )
                } else {
                    Icon(ExploreIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text(
                    stringResource(R.string.explore_run),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyRoutines(actions: ExploreActions) {
    Grouped {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(18.dp),
        ) {
            IconTile(ExploreIcons.Repeat, size = 44.dp, accent = true)
            Text(
                stringResource(R.string.explore_routines_empty_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(R.string.explore_routines_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.explore_routines_empty_try).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ROUTINE_EXAMPLES.forEach { example ->
                    val title = stringResource(example.title)
                    val prompt = stringResource(example.prompt)
                    ChoicePill(
                        label = title,
                        selected = false,
                        role = Role.Button,
                        onClick = { actions.onNewRoutine(title, prompt, example.schedule) },
                    )
                }
            }
            Button(
                onClick = { actions.onNewRoutine("", "", null) },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 4.dp),
            ) {
                Icon(ExploreIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.explore_new_routine),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Loading() {
    val loading = stringResource(R.string.explore_loading)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics { contentDescription = loading },
    ) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
    }
}

@Composable
private fun LoadError(
    text: String,
    onRetry: () -> Unit,
) {
    Grouped {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            OutlinedButton(onClick = onRetry, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.explore_retry))
            }
        }
    }
}

// --- suggestions ---

private fun LazyListScope.suggestions(
    suggestions: List<RoutineSuggestion>,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    if (suggestions.isEmpty()) return
    item(key = "suggested-title") { GroupTitle(stringResource(R.string.explore_suggested_title)) }
    suggestions.forEach { s ->
        item(key = "suggestion-${s.prompt}") { SuggestionCard(s, formatter, actions) }
    }
}

@Composable
private fun SuggestionCard(
    suggestion: RoutineSuggestion,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    Grouped {
        Column(modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    ExploreIcons.Sparkle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    pluralStringResource(R.plurals.explore_suggestion_times, suggestion.times, suggestion.times),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                IconButton(onClick = { actions.onSuggestionDismissed(suggestion) }) {
                    Icon(
                        ExploreIcons.Close,
                        contentDescription = stringResource(R.string.explore_dismiss_suggestion),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = "“${suggestion.prompt}”",
                style = MaterialTheme.typography.titleMedium,
                fontStyle = FontStyle.Normal,
                modifier = Modifier.padding(end = 12.dp),
            )
            suggestion.scheduleHint?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(
                        ExploreIcons.Clock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        formatter.schedule(it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            OutlinedButton(
                onClick = { actions.onSuggestionAccepted(suggestion) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp),
            ) {
                Icon(ExploreIcons.Repeat, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.explore_make_routine),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
