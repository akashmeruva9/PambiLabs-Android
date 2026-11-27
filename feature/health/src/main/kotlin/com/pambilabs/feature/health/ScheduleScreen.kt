package com.pambilabs.feature.health

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.HealthLimits
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.core.data.health.SkipReason
import com.pambilabs.core.data.health.Timing
import com.pambilabs.feature.health.reminders.ExactAlarms
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun MedicineScheduleRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Asked only when the user turns reminders on, each with its reason (project rule: just in time).
    var step by remember { mutableStateOf(PermissionStep.None) }
    val askNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            step = if (ExactAlarms.allowed(context)) PermissionStep.None else PermissionStep.Exact
            if (step == PermissionStep.None) viewModel.onTurnOn()
        }
    val openExact =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.onTurnOn() }

    fun turnOn() {
        val needsNotifications =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        step =
            when {
                needsNotifications -> PermissionStep.Notifications
                !ExactAlarms.allowed(context) -> PermissionStep.Exact
                else -> PermissionStep.None
            }
        if (step == PermissionStep.None) viewModel.onTurnOn()
    }
    MedicineScheduleScreen(
        state = state,
        actions =
            ScheduleActions(
                onBack = onBack,
                onRetry = viewModel::load,
                onTimeChanged = viewModel::onTimeChanged,
                onTimeAdded = viewModel::onTimeAdded,
                onTimeRemoved = viewModel::onTimeRemoved,
                onInclude = viewModel::onIncludeChanged,
                onTurnOn = ::turnOn,
                onPaused = viewModel::onPausedChanged,
                onDelete = viewModel::onDeleteClicked,
                onDeleteConfirmed = viewModel::onDeleteConfirmed,
                onDeleteDismissed = viewModel::onDeleteDismissed,
                onMessageShown = viewModel::onMessageShown,
            ),
        modifier = modifier,
    )
    when (step) {
        PermissionStep.Notifications -> {
            Explain(
                title = R.string.health_notif_title,
                body = R.string.health_notif_body,
                allow = R.string.health_notif_allow,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onNotNow = {
                    // Without notifications nothing would show: say so, and set nothing.
                    step = PermissionStep.Denied
                },
            )
        }

        PermissionStep.Exact -> {
            Explain(
                title = R.string.health_exact_title,
                body = R.string.health_exact_body,
                allow = R.string.health_exact_open,
                onAllow = {
                    step = PermissionStep.None
                    val intent = ExactAlarms.settingsIntent(context)
                    if (intent != null) openExact.launch(intent) else viewModel.onTurnOn()
                },
                onNotNow = {
                    // Reminders still ring, a few minutes late at most.
                    step = PermissionStep.None
                    viewModel.onTurnOn()
                },
            )
        }

        PermissionStep.Denied -> {
            AlertDialog(
                onDismissRequest = { step = PermissionStep.None },
                text = { Text(stringResource(R.string.health_notif_denied)) },
                confirmButton = {
                    TextButton(onClick = { step = PermissionStep.None }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.health_back))
                    }
                },
            )
        }

        PermissionStep.None -> {
            Unit
        }
    }
}

private enum class PermissionStep { None, Notifications, Exact, Denied }

@Composable
private fun Explain(
    title: Int,
    body: Int,
    allow: Int,
    onAllow: () -> Unit,
    onNotNow: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            TextButton(onClick = onAllow, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(allow)) }
        },
        dismissButton = {
            TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.health_not_now))
            }
        },
    )
}

internal data class ScheduleActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onTimeChanged: (line: Int, index: Int, LocalTime) -> Unit = { _, _, _ -> },
    val onTimeAdded: (line: Int, LocalTime) -> Unit = { _, _ -> },
    val onTimeRemoved: (line: Int, index: Int) -> Unit = { _, _ -> },
    val onInclude: (line: Int, Boolean) -> Unit = { _, _ -> },
    val onTurnOn: () -> Unit = {},
    val onPaused: (MedicineCourse, Boolean) -> Unit = { _, _ -> },
    val onDelete: (MedicineCourse) -> Unit = {},
    val onDeleteConfirmed: () -> Unit = {},
    val onDeleteDismissed: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

/** Which time the picker is editing: an existing one ([index]) or a new one (index null). */
private data class Editing(
    val line: Int,
    val index: Int?,
    val time: LocalTime,
)

@Composable
internal fun MedicineScheduleScreen(
    state: ScheduleUiState,
    actions: ScheduleActions,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    val snackbar = remember { SnackbarHostState() }
    val message =
        when {
            state.message != null -> stringResource(state.message.messageRes())
            state.remindersSet -> stringResource(R.string.health_reminders_set)
            else -> null
        }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onMessageShown()
        }
    }
    var editing by remember { mutableStateOf<Editing?>(null) }
    val clock = rememberClockFormatter()
    val ready = !state.loading && state.loadError == null
    val pinned = ready && state.proposals.isNotEmpty()
    val barHeight = rememberPinnedHeight()
    val density = LocalDensity.current
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomRoom(barHeight.value)),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") { HealthTopBar(stringResource(R.string.health_schedule), actions.onBack) }
            when {
                state.loading -> {
                    item(key = "loading") {
                        WorkingState(stringResource(R.string.health_loading), icon = HealthIcons.Alarm, skeleton = true)
                    }
                }

                state.loadError != null -> {
                    item(key = "error") { ErrorState(state.loadError, actions.onRetry) }
                }

                else -> {
                    proposals(state, actions, clock) { editing = it }
                    courses(state, actions, clock, today)
                }
            }
        }
        Column(modifier = Modifier.align(Alignment.BottomCenter).reportHeight(density, barHeight)) {
            SnackbarHost(snackbar)
            if (pinned) {
                BottomActions {
                    Button(
                        onClick = actions.onTurnOn,
                        enabled = state.canTurnOn,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Icon(HealthIcons.Alarm, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(if (state.saving) R.string.health_saving else R.string.health_turn_on),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
    editing?.let { e ->
        TimeDialog(
            initial = e.time,
            onDismiss = { editing = null },
            onPicked = { time ->
                editing = null
                if (e.index == null) actions.onTimeAdded(e.line, time) else actions.onTimeChanged(e.line, e.index, time)
            },
        )
    }
    state.confirmingDelete?.let { course ->
        AlertDialog(
            onDismissRequest = actions.onDeleteDismissed,
            title = { Text(stringResource(R.string.health_delete_course_title)) },
            text = { Text(stringResource(R.string.health_delete_course_body, course.title())) },
            confirmButton = {
                TextButton(onClick = actions.onDeleteConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onDeleteDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_cancel))
                }
            },
        )
    }
}

private fun MedicineCourse.title(): String = listOfNotNull(medicine, strength).joinToString(" ")

// --- the day as a timeline: morning, afternoon, evening and night ---

/** One reminder on the day's timeline. [onClick] changes its time; [onRemove] takes it away. */
private data class DoseEntry(
    val key: String,
    val time: LocalTime,
    val title: String,
    val detail: String?,
    val faded: Boolean = false,
    val onClick: (() -> Unit)? = null,
    val onRemove: (() -> Unit)? = null,
)

private enum class DayPart(
    val label: Int,
    val icon: ImageVector,
) {
    Morning(R.string.health_part_morning, HealthIcons.Sunrise),
    Afternoon(R.string.health_part_afternoon, HealthIcons.Sun),
    Night(R.string.health_part_night, HealthIcons.Moon),
    ;

    companion object {
        fun of(time: LocalTime): DayPart =
            when {
                time.hour < NOON_HOUR -> Morning
                time.hour < EVENING_HOUR -> Afternoon
                else -> Night
            }
    }
}

private const val NOON_HOUR = 12
private const val EVENING_HOUR = 17

@Composable
private fun DayTimeline(
    entries: List<DoseEntry>,
    clock: DateTimeFormatter,
) {
    val parts = entries.sortedBy { it.time }.groupBy { DayPart.of(it.time) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
        DayPart.entries.filter { it in parts }.forEachIndexed { index, part ->
            val last = index == parts.size - 1
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                // The rail: the part of the day in a soft circle, and a line down to the next part.
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(40.dp)) {
                    SoftIcon(part.icon)
                    if (!last) {
                        Box(
                            Modifier
                                .padding(vertical = 4.dp)
                                .width(2.dp)
                                .weight(1f)
                                .clip(RoundedCornerShape(1.dp))
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp, bottom = if (last) 0.dp else 12.dp)) {
                    Text(
                        stringResource(part.label),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.heightIn(min = 40.dp).wrapContentHeight().semantics { heading() },
                    )
                    parts.getValue(part).forEach { DoseRow(it, clock) }
                }
            }
        }
    }
}

@Composable
private fun DoseRow(
    entry: DoseEntry,
    clock: DateTimeFormatter,
) {
    val shown = clock.format(entry.time)
    val change = stringResource(R.string.health_time_change, shown)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (entry.onClick != null) {
                        Modifier.clickable(role = Role.Button, onClickLabel = change, onClick = entry.onClick)
                    } else {
                        Modifier
                    },
                ).alpha(if (entry.faded) FADED else 1f)
                .padding(vertical = 6.dp),
    ) {
        Text(
            shown,
            style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
            color =
                if (entry.onClick !=
                    null
                ) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            modifier =
                Modifier
                    .widthIn(min = 84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            textAlign = TextAlign.Center,
        )
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge)
            entry.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (entry.onRemove != null) {
            val remove = stringResource(R.string.health_remove_time, shown)
            IconButton(
                onClick = entry.onRemove,
                modifier = Modifier.size(48.dp).semantics { contentDescription = remove },
            ) {
                Icon(
                    HealthIcons.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private const val FADED = 0.5f

@Composable
private fun timingText(timing: Timing?): String? =
    when (timing) {
        Timing.BeforeFood -> stringResource(R.string.health_timing_before)
        Timing.AfterFood -> stringResource(R.string.health_timing_after)
        Timing.Any, null -> null
    }

// --- suggested times: the day first, then each medicine's switch ---

private fun LazyListScope.proposals(
    state: ScheduleUiState,
    actions: ScheduleActions,
    clock: DateTimeFormatter,
    onEdit: (Editing) -> Unit,
) {
    if (state.proposals.isEmpty() && state.skipped.isEmpty()) return
    item(key = "p-head") {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        ) {
            Text(
                stringResource(R.string.health_proposals_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.health_proposals_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (state.proposals.any { it.include && it.times.isNotEmpty() }) {
        item(key = "p-day") {
            Column(modifier = Modifier.padding(top = 16.dp)) {
                SectionLabel(stringResource(R.string.health_your_day))
                DayTimeline(
                    entries =
                        state.proposals.filter { it.include }.flatMap { edit ->
                            val p = edit.proposal
                            edit.times.mapIndexed { index, time ->
                                DoseEntry(
                                    key = "p-${p.line}-$index",
                                    time = time,
                                    title = listOfNotNull(p.medicine, p.strength).joinToString(" "),
                                    detail =
                                        listOfNotNull(
                                            p.dose,
                                            timingText(p.timing),
                                        ).joinToString(" · ").ifEmpty { null },
                                    onClick = { onEdit(Editing(p.line, index, time)) },
                                    onRemove =
                                        if (edit.times.size > 1) {
                                            { actions.onTimeRemoved(p.line, index) }
                                        } else {
                                            null
                                        },
                                )
                            }
                        },
                    clock = clock,
                )
            }
        }
    }
    if (state.proposals.isNotEmpty()) {
        item(key = "p-meds-head") {
            SectionLabel(stringResource(R.string.health_medicines_section), Modifier.padding(top = 20.dp))
        }
        item(key = "p-meds") {
            RowGroup(Modifier.padding(top = 4.dp)) {
                state.proposals.forEachIndexed { index, edit ->
                    ProposalRow(edit, actions, onEdit)
                    if (index != state.proposals.lastIndex) RowDivider(startIndent = 16.dp)
                }
            }
        }
    }
    if (state.skipped.isNotEmpty()) {
        item(key = "skipped") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                state.skipped.forEach { skipped ->
                    val text =
                        when (skipped.why) {
                            SkipReason.AsNeeded -> R.string.health_skipped_as_needed
                            SkipReason.Unclear -> R.string.health_skipped_unclear
                            SkipReason.Other -> R.string.health_skipped_other
                        }
                    QuietNote(
                        stringResource(text, skipped.line.toString()),
                        tone = if (skipped.why == SkipReason.Unclear) Tone.Check else Tone.Neutral,
                        icon = if (skipped.why == SkipReason.Unclear) HealthIcons.Warning else HealthIcons.Info,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalRow(
    edit: ProposalEdit,
    actions: ScheduleActions,
    onEdit: (Editing) -> Unit,
) {
    val p = edit.proposal
    val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val range =
        p.endDate?.let { end ->
            stringResource(R.string.health_dates_range, p.startDate.format(dates), end.format(dates))
        } ?: stringResource(R.string.health_dates_open, p.startDate.format(dates))
    Column {
        SwitchRow(
            title = listOfNotNull(p.medicine, p.strength).joinToString(" "),
            subtitle = listOfNotNull(p.dose, range).joinToString(" · "),
            checked = edit.include,
            onChange = { actions.onInclude(p.line, it) },
        )
        if (edit.include && edit.times.size < HealthLimits.MAX_TIMES) {
            TextButton(
                onClick = { onEdit(Editing(p.line, null, edit.times.lastOrNull()?.plusHours(1) ?: NOON)) },
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp).heightIn(min = 48.dp),
            ) {
                Icon(HealthIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.health_add_time), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

private val NOON: LocalTime = LocalTime.NOON

// --- reminders already set ---

private fun LazyListScope.courses(
    state: ScheduleUiState,
    actions: ScheduleActions,
    clock: DateTimeFormatter,
    today: LocalDate,
) {
    val onlyCourses = state.proposals.isEmpty() && state.skipped.isEmpty()
    if (onlyCourses) {
        item(key = "c-day") {
            val entries =
                state.courses.filter { it.ringsOn(today) }.flatMap { course ->
                    course.times.map { time ->
                        DoseEntry(
                            key = "c-${course.id}-$time",
                            time = time,
                            title = course.title(),
                            detail =
                                listOfNotNull(
                                    course.dose,
                                    timingText(course.timing),
                                ).joinToString(" · ").ifEmpty { null },
                        )
                    }
                }
            Column(modifier = Modifier.padding(top = 8.dp)) {
                SectionLabel(stringResource(R.string.health_today))
                if (entries.isEmpty()) {
                    QuietNote(stringResource(R.string.health_day_empty), modifier = Modifier.padding(top = 8.dp))
                } else {
                    DayTimeline(entries, clock)
                }
            }
        }
    }
    item(key = "c-head") {
        SectionLabel(stringResource(R.string.health_courses_title), Modifier.padding(top = 20.dp))
    }
    if (state.courses.isEmpty()) {
        item(key = "c-empty") {
            QuietNote(stringResource(R.string.health_courses_empty), modifier = Modifier.padding(top = 8.dp))
        }
        return
    }
    item(key = "c-list") {
        RowGroup(Modifier.padding(top = 4.dp)) {
            state.courses.forEachIndexed { index, course ->
                CourseRow(course, course.id in state.busyCourses, clock, today, actions)
                if (index != state.courses.lastIndex) RowDivider(startIndent = 16.dp)
            }
        }
    }
}

/** Rings today: not paused, and between the start and end dates. */
private fun MedicineCourse.ringsOn(date: LocalDate): Boolean =
    !paused && (startDate == null || !date.isBefore(startDate)) && (endDate == null || !date.isAfter(endDate))

@Composable
private fun CourseRow(
    course: MedicineCourse,
    busy: Boolean,
    clock: DateTimeFormatter,
    today: LocalDate,
    actions: ScheduleActions,
) {
    val ended = course.endDate?.isBefore(today) == true
    val times = course.times.joinToString(", ") { clock.format(it) }
    val status =
        when {
            ended -> {
                stringResource(R.string.health_course_ended)
            }

            course.paused -> {
                stringResource(R.string.health_course_paused)
            }

            else -> {
                course.endDate?.let {
                    stringResource(
                        R.string.health_course_until,
                        it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                    )
                }
            }
        }
    val switchLabel = stringResource(R.string.health_course_switch, course.title())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .then(
                    if (ended) {
                        Modifier
                    } else {
                        Modifier
                            .toggleable(
                                value = !course.paused,
                                enabled = !busy,
                                role = Role.Switch,
                                onValueChange = { on -> actions.onPaused(course, !on) },
                            ).semantics { contentDescription = switchLabel }
                    },
                ).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f).alpha(if (course.paused || ended) FADED else 1f)) {
            Text(course.title(), style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(times, course.dose).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (status != null) {
                StatusChip(
                    status,
                    if (ended || course.paused) Tone.Neutral else Tone.Done,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        if (!ended) Switch(checked = !course.paused, onCheckedChange = null, enabled = !busy)
        IconButton(onClick = { actions.onDelete(course) }, enabled = !busy, modifier = Modifier.size(48.dp)) {
            Icon(
                HealthIcons.Delete,
                contentDescription = stringResource(R.string.health_course_delete, course.title()),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    initial: LocalTime,
    onDismiss: () -> Unit,
    onPicked: (LocalTime) -> Unit,
) {
    val context = LocalContext.current
    val picker =
        rememberTimePickerState(
            initialHour = initial.hour,
            initialMinute = initial.minute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = picker) },
        confirmButton = {
            TextButton(onClick = {
                onPicked(LocalTime.of(picker.hour, picker.minute))
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.health_cancel))
            }
        },
    )
}
