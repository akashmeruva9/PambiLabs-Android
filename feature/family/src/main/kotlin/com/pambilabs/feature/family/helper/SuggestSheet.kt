package com.pambilabs.feature.family.helper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.family.FamilyLimits
import com.pambilabs.core.data.routines.RoutineLimits
import com.pambilabs.core.designsystem.PambiFilterPill
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.simpleToneColor
import com.pambilabs.feature.family.FamilyNote
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.SectionLabel
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.scheduleText
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** "Suggest a job": what, how often and when, with the promise that the parent decides and checks every payment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SuggestSheet(
    draft: SuggestDraft,
    parent: String,
    onChange: (SuggestDraft) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SuggestForm(draft, parent, onChange, onSend, onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun SuggestForm(
    draft: SuggestDraft,
    parent: String,
    onChange: (SuggestDraft) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
    ) {
        Text(
            stringResource(R.string.suggest_sheet_title, parent),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            singleLine = true,
            label = { Text(stringResource(R.string.suggest_sheet_name)) },
            supportingText = { Text(stringResource(R.string.suggest_sheet_name_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.prompt,
            onValueChange = { onChange(draft.copy(prompt = it)) },
            minLines = 3,
            label = { Text(stringResource(R.string.suggest_sheet_what)) },
            supportingText = {
                Text(
                    stringResource(R.string.suggest_count, draft.prompt.length, FamilyLimits.MAX_PROMPT),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        SectionLabel(stringResource(R.string.suggest_sheet_how_often))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SuggestKind.entries.forEach { kind ->
                PambiFilterPill(
                    label =
                        stringResource(
                            when (kind) {
                                SuggestKind.JustOnce -> R.string.suggest_kind_once
                                SuggestKind.Daily -> R.string.suggest_kind_daily
                                SuggestKind.Weekly -> R.string.suggest_kind_weekly
                                SuggestKind.Monthly -> R.string.suggest_kind_monthly
                            },
                        ),
                    selected = draft.kind == kind,
                    onClick = { onChange(draft.copy(kind = kind)) },
                    role = Role.RadioButton,
                )
            }
        }
        if (draft.kind == SuggestKind.Weekly) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { day ->
                    PambiFilterPill(
                        label = day.getDisplayName(TextStyle.SHORT, locale),
                        selected = draft.day == day,
                        onClick = { onChange(draft.copy(day = day)) },
                        role = Role.RadioButton,
                    )
                }
            }
        }
        if (draft.kind == SuggestKind.Monthly) {
            val earlier = stringResource(R.string.suggest_day_earlier)
            val later = stringResource(R.string.suggest_day_later)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = { onChange(draft.copy(dayOfMonth = (draft.dayOfMonth - 1).coerceAtLeast(1))) },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = earlier },
                    contentPadding = PaddingValues(0.dp),
                ) { Text(stringResource(R.string.suggest_minus), style = MaterialTheme.typography.titleLarge) }
                Text(
                    stringResource(R.string.suggest_day_of_month, draft.dayOfMonth),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                FilledTonalButton(
                    onClick = {
                        val next = (draft.dayOfMonth + 1).coerceAtMost(RoutineLimits.MAX_DAY_OF_MONTH)
                        onChange(draft.copy(dayOfMonth = next))
                    },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = later },
                    contentPadding = PaddingValues(0.dp),
                ) { Text(stringResource(R.string.suggest_plus), style = MaterialTheme.typography.titleLarge) }
            }
        }
        if (draft.kind != SuggestKind.JustOnce) {
            FilledTonalButton(
                onClick = { pickingTime = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(PambiIcons.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(
                        R.string.suggest_time,
                        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(draft.time),
                    ),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        draft.schedule()?.let {
            FamilyNote(scheduleText(it, locale).asString(), PambiIcons.Repeat, SimpleTone.Neutral)
        }
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp)) {
            Icon(
                PambiIcons.Lock,
                contentDescription = null,
                tint = simpleToneColor(SimpleTone.Safe),
                modifier = Modifier.padding(top = 1.dp).size(18.dp),
            )
            Text(
                stringResource(R.string.suggest_preview, parent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        draft.problem?.let {
            Text(it.asString(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = onSend, enabled = draft.canSend, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(
                if (draft.sending) {
                    stringResource(
                        R.string.suggest_sending,
                    )
                } else {
                    stringResource(R.string.suggest_send, parent)
                },
            )
        }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.family_cancel))
        }
    }
    if (pickingTime) {
        val picker = rememberTimePickerState(initialHour = draft.time.hour, initialMinute = draft.time.minute)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            text = { TimePicker(state = picker) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChange(draft.copy(time = LocalTime.of(picker.hour, picker.minute)))
                        pickingTime = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.family_save)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingTime = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.family_cancel))
                }
            },
        )
    }
}
