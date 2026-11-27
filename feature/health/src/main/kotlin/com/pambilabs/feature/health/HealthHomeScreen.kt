package com.pambilabs.feature.health

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.PrescriptionSummary
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.core.designsystem.mirrorInRtl
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The health home: consent on first use, then prescriptions, reminders, emergency and the off switch. */
@Composable
fun HealthHomeRoute(
    onBack: () -> Unit,
    onOpenPrescription: (id: String) -> Unit,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HealthHomeViewModel = hiltViewModel(),
    photos: PhotoSource = rememberPhotoSource(viewModel::onPicked),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // A prescription read while the user was away shows its new status on return.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (state.phase == HomePhase.Ready) viewModel.refresh() }
    LaunchedEffect(state.effect) {
        when (val effect = state.effect) {
            is HomeEffect.OpenPrescription -> onOpenPrescription(effect.id)
            HomeEffect.OpenSchedule -> onOpenSchedule()
            HomeEffect.OpenCamera -> photos.takePhoto()
            null -> return@LaunchedEffect
        }
        viewModel.onEffectHandled()
    }
    HealthHomeScreen(
        state = state,
        actions =
            HomeActions(
                onBack = onBack,
                onRetry = viewModel::refresh,
                onAgree = viewModel::onAgree,
                onEmergency = viewModel::onEmergency,
                onAdd = viewModel::onAddClicked,
                onAddDismissed = viewModel::onAddDismissed,
                onCamera = {
                    viewModel.onAddDismissed()
                    photos.takePhoto()
                },
                onGallery = {
                    viewModel.onAddDismissed()
                    photos.choosePhoto()
                },
                onPdf = {
                    viewModel.onAddDismissed()
                    photos.choosePdf()
                },
                onOpenPrescription = onOpenPrescription,
                onOpenSchedule = onOpenSchedule,
                onShowNames = viewModel::onShowNames,
                onWithdraw = viewModel::onWithdrawClicked,
                onWithdrawConfirmed = viewModel::onWithdrawConfirmed,
                onWithdrawDismissed = viewModel::onWithdrawDismissed,
                onMessageShown = viewModel::onMessageShown,
            ),
        modifier = modifier,
    )
    photos.dialogs()
}

internal data class HomeActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onAgree: () -> Unit = {},
    val onEmergency: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onAddDismissed: () -> Unit = {},
    val onCamera: () -> Unit = {},
    val onGallery: () -> Unit = {},
    val onPdf: () -> Unit = {},
    val onOpenPrescription: (String) -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onShowNames: (Boolean) -> Unit = {},
    val onWithdraw: () -> Unit = {},
    val onWithdrawConfirmed: () -> Unit = {},
    val onWithdrawDismissed: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

@Composable
internal fun HealthHomeScreen(
    state: HealthHomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val message =
        when {
            state.message != null -> stringResource(state.message.messageRes())
            state.withdrawn -> stringResource(R.string.health_withdrawn)
            else -> null
        }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onMessageShown()
        }
    }
    val barHeight = rememberPinnedHeight()
    val density = LocalDensity.current
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomRoom(barHeight.value)),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") {
                HealthTopBar(stringResource(R.string.health_title), actions.onBack) {
                    // Always one tap away, on every state of the page, and it needs no network.
                    if (state.phase != HomePhase.Loading) EmergencyPill(actions.onEmergency)
                }
            }
            when (state.phase) {
                HomePhase.Loading -> {
                    item(key = "loading") { WorkingState(stringResource(R.string.health_loading), skeleton = true) }
                }

                HomePhase.Error -> {
                    item(key = "error") {
                        ErrorState(
                            state.loadError ?: com.pambilabs.core.data.health.HealthError.Unknown,
                            actions.onRetry,
                        )
                    }
                }

                HomePhase.Consent -> {
                    item(key = "consent") { Consent() }
                }

                HomePhase.Ready -> {
                    ready(state, actions)
                }
            }
        }
        Column(modifier = Modifier.align(Alignment.BottomCenter).reportHeight(density, barHeight)) {
            SnackbarHost(snackbar)
            when (state.phase) {
                HomePhase.Consent -> {
                    BottomActions {
                        Button(
                            onClick = actions.onAgree,
                            enabled = !state.savingConsent,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            Text(stringResource(consentLabel(state.savingConsent)))
                        }
                    }
                }

                HomePhase.Ready -> {
                    BottomActions { AddButton(state.uploading, actions.onAdd) }
                }

                else -> {
                    Unit
                }
            }
        }
    }
    if (state.askingAdd) AddSheet(actions)
    if (state.confirmingWithdraw) {
        AlertDialog(
            onDismissRequest = actions.onWithdrawDismissed,
            title = { Text(stringResource(R.string.health_withdraw_title)) },
            text = { Text(stringResource(R.string.health_withdraw_body)) },
            confirmButton = {
                TextButton(onClick = actions.onWithdrawConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_withdraw_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onWithdrawDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_cancel))
                }
            },
        )
    }
}

private fun consentLabel(saving: Boolean): Int =
    if (saving) R.string.health_consent_saving else R.string.health_consent_agree

/** The one filled action on the home. While a photo is sent, it turns into progress in words. */
@Composable
private fun AddButton(
    uploading: Boolean,
    onAdd: () -> Unit,
) {
    Crossfade(uploading, animationSpec = tween(MOTION_MS), label = "add") { busy ->
        if (busy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(CircleShape)
                        .background(toneColors(Tone.Accent).container)
                        .padding(horizontal = 20.dp)
                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(
                    HealthIcons.Document,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp).alpha(pulseAlpha()),
                )
                Text(
                    stringResource(R.string.health_uploading),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        } else {
            Button(onClick = onAdd, shape = CircleShape, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(HealthIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.health_add_prescription), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

private const val MOTION_MS = 250

private fun LazyListScope.ready(
    state: HealthHomeUiState,
    actions: HomeActions,
) {
    item(key = "hero") {
        Box(Modifier.padding(top = 8.dp)) {
            when {
                state.nextDose != null -> NextDoseCard(state.nextDose, actions.onOpenSchedule)
                state.prescriptions.isEmpty() -> EmptyPrescriptions()
                else -> NoReminders(actions.onOpenSchedule)
            }
        }
    }
    if (!state.readerOn) {
        item(key = "reader-off") {
            QuietNote(
                stringResource(R.string.health_reader_off),
                icon = HealthIcons.Warning,
                tone = Tone.Check,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
    if (state.prescriptions.isNotEmpty()) {
        item(key = "rx-header") {
            SectionLabel(stringResource(R.string.health_section_prescriptions), Modifier.padding(top = 16.dp))
        }
        item(key = "rx-list") {
            RowGroup(Modifier.padding(top = 4.dp)) {
                state.prescriptions.forEachIndexed { index, rx ->
                    PrescriptionRow(rx) { actions.onOpenPrescription(rx.id) }
                    if (index != state.prescriptions.lastIndex) RowDivider()
                }
            }
        }
    }
    item(key = "rem-header") {
        SectionLabel(stringResource(R.string.health_section_reminders), Modifier.padding(top = 16.dp))
    }
    item(key = "reminders") {
        RowGroup(Modifier.padding(top = 4.dp)) {
            NavRow(
                icon = HealthIcons.Alarm,
                title = stringResource(R.string.health_schedule),
                subtitle =
                    if (state.courseCount == 0) {
                        stringResource(R.string.health_schedule_none)
                    } else {
                        pluralStringResource(R.plurals.health_schedule_count, state.courseCount, state.courseCount)
                    },
                onClick = actions.onOpenSchedule,
            )
            RowDivider(startIndent = 16.dp)
            SwitchRow(
                title = stringResource(R.string.health_show_names),
                subtitle = stringResource(R.string.health_show_names_sub),
                checked = state.showNames,
                onChange = actions.onShowNames,
            )
        }
    }
    item(key = "not-doctor") {
        QuietNote(stringResource(R.string.health_not_doctor), modifier = Modifier.padding(top = 24.dp))
    }
    item(key = "withdraw") {
        TextButton(
            onClick = actions.onWithdraw,
            colors = ButtonDefaults.textButtonColors(contentColor = toneColors(Tone.Danger).content),
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
        ) {
            Icon(HealthIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.health_withdraw), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * Emergency help as a compact red pill in the header: always there, always one tap, never a big block. The card
 * itself shows at once, with no network.
 */
@Composable
internal fun EmergencyPill(onClick: () -> Unit) {
    val red = toneColors(Tone.Danger)
    val description =
        stringResource(R.string.health_emergency) + ". " + stringResource(R.string.health_emergency_sub)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = red.container,
        contentColor = red.content,
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 40.dp).padding(start = 12.dp, end = 14.dp),
        ) {
            Icon(HealthIcons.Emergency, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.health_emergency_short),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 6.dp).clearAndSetSemantics {},
            )
        }
    }
}

/** The next medicine: the hero of the home. Tapping it opens the schedule. */
@Composable
private fun NextDoseCard(
    next: NextDose,
    onClick: () -> Unit,
) {
    val clock = rememberClockFormatter()
    val today = LocalDate.now(next.at.zone)
    val day =
        when (next.at.toLocalDate()) {
            today -> stringResource(R.string.health_next_today)
            today.plusDays(1) -> stringResource(R.string.health_next_tomorrow)
            else -> next.at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        }
    val what = listOfNotNull(next.medicine, next.strength).joinToString(" ")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftIcon(HealthIcons.Alarm, tone = Tone.Accent, size = 32.dp)
                Text(
                    stringResource(R.string.health_next_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                Icon(
                    HealthIcons.Chevron,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).mirrorInRtl(),
                )
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 14.dp)) {
                Text(
                    clock.format(next.at),
                    // A clock time reads the same way in every layout direction.
                    style = MaterialTheme.typography.displaySmall.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    day,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline().padding(start = 10.dp),
                )
            }
            Text(
                listOfNotNull(what, next.dose).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (next.alsoDue > 0) {
                Text(
                    pluralStringResource(R.plurals.health_next_more, next.alsoDue, next.alsoDue),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Prescriptions exist but nothing is set to ring: the hero says so and leads to the schedule. */
@Composable
private fun NoReminders(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(20.dp)) {
            SoftIcon(HealthIcons.Alarm, size = 48.dp)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(stringResource(R.string.health_schedule_none), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.health_next_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                HealthIcons.Chevron,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).mirrorInRtl(),
            )
        }
    }
}

/** The fixed consent text and an explicit "I agree" (pinned below). Nothing is ticked for the user. */
@Composable
internal fun Consent() {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 16.dp),
    ) {
        SoftIcon(HealthIcons.Pill, tone = Tone.Accent, size = 56.dp)
        Text(
            stringResource(R.string.health_consent_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.health_consent_text), style = MaterialTheme.typography.bodyLarge)
        QuietNote(
            stringResource(R.string.health_consent_data),
            icon = HealthIcons.Lock,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun EmptyPrescriptions() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 32.dp),
    ) {
        SoftIcon(HealthIcons.Document, tone = Tone.Accent, size = 56.dp)
        Text(
            stringResource(R.string.health_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            stringResource(R.string.health_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A row in a group that opens something: a soft icon, a title, one muted line with a [badge], and a chevron. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NavRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    badge: @Composable () -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        SoftIcon(icon)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            // The status sits under the title, so the title keeps the full width at large font sizes.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                badge()
            }
        }
        Icon(
            HealthIcons.Chevron,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).size(20.dp).mirrorInRtl(),
        )
    }
}

@Composable
private fun PrescriptionRow(
    rx: PrescriptionSummary,
    onClick: () -> Unit,
) {
    val date = rx.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val (status, tone) =
        when {
            rx.status == ReadStatus.Failed -> stringResource(R.string.health_chip_failed) to Tone.Danger
            rx.status == ReadStatus.Ready && rx.confirmed -> stringResource(R.string.health_chip_checked) to Tone.Done
            rx.status == ReadStatus.Ready -> stringResource(R.string.health_chip_check) to Tone.Check
            else -> stringResource(R.string.health_chip_reading) to Tone.Accent
        }
    val reading = rx.status != ReadStatus.Failed && rx.status != ReadStatus.Ready
    NavRow(
        icon = HealthIcons.Document,
        // The section is already called Prescriptions, so the row leads with the date.
        title = date ?: stringResource(R.string.health_rx_title_undated),
        subtitle =
            if (rx.lineCount >
                0
            ) {
                pluralStringResource(R.plurals.health_medicines, rx.lineCount, rx.lineCount)
            } else {
                null
            },
        onClick = onClick,
    ) {
        StatusChip(
            status,
            tone,
            icon = if (tone == Tone.Done) HealthIcons.Check else null,
            modifier = if (reading) Modifier.alpha(pulseAlpha()) else Modifier,
        )
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // The whole row toggles; the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(actions: HomeActions) {
    ModalBottomSheet(
        onDismissRequest = actions.onAddDismissed,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.health_add_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 8.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.health_add_sheet_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Column(modifier = Modifier.padding(top = 8.dp)) {
                SheetAction(
                    HealthIcons.Camera,
                    stringResource(R.string.health_add_camera),
                    actions.onCamera,
                    Tone.Accent,
                )
                SheetAction(HealthIcons.Image, stringResource(R.string.health_add_gallery), actions.onGallery)
                SheetAction(HealthIcons.Document, stringResource(R.string.health_add_pdf), actions.onPdf)
            }
        }
    }
}

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tone: Tone = Tone.Neutral,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp),
    ) {
        SoftIcon(icon, tone = tone)
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 14.dp))
    }
}

/** Where a prescription photo comes from: the camera (asked for just in time, with the reason) or a picker. */
class PhotoSource internal constructor(
    val takePhoto: () -> Unit,
    val choosePhoto: () -> Unit,
    val choosePdf: () -> Unit,
    val dialogs: @Composable () -> Unit,
)

@Composable
fun rememberPhotoSource(onPicked: (String?) -> Unit): PhotoSource {
    val context = LocalContext.current
    val viewModelPhotos = remember { AndroidPrescriptionPhotos(context.applicationContext) }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var explainCamera by remember { mutableStateOf(false) }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            onPicked(if (saved) pendingCamera else null)
            pendingCamera = null
        }

    fun launchCamera() {
        val uri = viewModelPhotos.newCameraUri()
        pendingCamera = uri
        camera.launch(uri.toUri())
    }
    val askCamera =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchCamera()
        }
    val gallery =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia(),
        ) { uri -> onPicked(uri?.toString()) }
    val document =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> onPicked(uri?.toString()) }
    return remember {
        PhotoSource(
            takePhoto = {
                // The app holds the camera permission (for video KYC pages), so Android requires it for the camera app too.
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    launchCamera()
                } else {
                    explainCamera = true
                }
            },
            choosePhoto = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            choosePdf = { document.launch(arrayOf("application/pdf")) },
            dialogs = {
                if (explainCamera) {
                    AlertDialog(
                        onDismissRequest = { explainCamera = false },
                        title = { Text(stringResource(R.string.health_camera_title)) },
                        text = { Text(stringResource(R.string.health_camera_body)) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    explainCamera = false
                                    askCamera.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text(stringResource(R.string.health_notif_allow)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { explainCamera = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.health_not_now))
                            }
                        },
                    )
                }
            },
        )
    }
}
