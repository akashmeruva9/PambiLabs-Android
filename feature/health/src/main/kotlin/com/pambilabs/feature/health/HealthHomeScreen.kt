package com.pambilabs.feature.health

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.PrescriptionSummary
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiStatusColors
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
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") { HealthTopBar(stringResource(R.string.health_title), actions.onBack) }
            when (state.phase) {
                HomePhase.Loading -> {
                    item(key = "loading") { WorkingState(stringResource(R.string.health_loading)) }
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
                    item(key = "emergency") { EmergencyRow(actions.onEmergency) }
                    item(key = "consent") { ConsentCard(state.savingConsent, actions.onAgree) }
                }

                HomePhase.Ready -> {
                    ready(state, actions)
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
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

private fun LazyListScope.ready(
    state: HealthHomeUiState,
    actions: HomeActions,
) {
    item(key = "emergency") { EmergencyRow(actions.onEmergency) }
    if (!state.readerOn) {
        item(key = "reader-off") {
            PambiInfoNote(stringResource(R.string.health_reader_off), accent = true)
        }
    }
    item(key = "rx-header") { PambiSectionHeader(stringResource(R.string.health_section_prescriptions)) }
    item(key = "add") {
        if (state.uploading) {
            WorkingState(stringResource(R.string.health_uploading))
        } else {
            Button(
                onClick = actions.onAdd,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(HealthIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.health_add_prescription), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    if (state.prescriptions.isEmpty()) {
        item(key = "empty") { EmptyPrescriptions() }
    } else {
        item(key = "rx-list") {
            PambiGroupedCard {
                state.prescriptions.forEachIndexed { index, rx ->
                    PrescriptionRow(
                        rx,
                        last = index == state.prescriptions.lastIndex,
                    ) { actions.onOpenPrescription(rx.id) }
                }
            }
        }
    }
    item(key = "rem-header") { PambiSectionHeader(stringResource(R.string.health_section_reminders)) }
    item(key = "reminders") {
        PambiGroupedCard {
            PambiListRow(
                title = stringResource(R.string.health_schedule),
                subtitle =
                    if (state.courseCount == 0) {
                        stringResource(R.string.health_schedule_none)
                    } else {
                        pluralStringResource(R.plurals.health_schedule_count, state.courseCount, state.courseCount)
                    },
                onClick = actions.onOpenSchedule,
                leading = { PambiIconAvatar(HealthIcons.Alarm, size = 40.dp, accent = true) },
            )
            SwitchRow(
                title = stringResource(R.string.health_show_names),
                subtitle = stringResource(R.string.health_show_names_sub),
                checked = state.showNames,
                onChange = actions.onShowNames,
            )
        }
    }
    item(key = "not-doctor") { PambiInfoNote(stringResource(R.string.health_not_doctor)) }
    item(key = "data-header") { PambiSectionHeader(stringResource(R.string.health_section_data)) }
    item(key = "withdraw") {
        PambiGroupedCard {
            PambiActionRow(
                icon = HealthIcons.Delete,
                label = stringResource(R.string.health_withdraw),
                onClick = actions.onWithdraw,
                danger = true,
            )
        }
    }
}

/** Always first, always one tap: the card shows at once, with no network. */
@Composable
internal fun EmergencyRow(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(HealthIcons.Emergency, contentDescription = null, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(R.string.health_emergency), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.health_emergency_sub), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** The fixed consent text and an explicit "I agree". There is no box to tick, and nothing is ticked for the user. */
@Composable
internal fun ConsentCard(
    saving: Boolean,
    onAgree: () -> Unit,
) {
    PambiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(20.dp)) {
            PambiIconAvatar(HealthIcons.Pill, size = 52.dp, accent = true)
            Text(
                stringResource(R.string.health_consent_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.health_consent_text), style = MaterialTheme.typography.bodyLarge)
            PambiInfoNote(stringResource(R.string.health_consent_data), icon = HealthIcons.Lock)
            Button(
                onClick = onAgree,
                enabled = !saving,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(if (saving) R.string.health_consent_saving else R.string.health_consent_agree))
            }
        }
    }
}

@Composable
private fun EmptyPrescriptions() {
    PambiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(20.dp)) {
            Text(stringResource(R.string.health_empty_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.health_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrescriptionRow(
    rx: PrescriptionSummary,
    last: Boolean,
    onClick: () -> Unit,
) {
    val date = rx.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val (status, dot) =
        when {
            rx.status == ReadStatus.Failed -> {
                stringResource(R.string.health_rx_failed) to
                    MaterialTheme.colorScheme.error
            }

            rx.status == ReadStatus.Ready && rx.confirmed -> {
                stringResource(R.string.health_rx_confirmed) to
                    PambiStatusColors.Ok
            }

            rx.status == ReadStatus.Ready -> {
                stringResource(R.string.health_rx_check) to
                    MaterialTheme.colorScheme.primary
            }

            else -> {
                stringResource(R.string.health_rx_reading) to PambiStatusColors.Active
            }
        }
    val subtitle =
        if (rx.lineCount > 0) {
            stringResource(
                R.string.health_rx_subtitle,
                status,
                pluralStringResource(R.plurals.health_medicines, rx.lineCount, rx.lineCount),
            )
        } else {
            status
        }
    PambiListRow(
        title =
            date?.let { stringResource(R.string.health_rx_title, it) }
                ?: stringResource(R.string.health_rx_title_undated),
        subtitle = subtitle,
        dot = dot,
        onClick = onClick,
        last = last,
        leading = { PambiIconAvatar(HealthIcons.Document, size = 40.dp) },
    )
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.health_add_sheet_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            PambiInfoNote(stringResource(R.string.health_add_sheet_note))
            PambiGroupedCard {
                PambiActionRow(
                    HealthIcons.Camera,
                    stringResource(R.string.health_add_camera),
                    actions.onCamera,
                    accent = true,
                )
                PambiActionRow(HealthIcons.Image, stringResource(R.string.health_add_gallery), actions.onGallery)
                PambiActionRow(HealthIcons.Document, stringResource(R.string.health_add_pdf), actions.onPdf)
            }
        }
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
