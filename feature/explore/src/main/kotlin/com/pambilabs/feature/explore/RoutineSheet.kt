package com.pambilabs.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.routines.RoutineLimits
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Making or changing a routine: its name, what Pambi should do, when, and whether it is active. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RoutineSheet(
    editor: RoutineEditor,
    today: LocalDate,
    formatter: ScheduleFormatter,
    actions: ExploreActions,
) {
    var picking by rememberSaveable { mutableStateOf(Picker.None) }
    ModalBottomSheet(
        onDismissRequest = actions.onEditorDismissed,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(
                    if (editor.isNew) R.string.explore_sheet_new_title else R.string.explore_sheet_edit_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedTextField(
                value = editor.title,
                onValueChange = actions.onTitle,
                label = { Text(stringResource(R.string.explore_field_title)) },
                placeholder = { Text(stringResource(R.string.explore_field_title_hint)) },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.prompt,
                onValueChange = actions.onPrompt,
                label = { Text(stringResource(R.string.explore_field_prompt)) },
                placeholder = { Text(stringResource(R.string.explore_field_prompt_hint)) },
                minLines = 2,
                maxLines = 5,
                isError = editor.prompt.isNotBlank() && !editor.promptOk,
                supportingText =
                    if (editor.prompt.isNotBlank() && !editor.promptOk) {
                        { Text(stringResource(R.string.explore_field_prompt_short)) }
                    } else {
                        null
                    },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            GroupTitle(stringResource(R.string.explore_sheet_when), modifier = Modifier.padding(top = 4.dp))
            if (editor.customKind != null) {
                InfoNote(stringResource(R.string.explore_custom_schedule_note))
            } else {
                ScheduleEditor(editor, formatter, onPick = { picking = it }, actions = actions)
            }

            ActiveSwitch(editor.enabled, actions.onEnabled)
            InfoNote(stringResource(R.string.explore_sheet_review_note))

            editor.error?.let {
                Text(
                    text = stringResource(it.messageRes()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Button(
                onClick = actions.onSave,
                enabled = editor.canSave,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                if (editor.isSaving) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
                }
                Text(stringResource(if (editor.isNew) R.string.explore_save else R.string.explore_save_changes))
            }
            if (!editor.isNew) {
                if (editor.chatId.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            actions.onEditorDismissed()
                            actions.onOpenChat(editor.chatId)
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Icon(ExploreIcons.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.explore_open_chat), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                TextButton(
                    onClick = actions.onDelete,
                    enabled = !editor.isDeleting && !editor.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(
                        ExploreIcons.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        stringResource(R.string.explore_delete),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }

    when (picking) {
        Picker.Time -> TimeDialog(editor.time, onDone = actions.onTime, onClose = { picking = Picker.None })
        Picker.Date -> DateDialog(editor.date, today, onDone = actions.onDate, onClose = { picking = Picker.None })
        Picker.DayOfMonth -> DayOfMonthDialog(editor.dayOfMonth, actions.onDayOfMonth) { picking = Picker.None }
        Picker.None -> Unit
    }
    if (editor.confirmingDelete) {
        AlertDialog(
            onDismissRequest = actions.onDeleteDismissed,
            title = { Text(stringResource(R.string.explore_delete_title, editor.title)) },
            text = { Text(stringResource(R.string.explore_delete_body)) },
            confirmButton = {
                TextButton(onClick = actions.onDeleteConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.explore_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onDeleteDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.explore_cancel))
                }
            },
        )
    }
}

private enum class Picker { None, Time, Date, DayOfMonth }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditor(
    editor: RoutineEditor,
    formatter: ScheduleFormatter,
    onPick: (Picker) -> Unit,
    actions: ExploreActions,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) {
        ScheduleKind.entries.forEach { kind ->
            ChoicePill(stringResource(kind.labelRes()), editor.kind == kind, onClick = { actions.onKind(kind) })
        }
    }
    if (editor.kind == ScheduleKind.Manual) {
        Text(
            stringResource(R.string.explore_kind_manual_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (editor.kind == ScheduleKind.Weekly) {
        Text(
            stringResource(R.string.explore_pick_days),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WeekdayChips(editor.days, formatter, actions.onDayToggled)
        if (editor.days.isEmpty()) {
            Text(
                stringResource(R.string.explore_pick_days_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    Grouped {
        if (editor.kind == ScheduleKind.Once) {
            PickerRow(ExploreIcons.Clock, R.string.explore_pick_date, formatter.date(editor.date)) {
                onPick(Picker.Date)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (editor.kind == ScheduleKind.Monthly) {
            PickerRow(
                ExploreIcons.Repeat,
                R.string.explore_pick_day_of_month,
                stringResource(R.string.explore_day_of_month_value, editor.dayOfMonth),
            ) { onPick(Picker.DayOfMonth) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        PickerRow(ExploreIcons.Clock, R.string.explore_pick_time, formatter.time(editor.time)) {
            onPick(Picker.Time)
        }
    }
    editor.schedule?.let {
        Text(
            formatter.schedule(it),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Monday to Sunday as round toggles, in the user's language, at least 48dp each. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekdayChips(
    selected: Set<DayOfWeek>,
    formatter: ScheduleFormatter,
    onToggle: (DayOfWeek) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { day ->
            val on = day in selected
            val name = formatter.dayName(day)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .heightIn(min = 48.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .toggleable(value = on, role = Role.Checkbox, onValueChange = { onToggle(day) }),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (on) colors.onSurface else Color.Transparent)
                            .border(1.dp, if (on) colors.onSurface else colors.outlineVariant, CircleShape),
                ) {
                    Text(
                        name.take(DAY_LETTERS),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) colors.surface else colors.onSurface,
                        maxLines = 1,
                        modifier = Modifier.semantics { contentDescription = name },
                    )
                }
            }
        }
    }
}

private const val DAY_LETTERS = 3

@Composable
private fun PickerRow(
    icon: ImageVector,
    label: Int,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ActiveSwitch(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Grouped {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.explore_enabled), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(if (enabled) R.string.explore_enabled_on else R.string.explore_enabled_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    initial: LocalTime,
    onDone: (LocalTime) -> Unit,
    onClose: () -> Unit,
) {
    val is24 =
        android.text.format.DateFormat
            .is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initial.hour, initial.minute, is24)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.explore_pick_time_title)) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = {
                onDone(LocalTime.of(state.hour, state.minute))
                onClose()
            }) { Text(stringResource(R.string.explore_ok)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.explore_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(
    initial: LocalDate,
    today: LocalDate,
    onDone: (LocalDate) -> Unit,
    onClose: () -> Unit,
) {
    // The picker works in UTC milliseconds at midnight.
    fun millis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val first = millis(today)
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = millis(if (initial.isBefore(today)) today else initial),
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= first

                    override fun isSelectableYear(year: Int): Boolean = year >= today.year
                },
        )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let {
                    onDone(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onClose()
            }) { Text(stringResource(R.string.explore_ok)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.explore_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

/** Days 1 to 28 as a grid, so a monthly routine runs in every month. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayOfMonthDialog(
    selected: Int,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.explore_pick_day_of_month)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.explore_pick_day_of_month_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(modifier = Modifier.selectableGroup()) {
                    (1..RoutineLimits.MAX_DAY_OF_MONTH).forEach { day ->
                        val on = day == selected
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (on) colors.onSurface else Color.Transparent)
                                    .selectable(selected = on, role = Role.RadioButton, onClick = {
                                        onPick(day)
                                        onClose()
                                    }),
                        ) {
                            Text(
                                day.toString(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (on) colors.surface else colors.onSurface,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.explore_cancel)) } },
    )
}

private fun ScheduleKind.labelRes(): Int =
    when (this) {
        ScheduleKind.Manual -> R.string.explore_kind_manual
        ScheduleKind.Once -> R.string.explore_kind_once
        ScheduleKind.Daily -> R.string.explore_kind_daily
        ScheduleKind.Weekdays -> R.string.explore_kind_weekdays
        ScheduleKind.Weekly -> R.string.explore_kind_weekly
        ScheduleKind.Monthly -> R.string.explore_kind_monthly
    }
