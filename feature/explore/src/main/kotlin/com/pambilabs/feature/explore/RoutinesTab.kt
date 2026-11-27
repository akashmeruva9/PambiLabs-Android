package com.pambilabs.feature.explore

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutineSuggestion
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiFilterPill
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiSearchField
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiStatusColors
import com.pambilabs.core.designsystem.PambiTag

/** The Routines half: search (for a long list), filter pills, then the routines grouped by what they need. */
internal fun LazyListScope.routinesTab(
    state: ExploreUiState,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    val error = state.loadError
    when {
        !state.loaded && error != null -> {
            item(key = "routines-error") { LoadError(stringResource(error.messageRes()), actions.onRefresh) }
            return
        }

        !state.loaded -> {
            item(key = "routines-loading") { Loading() }
            return
        }

        state.routines.isEmpty() -> {
            emptyRoutines(state, formatter, actions)
            return
        }
    }
    if (error != null) {
        item(key = "routines-stale") { LoadError(stringResource(error.messageRes()), actions.onRefresh) }
    }
    if (state.showsRoutineSearch()) {
        item(key = "routines-search") {
            PambiSearchField(
                query = state.routineQuery,
                onQuery = actions.onRoutineQuery,
                placeholder = stringResource(R.string.explore_search_routines),
                clearLabel = stringResource(R.string.explore_search_clear),
            )
        }
    }
    item(key = "routines-filters") { RoutineFilters(state, actions.onRoutineFilter) }
    val groups = state.visibleRoutines()
    if (groups.isEmpty()) {
        item(key = "routines-no-match") {
            EmptyMessage(ExploreIcons.Search, stringResource(R.string.explore_routines_no_match), null)
        }
    }
    groups.forEach { (group, routines) ->
        item(key = "group-${group.name}-title") {
            PambiSectionHeader(stringResource(group.titleRes()), count = routines.size)
        }
        item(key = "group-${group.name}") {
            PambiGroupedCard {
                routines.forEachIndexed { i, r ->
                    RoutineRow(
                        routine = r,
                        line = routineLine(r, formatter, state),
                        starting = r.id in state.starting,
                        last = i == routines.lastIndex,
                        actions = actions,
                    )
                }
            }
        }
    }
    item(key = "routines-new") { PambiGroupedCard { NewRoutineRow(actions) } }
    if (state.routineFilter == RoutineFilter.All && state.routineQuery.isBlank()) {
        suggestions(state.suggestions, formatter, actions)
    }
}

@StringRes
private fun RoutineGroup.titleRes(): Int =
    when (this) {
        RoutineGroup.NeedsYou -> R.string.explore_group_needs_you
        RoutineGroup.Scheduled -> R.string.explore_group_scheduled
        RoutineGroup.Manual -> R.string.explore_group_manual
        RoutineGroup.Paused -> R.string.explore_group_paused
    }

@StringRes
private fun RoutineFilter.labelRes(): Int =
    when (this) {
        RoutineFilter.All -> R.string.explore_filter_all
        RoutineFilter.NeedsYou -> R.string.explore_group_needs_you
        RoutineFilter.Scheduled -> R.string.explore_group_scheduled
        RoutineFilter.Manual -> R.string.explore_group_manual
        RoutineFilter.Paused -> R.string.explore_group_paused
    }

/** All, then a pill for each group the user has routines in (and the chosen one, even when it empties). */
@Composable
private fun RoutineFilters(
    state: ExploreUiState,
    onSelect: (RoutineFilter) -> Unit,
) {
    val counts = state.routineCounts()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
    ) {
        RoutineFilter.entries.forEach { f ->
            val count = counts[f] ?: 0
            val selected = state.routineFilter == f
            if (f == RoutineFilter.All || count > 0 || selected) {
                PambiFilterPill(
                    label = stringResource(f.labelRes()),
                    selected = selected,
                    count = count,
                    role = Role.RadioButton,
                    onClick = { onSelect(if (selected) RoutineFilter.All else f) },
                )
            }
        }
    }
}

/** The muted line under a routine: "Every Mon & Thu · 8:00 AM · Next: Mon 30 Nov", and how its last run went. */
private class RoutineLine(
    val text: String,
    val status: RoutineStatus?,
)

@Composable
private fun routineLine(
    routine: Routine,
    formatter: ScheduleFormatter,
    state: ExploreUiState,
): RoutineLine {
    val status = routine.lastStatus?.takeIf { it != RoutineStatus.Unknown }
    val word =
        when (status) {
            RoutineStatus.Running -> stringResource(R.string.explore_status_running)
            RoutineStatus.Failed -> stringResource(R.string.explore_status_failed_line)
            else -> null
        }
    // A paused routine sits under PAUSED already, and a one-off one says its date, so neither says it again.
    val next =
        if (routine.enabled &&
            routine.schedule !is RoutineSchedule.Once
        ) {
            formatter.nextRun(routine, state.now)
        } else {
            null
        }
    return RoutineLine(listOfNotNull(word, formatter.schedule(routine.schedule), next).joinToString(" · "), status)
}

@Composable
private fun RoutineRow(
    routine: Routine,
    line: RoutineLine,
    starting: Boolean,
    last: Boolean,
    actions: ExploreActions,
) {
    PambiListRow(
        title = routine.title,
        onClick = { actions.onOpenRoutine(routine) },
        leading = { PambiBrandAvatar(routine.title, size = 40.dp, faded = !routine.enabled) },
        subtitle = line.text,
        dot = line.status?.dotColor(),
        dotDescription = line.status?.labelRes()?.let { stringResource(it) },
        muted = !routine.enabled,
        last = last,
        titleMaxLines = 2,
        subtitleMaxLines = 3,
        chevron = false,
        endPadding = 6.dp,
    ) {
        RoutineAction(routine, starting, actions)
    }
}

/**
 * The compact one-tap action. Play runs it now; while a run waits for the user it is Review, and while one is
 * going it is a spinner, both opening the routine's chat, since the backend would refuse a second run then.
 */
@Composable
private fun RoutineAction(
    routine: Routine,
    starting: Boolean,
    actions: ExploreActions,
) {
    val colors = MaterialTheme.colorScheme
    val chat = routine.chatId
    when {
        routine.lastStatus == RoutineStatus.NeedsYou && chat.isNotEmpty() -> {
            val a11y = stringResource(R.string.explore_review_a11y, routine.title)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .padding(end = 8.dp)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = { actions.onOpenChat(chat) })
                        .semantics { contentDescription = a11y },
            ) {
                Text(
                    stringResource(R.string.explore_review),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        starting || (routine.lastStatus == RoutineStatus.Running && chat.isNotEmpty()) -> {
            val a11y =
                if (starting) {
                    stringResource(R.string.explore_starting)
                } else {
                    stringResource(R.string.explore_open_a11y, routine.title)
                }
            IconButton(
                onClick = { actions.onOpenChat(chat) },
                enabled = !starting,
                modifier = Modifier.semantics { contentDescription = a11y },
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = PambiStatusColors.Active,
                    trackColor = PambiStatusColors.Active.copy(alpha = 0.25f),
                )
            }
        }

        else -> {
            IconButton(onClick = { actions.onRun(routine) }) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainerHighest),
                ) {
                    Icon(
                        ExploreIcons.Play,
                        contentDescription = stringResource(R.string.explore_run_a11y, routine.title),
                        tint = colors.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NewRoutineRow(actions: ExploreActions) {
    PambiListRow(
        title = stringResource(R.string.explore_new_routine),
        subtitle = stringResource(R.string.explore_new_routine_sub),
        onClick = { actions.onNewRoutine("", "", null) },
        leading = { PambiIconAvatar(ExploreIcons.Add, size = 40.dp, accent = true) },
        last = true,
    )
}

/** No routines yet: what they are, ready-made ones to start from, and a way to see what Pambi can do. */
private fun LazyListScope.emptyRoutines(
    state: ExploreUiState,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    item(key = "routines-empty") {
        EmptyMessage(
            ExploreIcons.Repeat,
            stringResource(R.string.explore_routines_empty_title),
            stringResource(R.string.explore_routines_empty_body),
        )
    }
    item(key = "examples-title") { PambiSectionHeader(stringResource(R.string.explore_routines_empty_try)) }
    item(key = "examples") {
        PambiGroupedCard {
            ROUTINE_EXAMPLES.forEach { example ->
                val title = stringResource(example.title)
                val prompt = stringResource(example.prompt)
                PambiListRow(
                    title = title,
                    subtitle = formatter.schedule(example.schedule),
                    onClick = { actions.onNewRoutine(title, prompt, example.schedule) },
                    leading = { PambiBrandAvatar(title, size = 40.dp) },
                )
            }
            NewRoutineRow(actions)
        }
    }
    suggestions(state.suggestions, formatter, actions)
    item(key = "browse") {
        PambiGroupedCard {
            PambiListRow(
                title = stringResource(R.string.explore_browse),
                subtitle = stringResource(R.string.explore_browse_sub),
                onClick = { actions.onTab(ExploreTab.Discover) },
                leading = { PambiIconAvatar(ExploreIcons.Sparkle, size = 40.dp) },
                last = true,
            )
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
    item(key = "suggested-title") {
        PambiSectionHeader(stringResource(R.string.explore_suggested_title), count = suggestions.size)
    }
    item(key = "suggested") {
        PambiGroupedCard {
            suggestions.forEachIndexed { i, s ->
                SuggestionRow(s, formatter, last = i == suggestions.lastIndex, actions = actions)
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    suggestion: RoutineSuggestion,
    formatter: ScheduleFormatter,
    last: Boolean,
    actions: ExploreActions,
) {
    val times = pluralStringResource(R.plurals.explore_suggestion_asked, suggestion.times, suggestion.times)
    PambiListRow(
        title = stringResource(R.string.explore_quoted, suggestion.prompt),
        subtitle = listOfNotNull(times, suggestion.scheduleHint?.let { formatter.schedule(it) }).joinToString(" · "),
        onClick = { actions.onSuggestionAccepted(suggestion) },
        leading = { PambiIconAvatar(ExploreIcons.Sparkle, size = 40.dp, accent = true) },
        last = last,
        titleMaxLines = 3,
        chevron = false,
        endPadding = 2.dp,
    ) {
        val make = stringResource(R.string.explore_make_routine_short)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = { actions.onSuggestionAccepted(suggestion) })
                    .padding(horizontal = 4.dp)
                    .semantics { contentDescription = make },
        ) {
            PambiTag(make, accent = true)
        }
        IconButton(onClick = { actions.onSuggestionDismissed(suggestion) }) {
            Icon(
                ExploreIcons.Close,
                contentDescription = stringResource(R.string.explore_dismiss_suggestion),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
