package com.pambilabs.feature.family.simple

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.CallContact
import com.pambilabs.core.data.family.WaitingTask
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleTile
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.message
import com.pambilabs.feature.family.seesSummary

/** What the simple home can open. */
class SimpleHomeActions(
    val onOpenApproval: (taskId: String) -> Unit,
    val onOpenChat: (chatId: String) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenWhoHelpsMe: () -> Unit,
    val onAddHelper: () -> Unit,
    val onOpenSuggestions: () -> Unit,
)

@Composable
fun SimpleHomeRoute(
    actions: SimpleHomeActions,
    modifier: Modifier = Modifier,
    viewModel: SimpleHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val askMic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.onMicTap() else viewModel.onPermissionDenied()
        }
    // The owner picks the person on their own phone; the app reads only that one number (no contacts permission).
    val pickContact =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                viewModel.onContactPicked { readPickedContact(context, uri) }
            }
        }
    val openPicker = {
        try {
            pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        } catch (_: ActivityNotFoundException) {
            // No contacts app: nothing to pick from.
        }
    }

    LaunchedEffect(state.dial) {
        state.dial?.let { number ->
            try {
                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
            } catch (_: ActivityNotFoundException) {
                // A phone with no dialler (a tablet): the number is on screen to call another way.
            }
            viewModel.onDialHandled()
        }
    }
    val spokenNotice = state.notice?.let { noticeText(it, state) }
    LaunchedEffect(state.notice) { spokenNotice?.let { viewModel.speak(it, locale) } }

    PambiSimpleTheme {
        SimpleHomeScreen(
            state = state,
            onMic = {
                val granted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.onMicTap() else askMic.launch(Manifest.permission.RECORD_AUDIO)
            },
            onRepeat = { viewModel.onRepeat(locale) },
            onNeedsYou = {
                state.waiting.firstOrNull()?.let { task ->
                    if (task.isApproval) actions.onOpenApproval(task.taskId) else actions.onOpenChat(task.chatId)
                }
            },
            onCall = { if (state.contact != null) viewModel.onCall() else openPicker() },
            onAskFamily = viewModel::onAskFamily,
            onHelp = viewModel::onHelpTapped,
            onNoticeDismissed = viewModel::onNoticeDismissed,
            onKeep = viewModel::onKeep,
            onRemove = viewModel::onRemove,
            actions = actions,
            modifier = modifier,
        )
        if (state.sosOpen) {
            SosDialog(
                helper = state.contact?.name ?: state.firstHelper?.displayName(""),
                hasContact = state.contact != null,
                onConfirm = viewModel::onSosConfirmed,
                onPickContact = {
                    viewModel.onSosDismissed()
                    openPicker()
                },
                onDial = viewModel::onDialNumber,
                onDismiss = viewModel::onSosDismissed,
            )
        }
    }
}

/** Reads the picked phone entry (a one-time grant to that one row only). Called off the main thread. */
internal fun readPickedContact(
    context: Context,
    uri: Uri,
): CallContact? =
    runCatching {
        context.applicationContext.contentResolver
            .query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) CallContact(c.getString(1).orEmpty(), c.getString(0).orEmpty()) else null
            }
    }.getOrNull()

@Composable
private fun noticeText(
    notice: SimpleNotice,
    state: SimpleHomeUiState,
): String =
    when (notice) {
        is SimpleNotice.AskedFamily -> {
            val helper = state.firstHelper?.displayName("")
            if (notice.reached == 1 && !helper.isNullOrBlank()) {
                stringResource(R.string.simple_asked_one, helper)
            } else {
                pluralStringResource(R.plurals.simple_asked_many, notice.reached, notice.reached)
            }
        }

        is SimpleNotice.SosSent -> {
            pluralStringResource(R.plurals.simple_sos_sent, notice.reached, notice.reached)
        }

        SimpleNotice.TooShort -> {
            stringResource(R.string.simple_too_short)
        }

        SimpleNotice.MicUnavailable -> {
            stringResource(R.string.simple_mic_unavailable)
        }

        SimpleNotice.PermissionDenied -> {
            stringResource(R.string.simple_mic_denied)
        }

        SimpleNotice.NoConnection -> {
            stringResource(R.string.simple_no_connection)
        }

        SimpleNotice.VoiceFailed -> {
            stringResource(R.string.simple_voice_failed)
        }

        is SimpleNotice.Failed -> {
            notice.error.message().asString()
        }
    }

@Composable
internal fun SimpleHomeScreen(
    state: SimpleHomeUiState,
    onMic: () -> Unit,
    onRepeat: () -> Unit,
    onNeedsYou: () -> Unit,
    onCall: () -> Unit,
    onAskFamily: () -> Unit,
    onHelp: () -> Unit,
    onNoticeDismissed: () -> Unit,
    onKeep: (String) -> Unit,
    onRemove: (String) -> Unit,
    actions: SimpleHomeActions,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        if (state.name.isBlank()) {
                            stringResource(R.string.simple_greeting)
                        } else {
                            stringResource(R.string.simple_greeting_name, state.name)
                        },
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(R.string.simple_greeting_ask), style = MaterialTheme.typography.bodyLarge)
            }
            Surface(
                onClick = actions.onOpenSettings,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        PambiIcons.Settings,
                        contentDescription = stringResource(R.string.simple_settings),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }

        state.undo?.let { link ->
            val name = link.displayName(stringResource(R.string.family_someone))
            SimpleCard(accent = true) {
                Text(stringResource(R.string.simple_undo_title, name), style = MaterialTheme.typography.bodyLarge)
                SimpleButton(stringResource(R.string.simple_undo_keep), onClick = { onKeep(link.id) })
                SimpleButton(
                    stringResource(R.string.simple_undo_remove, name),
                    onClick = { onRemove(link.id) },
                    tone = SimpleButtonTone.Neutral,
                )
            }
        }
        state.confirmDue?.let { link ->
            SimpleCard(accent = true) {
                Text(
                    stringResource(
                        R.string.simple_confirm_due,
                        link.displayName(stringResource(R.string.family_someone)),
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                SimpleButton(stringResource(R.string.simple_open_who_helps), onClick = actions.onOpenWhoHelpsMe)
            }
        }
        if (state.suggestions > 0) {
            SimpleCard(accent = true) {
                Text(
                    pluralStringResource(R.plurals.simple_suggestions, state.suggestions, state.suggestions),
                    style = MaterialTheme.typography.bodyLarge,
                )
                SimpleButton(stringResource(R.string.simple_suggestions_open), onClick = actions.onOpenSuggestions)
            }
        }

        MicButton(state, onMic)

        state.notice?.let { notice ->
            SimpleCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(noticeText(notice, state), style = MaterialTheme.typography.bodyLarge)
                SimpleButton(
                    stringResource(R.string.simple_ok),
                    onClick = onNoticeDismissed,
                    tone = SimpleButtonTone.Neutral,
                )
            }
        }

        state.lastReply?.let { reply ->
            SimpleCard {
                Text(
                    text =
                        if (reply.fromHelper != null) {
                            if (reply.fromHelper.isBlank()) {
                                stringResource(R.string.simple_from_family)
                            } else {
                                stringResource(R.string.simple_from_helper, reply.fromHelper)
                            }
                        } else {
                            stringResource(R.string.simple_pambi_said)
                        },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(reply.text, style = MaterialTheme.typography.bodyLarge)
                SimpleButton(
                    stringResource(R.string.simple_repeat),
                    onClick = onRepeat,
                    tone = SimpleButtonTone.Neutral,
                    icon = PambiIcons.Replay,
                )
            }
        }

        Tiles(state, onNeedsYou, onCall, onAskFamily, onHelp)

        FamilyLine(state, actions)
    }
}

@Composable
private fun MicButton(
    state: SimpleHomeUiState,
    onMic: () -> Unit,
) {
    val listening = state.voice is SimpleVoice.Listening
    val label =
        when {
            listening -> stringResource(R.string.simple_mic_listening)
            state.voice == SimpleVoice.Sending -> stringResource(R.string.simple_mic_sending)
            state.speaking -> stringResource(R.string.simple_mic_speaking)
            else -> stringResource(R.string.simple_mic_speak)
        }
    val stateLabel =
        when {
            listening -> stringResource(R.string.simple_mic_state_listening)
            state.voice == SimpleVoice.Sending -> stringResource(R.string.simple_mic_state_sending)
            state.speaking -> stringResource(R.string.simple_mic_state_speaking)
            else -> stringResource(R.string.simple_mic_state_idle)
        }
    val speak = stringResource(R.string.simple_mic_speak)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = onMic,
            enabled = state.voice != SimpleVoice.Sending,
            shape = CircleShape,
            color = if (listening) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            contentColor = if (listening) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onPrimary,
            border = BorderStroke(6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier =
                Modifier
                    .size(168.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = speak
                        stateDescription = stateLabel
                    },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (listening) PambiIcons.Stop else PambiIcons.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .padding(top = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.voice is SimpleVoice.Listening) {
            Text(
                stringResource(R.string.simple_mic_tap_to_stop),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Tiles(
    state: SimpleHomeUiState,
    onNeedsYou: () -> Unit,
    onCall: () -> Unit,
    onAskFamily: () -> Unit,
    onHelp: () -> Unit,
) {
    val count = state.waiting.size
    val callName = state.contact?.name?.ifBlank { null } ?: state.firstHelper?.displayName("")?.ifBlank { null }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SimpleTile(
                label = stringResource(R.string.simple_tile_needs_you),
                icon = PambiIcons.Bell,
                onClick = onNeedsYou,
                badge = count.takeIf { it > 0 }?.toString(),
                description = waitingDescription(count, state.waiting),
                tone = if (count > 0) SimpleButtonTone.Primary else SimpleButtonTone.Neutral,
                modifier = Modifier.weight(1f),
            )
            SimpleTile(
                label =
                    if (callName != null) {
                        stringResource(R.string.simple_tile_call_name, callName)
                    } else {
                        stringResource(R.string.simple_tile_call)
                    },
                icon = PambiIcons.Call,
                onClick = onCall,
                description =
                    if (state.contact == null) {
                        stringResource(R.string.simple_tile_call_pick)
                    } else {
                        stringResource(R.string.simple_tile_call_name, callName.orEmpty())
                    },
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SimpleTile(
                label = stringResource(R.string.simple_tile_ask_family),
                icon = PambiIcons.Family,
                onClick = onAskFamily,
                modifier = Modifier.weight(1f),
            )
            SimpleTile(
                label = stringResource(R.string.simple_tile_help),
                icon = PambiIcons.Warning,
                onClick = onHelp,
                tone = SimpleButtonTone.Urgent,
                description = stringResource(R.string.simple_tile_help_description),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun waitingDescription(
    count: Int,
    waiting: List<WaitingTask>,
): String =
    if (count == 0) {
        stringResource(R.string.simple_needs_you_none)
    } else {
        pluralStringResource(R.plurals.simple_needs_you_count, count, count) +
            waiting
                .firstOrNull()
                ?.title
                ?.let { ". $it" }
                .orEmpty()
    }

/** Always visible: who helps the owner and what they see. There is no hidden helper. */
@Composable
private fun FamilyLine(
    state: SimpleHomeUiState,
    actions: SimpleHomeActions,
) {
    val first = state.firstHelper
    val line =
        if (first == null) {
            stringResource(R.string.simple_family_line_none)
        } else {
            val name = first.displayName(stringResource(R.string.family_someone))
            val sees = seesSummary(first.scopes).asString()
            if (state.helpers.size == 1) {
                stringResource(R.string.simple_family_line_one, name, sees)
            } else {
                pluralStringResource(
                    R.plurals.simple_family_line_more,
                    state.helpers.size - 1,
                    name,
                    state.helpers.size - 1,
                )
            }
        }
    Surface(
        onClick = if (first == null) actions.onAddHelper else actions.onOpenWhoHelpsMe,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Icon(PambiIcons.Family, contentDescription = null, modifier = Modifier.size(32.dp))
            Text(
                line,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
            )
            Icon(PambiIcons.Chevron, contentDescription = null, modifier = Modifier.size(28.dp).mirrorInRtl())
        }
    }
}

@Composable
private fun SosDialog(
    helper: String?,
    hasContact: Boolean,
    onConfirm: () -> Unit,
    onPickContact: () -> Unit,
    onDial: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val elderline = stringResource(R.string.family_elderline_number)
    val cyber = stringResource(R.string.family_cyber_number)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.simple_sos_title), style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    if (hasContact && !helper.isNullOrBlank()) {
                        stringResource(R.string.simple_sos_body, helper)
                    } else {
                        stringResource(R.string.simple_sos_body_no_contact)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                SimpleButton(
                    if (hasContact && !helper.isNullOrBlank()) {
                        stringResource(R.string.simple_sos_yes_call, helper)
                    } else {
                        stringResource(R.string.simple_sos_yes)
                    },
                    onClick = onConfirm,
                    tone = SimpleButtonTone.Urgent,
                    icon = PambiIcons.Call,
                )
                if (!hasContact) {
                    SimpleButton(
                        stringResource(R.string.simple_sos_pick),
                        onClick = onPickContact,
                        tone = SimpleButtonTone.Neutral,
                    )
                }
                SimpleButton(
                    stringResource(R.string.simple_sos_no),
                    onClick = onDismiss,
                    tone = SimpleButtonTone.Neutral,
                )
                Text(
                    stringResource(R.string.family_helplines_title),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
                SimpleButton(
                    stringResource(R.string.family_elderline, elderline),
                    onClick = { onDial(elderline) },
                    tone = SimpleButtonTone.Neutral,
                )
                SimpleButton(
                    stringResource(R.string.family_cyber_helpline, cyber),
                    onClick = { onDial(cyber) },
                    tone = SimpleButtonTone.Neutral,
                )
            }
        },
        confirmButton = {},
    )
}
