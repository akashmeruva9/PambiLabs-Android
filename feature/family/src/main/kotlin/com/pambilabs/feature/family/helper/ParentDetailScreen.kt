package com.pambilabs.feature.family.helper

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyProposal
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelpState
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ProposalState
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListDivider
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiStatusColors
import com.pambilabs.core.designsystem.PambiStatusDot
import com.pambilabs.core.designsystem.PambiTag
import com.pambilabs.feature.family.DigestLine
import com.pambilabs.feature.family.LineTone
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.alertLine
import com.pambilabs.feature.family.alertTone
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.digestLine
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.linkChip
import com.pambilabs.feature.family.rememberClockFormat
import com.pambilabs.feature.family.rememberDateTimeFormat
import com.pambilabs.feature.family.scheduleText
import com.pambilabs.feature.family.scopeLineForHelper
import java.time.Instant
import java.time.LocalTime

class ParentDetailActions(
    val onReplyChanged: (String, String) -> Unit,
    val onSendReply: (String) -> Unit,
    val onRecord: (String) -> Unit,
    val onOpenTask: (String) -> Unit,
    val onSuggest: () -> Unit,
    val onWithdraw: (String) -> Unit,
    val onRoutineEnabled: (String, Boolean) -> Unit,
    val onAskForMore: (String) -> Unit,
    val onEditLabel: () -> Unit,
    val onPickTime: () -> Unit,
    val onLeave: () -> Unit,
    val onNoticeDismissed: () -> Unit,
    val onBack: () -> Unit,
)

@Composable
fun ParentDetailRoute(
    onOpenTask: (linkId: String, taskId: String) -> Unit,
    onLeft: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ParentDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(state.left) { if (state.left) onLeft() }
    var pendingRecord by remember { mutableStateOf<String?>(null) }
    val askMic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val id = pendingRecord
            if (granted && id != null) viewModel.onRecordTap(id) else viewModel.onMicDenied()
        }
    ParentDetailScreen(
        state = state,
        actions =
            ParentDetailActions(
                onReplyChanged = viewModel::onReplyChanged,
                onSendReply = viewModel::onSendReply,
                onRecord = { id ->
                    val granted =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        viewModel.onRecordTap(id)
                    } else {
                        pendingRecord = id
                        askMic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onOpenTask = { taskId -> state.link?.let { onOpenTask(it.id, taskId) } },
                onSuggest = viewModel::onOpenSuggest,
                onWithdraw = viewModel::onWithdraw,
                onRoutineEnabled = viewModel::onRoutineEnabled,
                onAskForMore = viewModel::onAskForMore,
                onEditLabel = viewModel::onEditLabel,
                onPickTime = viewModel::onPickTime,
                onLeave = viewModel::onLeave,
                onNoticeDismissed = viewModel::onNoticeDismissed,
                onBack = onBack,
            ),
        modifier = modifier,
    )
    val name = state.link?.displayName(stringResource(R.string.family_parent)).orEmpty()
    state.suggest?.let {
        SuggestSheet(
            draft = it,
            parent = name,
            onChange = viewModel::onSuggestChanged,
            onSend = viewModel::onSendSuggest,
            onDismiss = viewModel::onCloseSuggest,
        )
    }
    state.labelDraft?.let { draft ->
        AlertDialog(
            onDismissRequest = viewModel::onLabelDismissed,
            title = { Text(stringResource(R.string.parent_label_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = viewModel::onLabelChanged,
                    singleLine = true,
                    label = { Text(stringResource(R.string.parent_label_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::onSaveLabel,
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.family_save))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onLabelDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.family_cancel))
                }
            },
        )
    }
    if (state.pickingTime) {
        DigestTimeDialog(
            initial = state.link?.digestTime ?: LocalTime.of(DEFAULT_DIGEST_HOUR, 0),
            onPicked = viewModel::onDigestTime,
            onDismiss = viewModel::onTimeDismissed,
        )
    }
    if (state.confirmLeave) {
        AlertDialog(
            onDismissRequest = viewModel::onLeaveDismissed,
            title = { Text(stringResource(R.string.parent_leave_title, name)) },
            text = { Text(stringResource(R.string.parent_leave_body, name)) },
            confirmButton = {
                TextButton(onClick = viewModel::onLeaveConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.parent_leave_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onLeaveDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.family_cancel))
                }
            },
        )
    }
}

private const val DEFAULT_DIGEST_HOUR = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DigestTimeDialog(
    initial: LocalTime,
    onPicked: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val picker = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.parent_digest_time_title)) },
        text = { TimePicker(state = picker) },
        confirmButton = {
            TextButton(onClick = {
                onPicked(LocalTime.of(picker.hour, picker.minute))
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.family_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.family_cancel))
            }
        },
    )
}

@Composable
internal fun ParentDetailScreen(
    state: ParentDetailUiState,
    actions: ParentDetailActions,
    modifier: Modifier = Modifier,
    now: Instant = Instant.now(),
) {
    val link = state.link
    val name = link?.displayName(stringResource(R.string.family_parent)) ?: stringResource(R.string.family_parent)
    Column(modifier = modifier.fillMaxSize()) {
        StandardTopBar(name, actions.onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            state.problem?.let { PambiInfoNote(it.asString(), accent = true) }
            state.notice?.let {
                Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    PambiInfoNote(it.asString(), accent = true)
                    TextButton(onClick = actions.onNoticeDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.family_ok))
                    }
                }
            }
            if (link == null) return@Column
            if (link.state != LinkState.Active) {
                PambiInfoNote(linkChip(link, name, now).asString(), accent = link.state.isLive)
                Text(
                    stringResource(
                        if (link.state.isLive) R.string.parent_not_active_waiting else R.string.parent_not_active_ended,
                        name,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Digest(state, name)
                Alerts(state.alerts, name)
                Help(state, name, actions)
                Suggestions(state, name, actions)
                Shares(state, name, actions)
            }
            PambiSectionHeader(stringResource(R.string.parent_settings_header))
            PambiGroupedCard {
                PambiActionRow(PambiIcons.Family, stringResource(R.string.parent_label_row, name), actions.onEditLabel)
                if (link.state.isLive) {
                    val time = link.digestTime
                    PambiActionRow(
                        PambiIcons.Bell,
                        if (time != null) {
                            stringResource(R.string.parent_digest_time_row, rememberLocalTime(time))
                        } else {
                            stringResource(R.string.parent_digest_time_row_default)
                        },
                        actions.onPickTime,
                    )
                }
                PambiActionRow(PambiIcons.Close, stringResource(R.string.parent_leave), actions.onLeave, danger = true)
            }
            Spacer16()
        }
    }
}

@Composable
private fun rememberLocalTime(time: LocalTime): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val format =
        java.time.format.DateTimeFormatter
            .ofLocalizedTime(java.time.format.FormatStyle.SHORT)
    return format.withLocale(locale).format(time)
}

@Composable
private fun Spacer16() =
    androidx.compose.foundation.layout
        .Spacer(Modifier.heightIn(min = 16.dp))

@Composable
private fun toneColor(tone: LineTone): Color =
    when (tone) {
        LineTone.Good -> PambiStatusColors.Ok
        LineTone.Attention -> MaterialTheme.colorScheme.primary
        LineTone.Warning -> MaterialTheme.colorScheme.error
        LineTone.Calm -> MaterialTheme.colorScheme.outline
    }

@Composable
private fun Digest(
    state: ParentDetailUiState,
    name: String,
) {
    PambiSectionHeader(stringResource(R.string.parent_today_header))
    if (!state.has(FamilyScopes.DIGEST)) {
        PambiInfoNote(stringResource(R.string.parent_digest_not_shared, name))
        return
    }
    val clock = rememberClockFormat()
    val lines =
        state.digest
            ?.items
            ?.map { digestLine(it, name, clock) }
            .orEmpty()
    PambiGroupedCard {
        if (lines.isEmpty()) {
            Text(
                if (state.digest == null) {
                    stringResource(R.string.family_loading)
                } else {
                    stringResource(R.string.parent_digest_empty, name)
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        lines.forEachIndexed { i, line ->
            DigestRow(line)
            if (i < lines.lastIndex) PambiListDivider(startIndent = 36.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DigestRow(line: DigestLine) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(
                    mergeDescendants = true,
                ) {}
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        PambiStatusDot(toneColor(line.tone), Modifier.padding(top = 8.dp))
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(line.title.asString(), style = MaterialTheme.typography.titleMedium)
            line.detail?.let {
                Text(
                    it.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (line.tone ==
                            LineTone.Attention
                        ) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            line.goal?.let {
                Text(
                    stringResource(R.string.parent_goal_quoted, it),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                )
            }
            line.siteAndTotal?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (line.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    line.tags.forEach { PambiTag(it.asString()) }
                }
            }
        }
    }
}

@Composable
private fun Alerts(
    alerts: List<FamilyAlert>,
    name: String,
) {
    if (alerts.isEmpty()) return
    val format = rememberDateTimeFormat()
    PambiSectionHeader(
        stringResource(R.string.parent_alerts_header),
        count = alerts.count { !it.seen }.takeIf { it > 0 },
    )
    PambiGroupedCard {
        alerts.forEachIndexed { i, alert ->
            Row(
                verticalAlignment = Alignment.Top,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics(
                            mergeDescendants = true,
                        ) {}
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                PambiStatusDot(toneColor(alertTone(alert.kind)), Modifier.padding(top = 8.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(alertLine(alert, name).asString(), style = MaterialTheme.typography.bodyLarge)
                    alert.createdAt?.let {
                        Text(
                            format(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!alert.seen) {
                    PambiTag(
                        stringResource(R.string.parent_alert_new),
                        accent = true,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            if (i < alerts.lastIndex) PambiListDivider(startIndent = 36.dp)
        }
    }
}

@Composable
private fun Help(
    state: ParentDetailUiState,
    name: String,
    actions: ParentDetailActions,
) {
    if (state.help.isEmpty()) return
    val format = rememberDateTimeFormat()
    PambiSectionHeader(
        stringResource(R.string.parent_help_header),
        count =
            state.help
                .count {
                    it.state ==
                        HelpState.Open
                }.takeIf { it > 0 },
    )
    state.help.forEach { help -> HelpCard(help, state, name, format, actions) }
}

@Composable
private fun HelpCard(
    help: HelpRequest,
    state: ParentDetailUiState,
    name: String,
    format: (Instant) -> String,
    actions: ParentDetailActions,
) {
    val open = help.state == HelpState.Open
    val recording = state.recordingFor == help.id
    val sending = state.sendingReply == help.id
    PambiGroupedCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (help.text.isBlank()) {
                    stringResource(R.string.parent_help_asked, name)
                } else {
                    stringResource(R.string.parent_help_asked_words, name, help.text)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            help.createdAt?.let {
                Text(
                    format(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            help.taskId?.let { taskId ->
                OutlinedButton(
                    onClick = { actions.onOpenTask(taskId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.parent_help_see_task, name))
                }
            }
            help.replies.forEach { reply ->
                Text(
                    if (reply.mine) {
                        stringResource(R.string.parent_help_you_said, reply.text)
                    } else {
                        val who = reply.from.orEmpty().ifBlank { name }
                        stringResource(R.string.parent_help_other_said, who, reply.text)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.replyDrafts[help.id].orEmpty(),
                        onValueChange = { actions.onReplyChanged(help.id, it) },
                        enabled = !sending && !recording,
                        label = { Text(stringResource(R.string.parent_reply_hint, name)) },
                        modifier = Modifier.weight(1f),
                    )
                    val micLabel =
                        if (recording) {
                            stringResource(R.string.parent_reply_stop_recording)
                        } else {
                            stringResource(R.string.parent_reply_record)
                        }
                    FilledIconButton(
                        onClick = { actions.onRecord(help.id) },
                        enabled = !sending,
                        colors =
                            if (recording) {
                                IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                IconButtonDefaults.filledIconButtonColors()
                            },
                        modifier =
                            Modifier
                                .padding(start = 8.dp)
                                .size(56.dp)
                                .semantics { stateDescription = micLabel },
                    ) {
                        Icon(if (recording) PambiIcons.Stop else PambiIcons.Mic, contentDescription = micLabel)
                    }
                }
                if (recording) {
                    Text(
                        stringResource(R.string.parent_recording, state.recordSeconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Button(
                    onClick = { actions.onSendReply(help.id) },
                    enabled = !sending && !recording && state.replyDrafts[help.id].orEmpty().isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (sending) R.string.parent_reply_sending else R.string.parent_reply_send))
                }
                Text(
                    stringResource(R.string.parent_reply_note, name),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Suggestions(
    state: ParentDetailUiState,
    name: String,
    actions: ParentDetailActions,
) {
    if (!state.has(FamilyScopes.SUGGEST)) return
    PambiSectionHeader(stringResource(R.string.parent_suggest_header))
    PambiGroupedCard {
        PambiActionRow(
            PambiIcons.Idea,
            stringResource(R.string.parent_suggest_button),
            actions.onSuggest,
            accent = true,
        )
        state.proposals.forEach { p ->
            PambiListDivider(startIndent = 16.dp)
            ProposalRow(p, actions)
        }
    }
    if (state.routines.isNotEmpty()) {
        PambiSectionHeader(stringResource(R.string.parent_routines_header))
        PambiGroupedCard {
            state.routines.forEachIndexed { i, routine ->
                RoutineRow(routine, actions)
                if (i < state.routines.lastIndex) PambiListDivider(startIndent = 16.dp)
            }
        }
    }
}

@Composable
private fun ProposalRow(
    p: FamilyProposal,
    actions: ParentDetailActions,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(
                    when (p.state) {
                        ProposalState.Pending -> R.string.proposal_pending
                        ProposalState.Accepted -> R.string.proposal_accepted
                        ProposalState.Declined -> R.string.proposal_declined
                        ProposalState.Expired -> R.string.proposal_expired
                        ProposalState.Withdrawn -> R.string.proposal_withdrawn
                        ProposalState.Unknown -> R.string.proposal_unknown
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (p.state == ProposalState.Pending) {
            TextButton(onClick = { actions.onWithdraw(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.proposal_withdraw))
            }
        }
    }
}

@Composable
private fun RoutineRow(
    routine: Routine,
    actions: ParentDetailActions,
) {
    val label = stringResource(if (routine.enabled) R.string.parent_routine_on else R.string.parent_routine_paused)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(routine.title.ifBlank { routine.prompt }, style = MaterialTheme.typography.titleMedium)
            Text(
                scheduleText(routine.schedule).asString() + " · " + label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = routine.enabled,
            onCheckedChange = { actions.onRoutineEnabled(routine.id, it) },
            modifier = Modifier.semantics { stateDescription = label },
        )
    }
}

@Composable
private fun Shares(
    state: ParentDetailUiState,
    name: String,
    actions: ParentDetailActions,
) {
    val link = state.link ?: return
    PambiSectionHeader(stringResource(R.string.parent_shares_header, name))
    PambiGroupedCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shared = (FamilyScopes.ORDER + FamilyScopes.SOS).filter { it in link.scopes || it == FamilyScopes.SOS }
            shared.forEach { scope ->
                scopeLineForHelper(scope, name)?.let {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            PambiIcons.Check,
                            contentDescription = null,
                            modifier = Modifier.padding(top = 2.dp).size(20.dp),
                        )
                        Text(
                            it.asString(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.parent_shares_owner_decides, name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.askable.forEach { scope ->
            PambiListDivider(startIndent = 16.dp)
            val asked = scope in state.requested
            PambiActionRow(
                icon = PambiIcons.Send,
                label =
                    if (asked) {
                        stringResource(R.string.parent_asked_label)
                    } else {
                        stringResource(R.string.parent_ask_for, askLabel(scope))
                    },
                onClick = { actions.onAskForMore(scope) },
                enabled = !asked,
            )
        }
    }
}

@Composable
private fun askLabel(scope: String): String =
    stringResource(
        when (scope) {
            FamilyScopes.TASK_DETAILS -> R.string.parent_ask_task_details
            FamilyScopes.INACTIVITY -> R.string.parent_ask_inactivity
            FamilyScopes.DIGEST -> R.string.parent_ask_digest
            else -> R.string.parent_ask_suggest
        },
    )
