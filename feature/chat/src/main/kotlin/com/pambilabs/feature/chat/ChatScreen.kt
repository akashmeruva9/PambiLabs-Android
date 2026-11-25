package com.pambilabs.feature.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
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
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.REVIEW_SCHEME
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.core.designsystem.PambiWordmark

@Composable
fun ChatRoute(
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    onOpenTask: (taskId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReview: (taskId: String) -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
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
        onSuggestion = viewModel::onInputChanged,
        onSend = { withLocation(viewModel::onSend) },
        onRetry = viewModel::onRetry,
        onOpenTask = onOpenTask,
        onOpenLink = { link ->
            if (link.kind ==
                LinkKind.Review
            ) {
                onOpenReview(link.url.removePrefix(REVIEW_SCHEME))
            } else {
                openLink(context, link)
            }
        },
        onQuickReply = { text -> withLocation { viewModel.onQuickReply(text) } },
        onMenu = onMenu,
        onNewChat = onNewChat,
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
    onOpenLink: (MessageLink) -> Unit = {},
    onQuickReply: (String) -> Unit = {},
    onSuggestion: (String) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        Header(onMenu = onMenu, onNewChat = onNewChat)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty()) {
                EmptyState(onSuggestion = onSuggestion, modifier = Modifier.fillMaxSize())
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
            PambiWordmark(height = 22.dp, contentDescription = stringResource(R.string.chat_title))
        }
        IconButton(onClick = onNewChat, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_new_chat),
                contentDescription = stringResource(R.string.chats_new),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Scrolls, so nothing is cut off at a large font size or with the keyboard open.
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        PambiMark(48.dp)
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // Ideas to start from. Tapping one fills the message box; the user decides whether to send it.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            listOf(
                R.string.chat_suggest_food,
                R.string.chat_suggest_bus,
                R.string.chat_suggest_cab,
                R.string.chat_suggest_train,
            ).forEach { res ->
                val text = stringResource(res)
                Surface(
                    onClick = { onSuggestion(text) },
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text(text = text, style = MaterialTheme.typography.bodyMedium)
                    }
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

/**
 * Opens a link from Pambi. A merchant link opens in that merchant's app (its App Link, or else the app itself);
 * without the app it opens in the browser. Nothing here ever pays: the user does that in the merchant's app.
 */
private fun openLink(
    context: Context,
    link: MessageLink,
) {
    val uri = link.url.toUri()
    val pkg = link.appPackage
    if (pkg != null) {
        val inApp = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addCategory(Intent.CATEGORY_BROWSABLE)
        if (tryStart(context, inApp)) return
        // The app is installed but does not claim this link: open the app itself.
        context.packageManager.getLaunchIntentForPackage(pkg)?.let { if (tryStart(context, it)) return }
    }
    if (!tryStart(context, Intent(Intent.ACTION_VIEW, uri))) {
        Toast.makeText(context, R.string.chat_link_no_app, Toast.LENGTH_LONG).show()
    }
}

private fun tryStart(
    context: Context,
    intent: Intent,
): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
