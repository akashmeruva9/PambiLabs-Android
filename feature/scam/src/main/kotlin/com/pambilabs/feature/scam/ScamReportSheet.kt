package com.pambilabs.feature.scam

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamMedium
import com.pambilabs.core.data.scam.ScamReportError
import com.pambilabs.core.data.scam.ScamReportPortal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the confirm sheet can ask for. */
internal data class ReportActions(
    val onChange: ((ReportDraft) -> ReportDraft) -> Unit,
    val onStart: () -> Unit,
    val onDismiss: () -> Unit,
    /** Opens the dialler with 1930 filled in; the user presses call. */
    val onCall1930: () -> Unit,
)

/**
 * "Report it with Pambi": the user checks what will be reported and types what the check could not know (the full
 * number, which it masked). Nothing is filed here: Pambi fills the official form in a chat and stops before Submit,
 * which stays the user's own tap (CLAUDE.md §1A).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportSheet(
    draft: ReportDraft,
    check: ScamCheck,
    actions: ReportActions,
) {
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        ReportForm(draft, check, actions)
    }
}

/** The sheet's content, on its own so screenshots can show it in full. */
@Composable
internal fun ReportForm(
    draft: ReportDraft,
    check: ScamCheck,
    actions: ReportActions,
    modifier: Modifier = Modifier,
) {
    val complaint = draft.portal == ScamReportPortal.NcrpComplaint
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .animateContentSize()
                .testTag(REPORT_FORM_TAG),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftIcon(ScamIcons.Shield, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(
                    stringResource(if (complaint) R.string.scam_report_title_complaint else R.string.scam_report_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(portalName(draft.portal)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (draft.moneyLost) MoneyLost(actions.onCall1930)

        What(check, draft)
        if (draft.portal != ScamReportPortal.NcrpComplaint || draft.medium != ScamMedium.Other) {
            MediumChips(draft, actions.onChange)
        }
        OutlinedTextField(
            value = draft.sender,
            onValueChange = { v -> actions.onChange { it.copy(sender = v.take(MAX_SENDER)) } },
            label = { Text(stringResource(R.string.scam_report_sender)) },
            supportingText =
                draft.maskedNumbers.firstOrNull()?.let { masked ->
                    { Text(stringResource(R.string.scam_report_sender_hint, masked.takeLast(LAST_DIGITS))) }
                },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = if (draft.medium == ScamMedium.Sms) KeyboardType.Text else KeyboardType.Phone,
                ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.link,
            onValueChange = { v -> actions.onChange { it.copy(link = v.take(MAX_LINK)) } },
            label = { Text(stringResource(R.string.scam_report_link)) },
            supportingText = { Text(stringResource(R.string.scam_report_link_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        WhenChips(draft, actions.onChange)
        Description(draft, actions.onChange)
        SwitchRow(
            title = stringResource(R.string.scam_report_money_lost),
            subtitle = stringResource(R.string.scam_report_money_lost_hint),
            checked = draft.moneyLost,
            onChange = { on -> actions.onChange { it.copy(moneyLost = on) } },
        )
        if (draft.moneyLost) {
            OutlinedTextField(
                value = draft.amount,
                onValueChange = { v ->
                    actions.onChange { it.copy(amount = v.filter { c -> c.isDigit() }.take(MAX_AMOUNT)) }
                },
                label = { Text(stringResource(R.string.scam_report_amount)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.transactionId,
                onValueChange = { v -> actions.onChange { it.copy(transactionId = v.take(MAX_TXN)) } },
                label = { Text(stringResource(R.string.scam_report_transaction)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (draft.canAttach && !complaint) {
            SwitchRow(
                title = stringResource(R.string.scam_report_attach),
                subtitle = stringResource(R.string.scam_report_attach_hint),
                checked = draft.attach,
                onChange = { on -> actions.onChange { it.copy(attach = on) } },
            )
        }
        Note(
            stringResource(
                if (complaint) R.string.scam_report_note_complaint else R.string.scam_report_note,
            ),
        )
        draft.error?.let { ErrorLine(it) }
        Button(
            onClick = actions.onStart,
            enabled = draft.canStart,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            if (draft.busy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    stringResource(if (complaint) R.string.scam_report_start_complaint else R.string.scam_report_start),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        TextButton(onClick = actions.onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.scam_report_cancel))
        }
    }
}

private fun portalName(p: ScamReportPortal): Int =
    when (p) {
        ScamReportPortal.Chakshu -> R.string.scam_report_on_chakshu
        ScamReportPortal.NcrpSuspect -> R.string.scam_report_on_cybercrime
        ScamReportPortal.NcrpComplaint -> R.string.scam_report_on_complaint
    }

/** Money already gone: 1930 first, in red, before anything else. Reporting online does not replace the call. */
@Composable
private fun MoneyLost(onCall: () -> Unit) {
    val red = Color(0xFFB3261E)
    val hint = stringResource(R.string.scam_opens_dialer)
    val label = stringResource(R.string.scam_report_call_1930)
    Button(
        onClick = onCall,
        colors = ButtonDefaults.buttonColors(containerColor = red, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { contentDescription = "$label. $hint" },
    ) {
        Icon(ScamIcons.Phone, contentDescription = null, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
    Text(
        stringResource(R.string.scam_report_1930_why),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What will be reported, read first: the kind of scam as Pambi's check named it. */
@Composable
private fun What(
    check: ScamCheck,
    draft: ReportDraft,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.scam_report_what))
        Text(
            typeLabel(check) ?: stringResource(R.string.scam_type_other),
            style = MaterialTheme.typography.titleMedium,
        )
        if (draft.portal == ScamReportPortal.Chakshu) {
            Text(
                stringResource(R.string.scam_report_chakshu_scope),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediumChips(
    draft: ReportDraft,
    onChange: ((ReportDraft) -> ReportDraft) -> Unit,
) {
    val options =
        buildList {
            add(ScamMedium.Call to R.string.scam_report_medium_call)
            add(ScamMedium.Sms to R.string.scam_report_medium_sms)
            add(ScamMedium.WhatsApp to R.string.scam_report_medium_whatsapp)
            if (draft.portal != ScamReportPortal.Chakshu) add(ScamMedium.Other to R.string.scam_report_medium_other)
        }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.scam_report_how))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (m, label) ->
                FilterChip(
                    selected = draft.medium == m,
                    onClick = { onChange { it.copy(medium = m) } },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhenChips(
    draft: ReportDraft,
    onChange: ((ReportDraft) -> ReportDraft) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val yesterday = draft.today.minusDays(1)
    val other = draft.receivedOn != draft.today && draft.receivedOn != yesterday
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.scam_report_when))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.receivedOn == draft.today,
                onClick = { onChange { it.copy(receivedOn = it.today) } },
                label = { Text(stringResource(R.string.scam_report_today)) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = draft.receivedOn == yesterday,
                onClick = { onChange { it.copy(receivedOn = yesterday) } },
                label = { Text(stringResource(R.string.scam_report_yesterday)) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = other,
                onClick = { picking = true },
                label = {
                    Text(
                        if (other) {
                            draft.receivedOn.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        } else {
                            stringResource(R.string.scam_report_pick_date)
                        },
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    if (picking) {
        val earliest = draft.earliest
        val today = draft.today
        val state =
            rememberDatePickerState(
                initialSelectedDateMillis = draft.receivedOn.toEpochMillis(),
                selectableDates =
                    object : SelectableDates {
                        override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                            val d = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                            return d in earliest..today
                        }
                    },
            )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange { it.copy(receivedOn = d) }
                    }
                    picking = false
                }) { Text(stringResource(R.string.scam_report_date_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.scam_report_cancel)) }
            },
        ) { DatePicker(state = state) }
    }
}

private fun LocalDate.toEpochMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

@Composable
private fun Description(
    draft: ReportDraft,
    onChange: ((ReportDraft) -> ReportDraft) -> Unit,
) {
    val p = draft.portal
    val short = draft.descriptionLength < p.minDescription
    OutlinedTextField(
        value = draft.description,
        onValueChange = { v -> onChange { it.copy(description = v.take(it.portal.maxDescription)) } },
        label = { Text(stringResource(R.string.scam_report_description)) },
        supportingText = {
            Text(
                if (short) {
                    pluralStringResource(
                        R.plurals.scam_report_description_short,
                        p.minDescription,
                        p.minDescription,
                        draft.descriptionLength,
                    )
                } else {
                    stringResource(R.string.scam_report_description_count, draft.descriptionLength, p.maxDescription)
                },
            )
        },
        isError = short,
        minLines = 4,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** What happens next, in plain words: Pambi fills, the user checks and presses Submit. */
@Composable
private fun Note(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            ScamIcons.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(18.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun ErrorLine(error: ScamReportError) {
    val res =
        when (error) {
            ScamReportError.Network -> R.string.scam_report_error_network
            ScamReportError.SignedOut -> R.string.scam_error_signed_out
            ScamReportError.CheckExpired -> R.string.scam_report_error_expired
            ScamReportError.MoneyLost -> R.string.scam_report_error_money_lost
            ScamReportError.TooOld -> R.string.scam_report_error_too_old
            ScamReportError.Invalid -> R.string.scam_report_error_invalid
            ScamReportError.TooMany -> R.string.scam_report_error_too_many
            ScamReportError.Server -> R.string.scam_report_error_server
        }
    Text(
        stringResource(res),
        style = MaterialTheme.typography.bodyMedium,
        color = dangerColor(),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The verdict's own words for the description, never the message: the kind of scam and the first reasons. */
@Composable
internal fun reportDescription(check: ScamCheck): String {
    val type = typeLabel(check) ?: stringResource(R.string.scam_type_other)
    val reasons = check.reasons.take(2).joinToString(" ") { it.text.trim() }
    return stringResource(R.string.scam_report_description_template, type, reasons).trim()
}

internal const val REPORT_FORM_TAG = "scam-report-form"

private const val MAX_SENDER = 40
private const val MAX_LINK = 500
private const val MAX_AMOUNT = 9
private const val MAX_TXN = 40
private const val LAST_DIGITS = 4
