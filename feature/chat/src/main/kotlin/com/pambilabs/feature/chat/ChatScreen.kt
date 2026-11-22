package com.pambilabs.feature.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus

@Composable
fun ChatRoute(
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    onOpenTask: (taskId: String) -> Unit,
    onOpenPayments: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showPaymentsPrompt by viewModel.showPaymentsPrompt.collectAsStateWithLifecycle()
    // Looked at again on coming back, so the card goes once a UPI ID has been saved.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPaymentsPrompt() }
    val context = LocalContext.current
    var explainMic by remember { mutableStateOf(false) }
    val askForMic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.onMicTapped() else viewModel.onPermissionDenied()
        }
    if (explainMic) {
        // Asked only now, when the user wants to speak, and with the reason (project rule: just-in-time).
        AlertDialog(
            onDismissRequest = { explainMic = false },
            title = { Text(stringResource(R.string.chat_voice_permission_title)) },
            text = { Text(stringResource(R.string.chat_voice_permission_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        explainMic = false
                        askForMic.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.chat_voice_permission_allow)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { explainMic = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.chat_voice_permission_not_now)) }
            },
        )
    }
    // Where the user is helps Pambi pick the right address and nearby places ("order food" means "near here").
    // It is asked for once, with the reason, on the first thing the user sends. Saying no never blocks anything.
    var afterLocation by remember { mutableStateOf<(() -> Unit)?>(null) }
    var explainLocation by remember { mutableStateOf(false) }
    val askForLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            afterLocation?.invoke()
            afterLocation = null
        }

    fun withLocation(action: () -> Unit) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        if (granted || state.locationExplained) {
            action()
        } else {
            afterLocation = action
            explainLocation = true
        }
    }
    if (explainLocation) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.chat_location_title)) },
            text = { Text(stringResource(R.string.chat_location_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        explainLocation = false
                        viewModel.onLocationExplained()
                        askForLocation.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                            ),
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.chat_location_allow)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        explainLocation = false
                        viewModel.onLocationExplained()
                        afterLocation?.invoke()
                        afterLocation = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.chat_location_not_now)) }
            },
        )
    }
    ChatScreen(
        state = state,
        onMic = {
            withLocation {
                val granted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.onMicTapped() else explainMic = true
            }
        },
        onStopRecording = viewModel::onStopRecording,
        onCancelRecording = viewModel::onCancelRecording,
        onInputChanged = viewModel::onInputChanged,
        onSend = { withLocation(viewModel::onSend) },
        onRetry = viewModel::onRetry,
        onOpenTask = onOpenTask,
        onOpenLink = { url ->
            // An https link to a merchant opens its app when installed (Android App Links), else the browser.
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, R.string.chat_link_no_app, Toast.LENGTH_LONG).show()
            }
        },
        onQuickReply = { text -> withLocation { viewModel.onQuickReply(text) } },
        onMenu = onMenu,
        onNewChat = onNewChat,
        showPaymentsPrompt = showPaymentsPrompt,
        onSetUpPayments = onOpenPayments,
        onPaymentsNotNow = viewModel::onPaymentsPromptDismissed,
        modifier = modifier,
    )
}

@Composable
internal fun ChatScreen(
    state: ChatUiState,
    onMic: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    modifier: Modifier = Modifier,
    showPaymentsPrompt: Boolean = false,
    onSetUpPayments: () -> Unit = {},
    onPaymentsNotNow: () -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    onQuickReply: (String) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        Header(onMenu = onMenu, onNewChat = onNewChat)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty()) {
                EmptyState(modifier = Modifier.align(Alignment.Center))
                if (showPaymentsPrompt) {
                    PaymentsPromptCard(
                        onSetUp = onSetUpPayments,
                        onNotNow = onPaymentsNotNow,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    )
                }
            } else {
                MessageList(
                    state.messages,
                    state.isThinking,
                    onRetry,
                    onOpenTask,
                    onOpenLink = onOpenLink,
                    onQuickReply = onQuickReply,
                )
            }
        }
        VoiceNoticeText(state.notice)
        when (val voice = state.voice) {
            VoiceState.Idle -> Composer(state, onInputChanged, onSend, onMic)
            is VoiceState.Recording -> RecordingBar(voice.seconds, onStopRecording, onCancelRecording)
            VoiceState.Sending -> SendingBar()
        }
    }
}

/** The menu on the left, the name in the middle, and a new chat on the right, as in the apps people already know. */
@Composable
private fun Header(
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = onMenu, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_menu),
                contentDescription = stringResource(R.string.chat_menu),
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.chat_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        IconButton(onClick = onNewChat, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_new_chat),
                contentDescription = stringResource(R.string.chats_new),
            )
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PambiMark(56.dp)
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Offered once: save a UPI ID so Pambi can pay at checkouts without asking for it each time. */
@Composable
private fun PaymentsPromptCard(
    onSetUp: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.chat_payments_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.chat_payments_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onSetUp, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.chat_payments_set_up))
                }
                TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.chat_payments_not_now))
                }
            }
        }
    }
}

@Composable
private fun VoiceNoticeText(notice: VoiceNotice?) {
    if (notice == null) return
    val res =
        when (notice) {
            VoiceNotice.TooShort -> R.string.chat_voice_too_short
            VoiceNotice.NoConnection -> R.string.chat_voice_no_connection
            VoiceNotice.Failed -> R.string.chat_voice_failed
            VoiceNotice.MicUnavailable -> R.string.chat_voice_mic_unavailable
            VoiceNotice.PermissionDenied -> R.string.chat_voice_permission_denied
        }
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier =
            Modifier
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
