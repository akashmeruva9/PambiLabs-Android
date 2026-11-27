package com.pambilabs.feature.family.helper

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.AlertKind
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyProposal
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelpState
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ProposalState
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiStatusColors
import com.pambilabs.core.designsystem.PambiStatusDot
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.core.designsystem.simpleToneColor
import com.pambilabs.core.designsystem.simpleToneContainer
import com.pambilabs.feature.family.DigestLine
import com.pambilabs.feature.family.FamilyDivider
import com.pambilabs.feature.family.FamilyGroup
import com.pambilabs.feature.family.FamilyNote
import com.pambilabs.feature.family.LineTone
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.SectionLabel
import com.pambilabs.feature.family.StatusChip
import com.pambilabs.feature.family.alertLine
import com.pambilabs.feature.family.alertTone
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.digestLine
import com.pambilabs.feature.family.digestSummary
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.linkChip
import com.pambilabs.feature.family.rememberClockFormat
import com.pambilabs.feature.family.rememberDateTimeFormat
import com.pambilabs.feature.family.scheduleText
import com.pambilabs.feature.family.scopeIcon
import com.pambilabs.feature.family.scopeLineForHelper
import java.time.Duration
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
        StandardTopBar(null, actions.onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
        ) {
            if (link != null) Header(link, name, now) else Text(name, style = MaterialTheme.typography.headlineMedium)
            state.problem?.let { FamilyNote(it.asString(), PambiIcons.Warning, SimpleTone.Danger) }
            state.notice?.let {
                Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    FamilyNote(it.asString(), PambiIcons.Check, SimpleTone.Safe)
                    TextButton(onClick = actions.onNoticeDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.family_ok))
                    }
                }
            }
            if (link == null) return@Column
            if (link.state != LinkState.Active) {
                FamilyNote(
                    stringResource(
                        if (link.state.isLive) R.string.parent_not_active_waiting else R.string.parent_not_active_ended,
                        name,
                    ),
                    if (link.state.isLive) PambiIcons.Schedule else PambiIcons.Info,
                    if (link.state.isLive) SimpleTone.Caution else SimpleTone.Neutral,
                )
            } else {
                Digest(state, name)
                Help(state, name, actions)
                Alerts(state.alerts, name)
                Suggestions(state, name, actions)
                Shares(state, name, actions)
            }
            SectionLabel(stringResource(R.string.parent_settings_header))
            FamilyGroup {
                PambiActionRow(PambiIcons.Edit, stringResource(R.string.parent_label_row, name), actions.onEditLabel)
                if (link.state.isLive) {
                    val time = link.digestTime
                    FamilyDivider(start = 50.dp)
                    PambiActionRow(
                        PambiIcons.Schedule,
                        if (time != null) {
                            stringResource(R.string.parent_digest_time_row, rememberLocalTime(time))
                        } else {
                            stringResource(R.string.parent_digest_time_row_default)
                        },
                        actions.onPickTime,
                    )
                }
                FamilyDivider(start = 50.dp)
                PambiActionRow(PambiIcons.Close, stringResource(R.string.parent_leave), actions.onLeave, danger = true)
            }
        }
    }
}

/** Who this is and how the link stands: a big avatar, the name, and "Active · linked 3 days ago". */
@Composable
private fun Header(
    link: FamilyLink,
    name: String,
    now: Instant,
) {
    val chip = linkChip(link, name, now).asString()
    val accepted = link.acceptedAt
    val status =
        if (link.state == LinkState.Active && accepted != null) {
            val days =
                Duration
                    .between(accepted, now)
                    .toDays()
                    .toInt()
                    .coerceAtLeast(0)
            if (days == 0) {
                stringResource(R.string.parent_header_linked_today, chip)
            } else {
                pluralStringResource(R.plurals.parent_header_linked_days, days, chip, days)
            }
        } else {
            chip
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).semantics(mergeDescendants = true) {},
    ) {
        PambiBrandAvatar(name, 64.dp, faded = !link.state.isLive)
        Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
            Text(name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Row(verticalAlignment = Alignment.CenterVertically) {
                PambiStatusDot(
                    when {
                        link.state == LinkState.Active -> PambiStatusColors.Ok
                        link.state.isLive -> simpleToneColor(SimpleTone.Caution)
                        else -> MaterialTheme.colorScheme.outline
                    },
                )
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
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

private fun LineTone.simpleTone(): SimpleTone =
    when (this) {
        LineTone.Good -> SimpleTone.Safe
        LineTone.Attention -> SimpleTone.Caution
        LineTone.Warning -> SimpleTone.Danger
        LineTone.Calm -> SimpleTone.Neutral
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Digest(
    state: ParentDetailUiState,
    name: String,
) {
    if (!state.has(FamilyScopes.DIGEST)) {
        SectionLabel(stringResource(R.string.parent_today_header))
        FamilyNote(stringResource(R.string.parent_digest_not_shared, name), PambiIcons.Lock, SimpleTone.Neutral)
        return
    }
    val clock = rememberClockFormat()
    val items = state.digest?.items.orEmpty()
    val lines = items.map { digestLine(it, name, clock) }
    val summary = digestSummary(items)
    FamilyGroup(modifier = Modifier.animateContentSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        ) {
            Text(
                stringResource(R.string.parent_today_header),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (lines.isEmpty()) {
                Text(
                    if (state.digest == null) {
                        stringResource(R.string.family_loading)
                    } else {
                        stringResource(R.string.parent_digest_empty, name)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (summary.done > 0) {
                        StatusChip(
                            pluralStringResource(R.plurals.parent_today_done, summary.done, summary.done),
                            SimpleTone.Safe,
                            icon = PambiIcons.Check,
                        )
                    }
                    if (summary.waiting > 0) {
                        StatusChip(
                            pluralStringResource(R.plurals.parent_today_waiting, summary.waiting, summary.waiting),
                            SimpleTone.Caution,
                            icon = PambiIcons.Schedule,
                        )
                    }
                    if (summary.failed > 0) {
                        StatusChip(
                            pluralStringResource(R.plurals.parent_today_failed, summary.failed, summary.failed),
                            SimpleTone.Danger,
                            icon = PambiIcons.Close,
                        )
                    }
                    if (summary.scams > 0) {
                        StatusChip(
                            pluralStringResource(R.plurals.parent_today_scams, summary.scams, summary.scams),
                            SimpleTone.Danger,
                            icon = PambiIcons.Shield,
                        )
                    }
                    if (summary.helpOpen > 0) {
                        StatusChip(
                            pluralStringResource(R.plurals.parent_today_help, summary.helpOpen, summary.helpOpen),
                            SimpleTone.Accent,
                            icon = PambiIcons.Help,
                        )
                    }
                }
            }
        }
        lines.forEachIndexed { i, line ->
            if (i > 0) FamilyDivider(start = 40.dp)
            DigestRow(line)
        }
        if (lines.isNotEmpty()) Spacer(Modifier.height(4.dp))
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
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        PambiStatusDot(
            if (line.tone ==
                LineTone.Calm
            ) {
                MaterialTheme.colorScheme.outline
            } else {
                simpleToneColor(line.tone.simpleTone())
            },
            Modifier.padding(top = 9.dp),
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = 17.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(line.title.asString(), style = MaterialTheme.typography.bodyLarge)
            line.detail?.let {
                Text(
                    it.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    line.tags.forEach { Tag(it.asString()) }
                }
            }
        }
    }
}

/** A tiny sentence-case tag on a neutral tint ("Routine", "You suggested"). */
@Composable
private fun Tag(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(simpleToneContainer(SimpleTone.Neutral))
                .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private fun alertIcon(kind: AlertKind): ImageVector =
    when (kind) {
        AlertKind.Scam -> PambiIcons.Shield
        AlertKind.Help -> PambiIcons.Help
        AlertKind.Sos -> PambiIcons.Call
        AlertKind.TaskFailed -> PambiIcons.Warning
        AlertKind.StuckApproval -> PambiIcons.Schedule
        AlertKind.NewHelperPending -> PambiIcons.Family
        AlertKind.Unknown -> PambiIcons.Info
    }

@Composable
private fun Alerts(
    alerts: List<FamilyAlert>,
    name: String,
) {
    if (alerts.isEmpty()) return
    val format = rememberDateTimeFormat()
    val unseen = alerts.count { !it.seen }
    SectionLabel(
        stringResource(R.string.parent_alerts_header),
        trailing = unseen.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.family_new_alerts, it, it) },
    )
    FamilyGroup {
        alerts.forEachIndexed { i, alert ->
            if (i > 0) FamilyDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SimpleIconCircle(alertIcon(alert.kind), tone = alertTone(alert.kind).simpleTone(), size = 40.dp)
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
                    StatusChip(
                        stringResource(R.string.parent_alert_new),
                        SimpleTone.Accent,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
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
    val open = state.help.count { it.state == HelpState.Open }
    SectionLabel(
        stringResource(R.string.parent_help_header_named, name),
        trailing = open.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.parent_today_help, it, it) },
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
    val draft = state.replyDrafts[help.id].orEmpty()
    FamilyGroup(modifier = Modifier.animateContentSize()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                SimpleIconCircle(PambiIcons.Help, tone = SimpleTone.Accent, size = 40.dp)
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        if (help.text.isBlank()) {
                            stringResource(R.string.parent_help_asked, name)
                        } else {
                            stringResource(R.string.parent_help_asked_words, name, help.text)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    help.createdAt?.let {
                        Text(
                            format(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            help.taskId?.let { taskId ->
                Surface(
                    onClick = { actions.onOpenTask(taskId) },
                    shape = RoundedCornerShape(16.dp),
                    color = simpleToneContainer(SimpleTone.Neutral),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Icon(PambiIcons.Eye, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(R.string.parent_help_see_task, name),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Icon(
                            PambiIcons.Chevron,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp).mirrorInRtl(),
                        )
                    }
                }
            }
            help.replies.forEach { reply ->
                ReplyBubble(
                    if (reply.mine) {
                        stringResource(R.string.parent_help_you_said, reply.text)
                    } else {
                        val who = reply.from.orEmpty().ifBlank { name }
                        stringResource(R.string.parent_help_other_said, who, reply.text)
                    },
                    mine = reply.mine,
                )
            }
            if (open) {
                Composer(
                    help = help,
                    draft = draft,
                    name = name,
                    recording = recording,
                    sending = sending,
                    state = state,
                    actions = actions,
                )
            }
        }
    }
}

/** A sent reply, as a soft chat bubble: the helper's own on the end side, others on the start side. */
@Composable
private fun ReplyBubble(
    text: String,
    mine: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            modifier =
                Modifier
                    .padding(start = if (mine) 40.dp else 0.dp, end = if (mine) 0.dp else 40.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (mine) simpleToneContainer(SimpleTone.Accent) else simpleToneContainer(SimpleTone.Neutral),
                    ).padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

/** Type or record a reply: one pill field with the mic inside it, and a round send button. */
@Composable
private fun Composer(
    help: HelpRequest,
    draft: String,
    name: String,
    recording: Boolean,
    sending: Boolean,
    state: ParentDetailUiState,
    actions: ParentDetailActions,
) {
    val micLabel =
        if (recording) {
            stringResource(R.string.parent_reply_stop_recording)
        } else {
            stringResource(R.string.parent_reply_record)
        }
    val sendLabel = stringResource(if (sending) R.string.parent_reply_sending else R.string.parent_reply_send)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = draft,
            onValueChange = { actions.onReplyChanged(help.id, it) },
            enabled = !sending && !recording,
            placeholder = { Text(stringResource(R.string.parent_reply_hint, name)) },
            shape = RoundedCornerShape(28.dp),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = simpleToneContainer(SimpleTone.Neutral),
                    unfocusedContainerColor = simpleToneContainer(SimpleTone.Neutral),
                    disabledContainerColor = simpleToneContainer(SimpleTone.Neutral),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            trailingIcon = {
                IconButton(
                    onClick = { actions.onRecord(help.id) },
                    enabled = !sending,
                    colors =
                        if (recording) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            )
                        } else {
                            IconButtonDefaults.iconButtonColors()
                        },
                    modifier = Modifier.size(48.dp).semantics { stateDescription = micLabel },
                ) {
                    Icon(if (recording) PambiIcons.Stop else PambiIcons.Mic, contentDescription = micLabel)
                }
            },
            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
        )
        FilledIconButton(
            onClick = { actions.onSendReply(help.id) },
            enabled = !sending && !recording && draft.isNotBlank(),
            modifier = Modifier.padding(start = 8.dp).size(56.dp),
        ) {
            Icon(PambiIcons.Send, contentDescription = sendLabel, modifier = Modifier.size(22.dp).mirrorInRtl())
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
    if (sending) {
        Text(
            sendLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Text(
        stringResource(R.string.parent_reply_note, name),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Suggestions(
    state: ParentDetailUiState,
    name: String,
    actions: ParentDetailActions,
) {
    if (!state.has(FamilyScopes.SUGGEST)) return
    SectionLabel(stringResource(R.string.parent_suggest_header))
    FamilyGroup {
        Surface(
            onClick = actions.onSuggest,
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SimpleIconCircle(PambiIcons.Idea, tone = SimpleTone.Accent, size = 40.dp)
                Text(
                    stringResource(R.string.parent_suggest_button),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Icon(
                    PambiIcons.Chevron,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).mirrorInRtl(),
                )
            }
        }
        state.proposals.forEach { p ->
            FamilyDivider()
            ProposalRow(p, actions)
        }
    }
    if (state.routines.isNotEmpty()) {
        SectionLabel(stringResource(R.string.parent_routines_header))
        FamilyGroup {
            state.routines.forEachIndexed { i, routine ->
                if (i > 0) FamilyDivider()
                RoutineRow(routine, actions)
            }
        }
    }
}

private fun proposalTone(state: ProposalState): SimpleTone =
    when (state) {
        ProposalState.Pending -> SimpleTone.Caution
        ProposalState.Accepted -> SimpleTone.Safe
        else -> SimpleTone.Neutral
    }

@Composable
private fun ProposalRow(
    p: FamilyProposal,
    actions: ParentDetailActions,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(
                    min = 64.dp,
                ).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
    ) {
        SimpleIconCircle(PambiIcons.Send, size = 40.dp)
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(p.title, style = MaterialTheme.typography.bodyLarge)
            StatusChip(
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
                proposalTone(p.state),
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
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(
                    value = routine.enabled,
                    role = Role.Switch,
                    onValueChange = { actions.onRoutineEnabled(routine.id, it) },
                ).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        SimpleIconCircle(
            PambiIcons.Repeat,
            tone = if (routine.enabled) SimpleTone.Accent else SimpleTone.Neutral,
            size = 40.dp,
        )
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(routine.title.ifBlank { routine.prompt }, style = MaterialTheme.typography.bodyLarge)
            Text(
                scheduleText(routine.schedule).asString() + " · " + label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = routine.enabled,
            onCheckedChange = null,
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
    SectionLabel(stringResource(R.string.parent_shares_header, name))
    FamilyGroup {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val shared = (FamilyScopes.ORDER + FamilyScopes.SOS).filter { it in link.scopes || it == FamilyScopes.SOS }
            shared.forEach { scope ->
                scopeLineForHelper(scope, name)?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            scopeIcon(scope),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            it.asString(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(start = 14.dp),
                        )
                        Icon(
                            PambiIcons.Check,
                            contentDescription = null,
                            tint = simpleToneColor(SimpleTone.Safe),
                            modifier = Modifier.size(18.dp),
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
            FamilyDivider(start = 16.dp)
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
