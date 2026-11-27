package com.pambilabs.feature.health

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.core.data.health.SkipReason
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListDivider
import com.pambilabs.core.designsystem.PambiSectionHeader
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
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") { HealthTopBar(stringResource(R.string.health_schedule), actions.onBack) }
            when {
                state.loading -> {
                    item(key = "loading") { WorkingState(stringResource(R.string.health_loading)) }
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
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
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

@Composable
private fun rememberClockFormatter(): DateTimeFormatter {
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    return remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a") }
}

private fun MedicineCourse.title(): String = listOfNotNull(medicine, strength).joinToString(" ")

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.proposals(
    state: ScheduleUiState,
    actions: ScheduleActions,
    clock: DateTimeFormatter,
    onEdit: (Editing) -> Unit,
) {
    if (state.proposals.isEmpty() && state.skipped.isEmpty()) return
    item(key = "p-head") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PambiSectionHeader(stringResource(R.string.health_proposals_title))
            Text(stringResource(R.string.health_proposals_body), style = MaterialTheme.typography.bodyLarge)
        }
    }
    items(state.proposals, key = { "p-${it.proposal.line}" }) { edit ->
        val p = edit.proposal
        val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        PambiGroupedCard {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        listOfNotNull(p.medicine, p.strength).joinToString(" "),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    p.dose?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        p.endDate?.let { end ->
                            stringResource(R.string.health_dates_range, p.startDate.format(dates), end.format(dates))
                        } ?: run {
                            stringResource(R.string.health_dates_open, p.startDate.format(dates))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    edit.times.forEachIndexed { index, time ->
                        val shown = clock.format(time)
                        val change = stringResource(R.string.health_time_change, shown)
                        val remove = stringResource(R.string.health_remove_time, shown)
                        InputChip(
                            selected = edit.include,
                            enabled = edit.include,
                            onClick = { onEdit(Editing(p.line, index, time)) },
                            label = { Text(shown, style = MaterialTheme.typography.titleMedium) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { actions.onTimeRemoved(p.line, index) },
                                    enabled = edit.include && edit.times.size > 1,
                                    modifier = Modifier.size(32.dp).semantics { contentDescription = remove },
                                ) {
                                    Icon(
                                        HealthIcons.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = change },
                        )
                    }
                    if (edit.times.size < com.pambilabs.core.data.health.HealthLimits.MAX_TIMES) {
                        AssistChip(
                            onClick = { onEdit(Editing(p.line, null, edit.times.lastOrNull()?.plusHours(1) ?: NOON)) },
                            enabled = edit.include,
                            label = { Text(stringResource(R.string.health_add_time)) },
                            leadingIcon = {
                                Icon(
                                    HealthIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                PambiListDivider(startIndent = 16.dp)
                SwitchRow(
                    title = stringResource(R.string.health_include),
                    subtitle = null,
                    checked = edit.include,
                    onChange = { actions.onInclude(p.line, it) },
                )
            }
        }
    }
    state.skipped.forEach { skipped ->
        item(key = "skip-${skipped.line}") {
            val text =
                when (skipped.why) {
                    SkipReason.AsNeeded -> R.string.health_skipped_as_needed
                    SkipReason.Unclear -> R.string.health_skipped_unclear
                    SkipReason.Other -> R.string.health_skipped_other
                }
            PambiInfoNote(stringResource(text, skipped.line.toString()))
        }
    }
    if (state.proposals.isNotEmpty()) {
        item(key = "turn-on") {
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

private val NOON: LocalTime = LocalTime.NOON

private fun LazyListScope.courses(
    state: ScheduleUiState,
    actions: ScheduleActions,
    clock: DateTimeFormatter,
    today: LocalDate,
) {
    item(
        key = "c-head",
    ) { PambiSectionHeader(stringResource(R.string.health_courses_title), count = state.courses.size) }
    if (state.courses.isEmpty()) {
        item(key = "c-empty") { PambiInfoNote(stringResource(R.string.health_courses_empty)) }
        return
    }
    item(key = "c-list") {
        PambiGroupedCard {
            state.courses.forEachIndexed { index, course ->
                CourseRow(course, course.id in state.busyCourses, clock, today, actions)
                if (index != state.courses.lastIndex) PambiListDivider(startIndent = 16.dp)
            }
        }
    }
}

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
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(course.title(), style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(times, course.dose, status).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { actions.onDelete(course) }, enabled = !busy, modifier = Modifier.size(48.dp)) {
                Icon(
                    HealthIcons.Delete,
                    contentDescription = stringResource(R.string.health_course_delete, course.title()),
                )
            }
        }
        if (!ended) {
            SwitchRow(
                title = stringResource(R.string.health_course_switch, course.title()),
                subtitle = null,
                checked = !course.paused,
                enabled = !busy,
                onChange = { on -> actions.onPaused(course, !on) },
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
