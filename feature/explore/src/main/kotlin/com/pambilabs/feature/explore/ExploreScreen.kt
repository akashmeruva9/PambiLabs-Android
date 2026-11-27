package com.pambilabs.feature.explore

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineSuggestion
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiSegmentedTabs
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The Explore tab, in two halves: the user's routines (each one tap to run) with suggestions for new ones, and
 * Discover, everything Pambi can do. [onTry] opens a new chat with a request typed in (the user decides whether to
 * send it); [onOpenChat] opens a chat; [onCheckScam] opens Scam Shield, listed at the top of Discover.
 */
@Composable
fun ExploreRoute(
    onTry: (prompt: String) -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    modifier: Modifier = Modifier,
    onCheckScam: () -> Unit = {},
    onOpenHealth: (entry: String) -> Unit = {},
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Read the routines each time the tab is shown or the app comes back to it: runs change their status.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val actions =
        remember(viewModel) {
            ExploreActions.from(viewModel, onTry, onOpenChat, onOpenHealth).copy(onCheckScam = onCheckScam)
        }
    ExploreScreen(state = state, actions = actions, modifier = modifier)
}

/** What the screen can ask for. */
internal data class ExploreActions(
    val onRefresh: () -> Unit,
    val onTab: (ExploreTab) -> Unit,
    val onRoutineFilter: (RoutineFilter) -> Unit,
    val onRoutineQuery: (String) -> Unit,
    val onCategory: (WorkflowCategory?) -> Unit,
    val onCatalogueQuery: (String) -> Unit,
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
    /** Opens Scam Shield ("Is this a scam?"). */
    val onCheckScam: () -> Unit = {},
    /** Opens one of the app's health screens (a workflow's [Workflow.opens]). */
    val onOpenHealth: (String) -> Unit = {},
) {
    companion object {
        fun from(
            vm: ExploreViewModel,
            onTry: (String) -> Unit,
            onOpenChat: (String) -> Unit,
            onOpenHealth: (String) -> Unit = {},
        ) = ExploreActions(
            onRefresh = vm::refresh,
            onTab = vm::onTabSelected,
            onRoutineFilter = vm::onRoutineFilter,
            onRoutineQuery = vm::onRoutineQuery,
            onCategory = vm::onCategory,
            onCatalogueQuery = vm::onCatalogueQuery,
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
            onOpenHealth = onOpenHealth,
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
    val tab = state.selectedTab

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
                item(key = "tabs") {
                    PambiSegmentedTabs(
                        labels =
                            listOf(
                                stringResource(R.string.explore_tab_routines),
                                stringResource(R.string.explore_tab_discover),
                            ),
                        selected = tab.ordinal,
                        counts = listOf(state.routines.size, 0),
                        onSelect = { actions.onTab(ExploreTab.entries[it]) },
                    )
                }
                if (state.isOffline) {
                    item(key = "offline") {
                        PambiInfoNote(stringResource(R.string.explore_offline), icon = ExploreIcons.Offline)
                    }
                }
                when (tab) {
                    ExploreTab.Routines -> {
                        routinesTab(state, formatter, actions)
                    }

                    ExploreTab.Discover -> {
                        discoverTab(state, actions, onOpen = { w ->
                            w.opens?.let(actions.onOpenHealth)
                                ?: run { openWorkflow = w.id }
                        })
                    }
                }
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
    state.editor?.let { editor ->
        RoutineSheet(
            editor = editor,
            routine = state.routines.firstOrNull { it.id == editor.id },
            today = state.today,
            now = state.now,
            formatter = formatter,
            actions = actions,
        )
    }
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                ExploreIcons.Repeat,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.explore_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
