package com.pambilabs.feature.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.REVIEW_SCHEME
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.core.designsystem.PambiWordmark
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.TaskActivity
import com.pambilabs.feature.chat.activity.stepText
import com.pambilabs.feature.chat.browser.SecurePageDialog
import com.pambilabs.feature.chat.voice.VoiceModeDialog
import com.pambilabs.feature.chat.voice.VoiceModeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatRoute(
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    onOpenTask: (taskId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReview: (taskId: String) -> Unit = {},
    listenOnOpen: Boolean = false,
    onOpenHealthCamera: (() -> Unit)? = null,
    onCheckScam: (() -> Unit)? = null,
    onOpenScreenHelp: (() -> Unit)? = null,
    viewModel: ChatViewModel = hiltViewModel(),
    voiceMode: VoiceModeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The bubble's "Talk to Pambi": listen at once, once, and only if the microphone is already allowed.
    var listened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(listenOnOpen) {
        if (!listenOnOpen || listened) return@LaunchedEffect
        listened = true
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.onMicTapped()
    }
    var explainMic by remember { mutableStateOf(false) }
    // The microphone is asked for either to record one message or to open voice mode.
    var micForVoiceMode by remember { mutableStateOf(false) }
    val voiceState by voiceMode.uiState.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val needsYouLine = stringResource(R.string.voice_mode_needs_you_spoken)
    val askForMic =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            when {
                !granted -> viewModel.onPermissionDenied()
                micForVoiceMode -> voiceMode.onOpen(locale, needsYouLine)
                else -> viewModel.onMicTapped()
            }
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
    // The take-over page or a task's live view, full screen in the app's own browser.
    state.securePage?.let { page ->
        SecurePageDialog(
            link = page.link,
            title = stringResource(if (page.live) R.string.live_view_title else R.string.secure_page_title),
            onClose = viewModel::onSecurePageClosed,
        )
    }

    fun micGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun openVoiceMode() {
        withLocation {
            if (micGranted()) {
                voiceMode.onOpen(locale, needsYouLine)
            } else {
                micForVoiceMode = true
                explainMic = true
            }
        }
    }
    // Voice mode never runs behind another screen: leaving the app or the chat ends it.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voiceMode.onEnd() }
    if (voiceState.isOpen) {
        VoiceModeDialog(
            state = voiceState,
            onTalk = voiceMode::onTalk,
            onStop = voiceMode::onStop,
            onEnd = voiceMode::onEnd,
            // Opens the review only; the user decides there with their own tap. A merchant-app link stays on its
            // card in the chat, where the user opens it.
            onOpenReview = { link ->
                voiceMode.onEnd()
                when (link?.kind) {
                    LinkKind.Review -> onOpenReview(link.url.removePrefix(REVIEW_SCHEME))
                    LinkKind.SecurePage -> viewModel.onOpenSecurePage(link.url)
                    else -> Unit
                }
            },
        )
    }
    // ＋ > Attach a document: the system picker (no storage permission), then the same confirmation Connections asks
    // for before saving a document, then each is saved to the user's files and shows as a chip above the composer.
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val attachTitle = stringResource(R.string.chat_attach_confirm_title)
    val attachSubtitle = stringResource(R.string.chat_attach_confirm_subtitle)
    val attachLabelFormat = stringResource(R.string.chat_attach_label)
    val pickDocuments =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val host = activity
            if (uris.isEmpty() || host == null) return@rememberLauncherForActivityResult
            scope.launch {
                if (viewModel.confirmSave(host, attachTitle, attachSubtitle)) {
                    viewModel.onDocumentsPicked(uris.map { it.toString() }, attachLabelFormat)
                }
            }
        }
    val complaintDraft = stringResource(R.string.chat_option_complaint_draft)
    val options =
        buildList {
            add(
                ComposerOption(R.string.chat_option_attach, R.string.chat_option_attach_hint, R.drawable.ic_attach) {
                    if (!state.canAttach) {
                        viewModel.onAttachFull()
                    } else {
                        try {
                            pickDocuments.launch(DOCUMENT_TYPES)
                        } catch (_: ActivityNotFoundException) {
                            viewModel.onPickerUnavailable()
                        }
                    }
                },
            )
            add(
                ComposerOption(R.string.chat_option_voice, R.string.chat_option_voice_hint, R.drawable.ic_waveform) {
                    openVoiceMode()
                },
            )
            onOpenHealthCamera?.let {
                add(
                    ComposerOption(
                        R.string.chat_option_photo,
                        R.string.chat_option_photo_hint,
                        R.drawable.ic_camera,
                        it,
                    ),
                )
            }
            onCheckScam?.let {
                add(ComposerOption(R.string.chat_option_scam, R.string.chat_option_scam_hint, R.drawable.ic_shield, it))
            }
            // Typed in for the user to read and send; nothing is sent by the tap.
            add(
                ComposerOption(
                    R.string.chat_option_complaint,
                    R.string.chat_option_complaint_hint,
                    R.drawable.ic_complaint,
                ) {
                    viewModel.onInputChanged(complaintDraft)
                },
            )
            onOpenScreenHelp?.let {
                add(
                    ComposerOption(
                        R.string.chat_option_screen_help,
                        R.string.chat_option_screen_help_hint,
                        R.drawable.ic_screen_help,
                        it,
                    ),
                )
            }
        }
    ChatScreen(
        state = state,
        onMic = {
            withLocation {
                if (micGranted()) {
                    viewModel.onMicTapped()
                } else {
                    micForVoiceMode = false
                    explainMic = true
                }
            }
        },
        options = options,
        onVoiceMode = ::openVoiceMode,
        onStopRecording = viewModel::onStopRecording,
        onCancelRecording = viewModel::onCancelRecording,
        onInputChanged = viewModel::onInputChanged,
        onSuggestion = viewModel::onInputChanged,
        onSend = {
            viewModel.onSendRequested()
            withLocation(viewModel::onSend)
        },
        onRetry = viewModel::onRetry,
        onRemoveAttachment = viewModel::onRemoveAttachment,
        onOpenTask = onOpenTask,
        onOpenLink = { link ->
            when (link.kind) {
                LinkKind.Review -> onOpenReview(link.url.removePrefix(REVIEW_SCHEME))

                // The take-over page opens in the app's own browser, never in Chrome.
                LinkKind.SecurePage -> viewModel.onOpenSecurePage(link.url)

                else -> openLink(context, link)
            }
        },
        onQuickReply = { text -> withLocation { viewModel.onQuickReply(text) } },
        onToggleActivity = viewModel::onToggleActivity,
        onStopTask = viewModel::onStopTask,
        onWatchLive = viewModel::onWatchLive,
        onWeeklyCheck = viewModel::onWeeklyCheck,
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
    onToggleActivity: (taskId: String, phase: ActivityPhase, expanded: Boolean) -> Unit = { _, _, _ -> },
    onStopTask: (taskId: String) -> Unit = {},
    onWatchLive: (taskId: String) -> Unit = {},
    onWeeklyCheck: (GovReceipt) -> Unit = {},
    options: List<ComposerOption> = emptyList(),
    onVoiceMode: (() -> Unit)? = null,
    onRemoveAttachment: (String) -> Unit = {},
    clock: () -> Long = System::currentTimeMillis,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Header(onMenu = onMenu, onNewChat = onNewChat)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.items.isEmpty()) {
                // With the keyboard up or something typed, the ideas step aside so nothing hides behind the composer.
                @OptIn(ExperimentalLayoutApi::class)
                val typing = WindowInsets.isImeVisible || state.input.isNotBlank()
                EmptyState(
                    onSuggestion = onSuggestion,
                    showSuggestions = !typing,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Conversation(
                    state = state,
                    clock = clock,
                    actions =
                        remember(
                            onRetry,
                            onOpenTask,
                            onOpenLink,
                            onQuickReply,
                            onToggleActivity,
                            onStopTask,
                            onWatchLive,
                            onWeeklyCheck,
                        ) {
                            MessageActions(
                                onRetry,
                                onOpenTask,
                                onOpenLink,
                                onQuickReply,
                                onToggleActivity,
                                onStopTask,
                                onWeeklyCheck,
                                onWatchLive,
                            )
                        },
                )
            }
        }
        VoiceNoticeText(state.notice)
        when (val voice = state.voice) {
            VoiceState.Idle -> {
                Composer(
                    state,
                    onInputChanged,
                    onSend,
                    onMic,
                    options = options,
                    onVoiceMode = onVoiceMode,
                    onRemoveAttachment = onRemoveAttachment,
                )
            }

            is VoiceState.Recording -> {
                RecordingBar(voice.seconds, onStopRecording, onCancelRecording)
            }

            VoiceState.Sending -> {
                SendingBar()
            }
        }
    }
}

/**
 * The list, kept at the newest message while the user is there; scrolled up, a button brings them back. While Pambi
 * works on a task whose activity is out of view, a pill at the top says what it is doing, and a tap shows it.
 * One clock ticks once a second, only while a task is running, and only the activity's timer reads it.
 */
@Composable
private fun Conversation(
    state: ChatUiState,
    clock: () -> Long,
    actions: MessageActions,
) {
    val items = state.items
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (items.size - 1).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val working = state.working
    val ticking = working?.phase == ActivityPhase.Working
    val now by produceState(clock(), ticking) {
        value = clock()
        while (ticking) {
            delay(TICK_MS)
            value = clock()
        }
    }
    val nowProvider = remember { { now } }
    // Follow the newest row unless the user has scrolled up to read.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling -> if (!scrolling) follow = !listState.canScrollForward }
    }
    LaunchedEffect(items) {
        if (follow && items.isNotEmpty()) listState.scrollToItem(items.lastIndex, Int.MAX_VALUE)
    }
    val showJump by remember { derivedStateOf { listState.canScrollForward && !follow } }
    val workingKey = working?.let { "activity-${it.taskId}" }
    val workingOffScreen by remember(workingKey) {
        derivedStateOf {
            workingKey != null && listState.layoutInfo.visibleItemsInfo.none { it.key == workingKey }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        MessageList(
            items = items,
            listState = listState,
            now = nowProvider,
            actions = actions,
            statusChecks = state.statusChecks,
            liveOpening = state.liveOpening,
        )
        AnimatedVisibility(
            visible = workingOffScreen && working != null,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
        ) {
            if (working != null) {
                WorkingPill(working) {
                    val index = items.indexOfFirst { it.key == workingKey }
                    if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
                }
            }
        }
        AnimatedVisibility(
            visible = showJump,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
        ) {
            SmallFloatingActionButton(
                onClick = {
                    follow = true
                    scope.launch { listState.animateScrollToItem(items.lastIndex, Int.MAX_VALUE) }
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_arrow_down),
                    contentDescription = stringResource(R.string.chat_scroll_to_bottom),
                )
            }
        }
    }
}

/** "● Checking prices on Zepto": what Pambi is doing, while its activity is scrolled out of view. */
@Composable
private fun WorkingPill(
    activity: TaskActivity,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.activity_jump)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 4.dp,
        modifier =
            Modifier
                .padding(horizontal = 24.dp)
                .heightIn(min = 48.dp)
                .semantics { contentDescription = label },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            if (activity.phase == ActivityPhase.Working) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
            Text(
                text = activity.current?.let { stepText(it) } ?: stringResource(R.string.activity_working),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

private const val TICK_MS = 1_000L

/** What the backend keeps for Pambi to attach to a form (docs/app-api.md, "Files"). */
private val DOCUMENT_TYPES = arrayOf("application/pdf", "image/jpeg", "image/png", "image/webp")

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

private class Suggestion(
    val text: Int,
    val hint: Int,
    val icon: Int,
)

private val Suggestions =
    listOf(
        Suggestion(R.string.chat_suggest_food, R.string.chat_suggest_food_hint, R.drawable.ic_food),
        Suggestion(R.string.chat_suggest_bus, R.string.chat_suggest_bus_hint, R.drawable.ic_bus),
        Suggestion(R.string.chat_suggest_cab, R.string.chat_suggest_cab_hint, R.drawable.ic_cab),
        Suggestion(R.string.chat_suggest_train, R.string.chat_suggest_train_hint, R.drawable.ic_train),
    )

@Composable
private fun EmptyState(
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    showSuggestions: Boolean = true,
) {
    // Scrolls, so nothing is cut off at a large font size or with the keyboard open.
    val twoColumns = LocalDensity.current.fontScale < LARGE_FONT
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        PambiMark(52.dp)
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        if (!showSuggestions) return@Column
        Text(
            text = stringResource(R.string.chat_suggest_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 4.dp),
        )
        // Ideas to start from. Tapping one fills the message box; the user decides whether to send it.
        Suggestions.chunked(if (twoColumns) 2 else 1).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            ) {
                row.forEach { suggestion ->
                    SuggestionCard(suggestion, onSuggestion, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    suggestion: Suggestion,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = stringResource(suggestion.text)
    Surface(
        onClick = { onSuggestion(text) },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                painterResource(suggestion.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).padding(bottom = 2.dp),
            )
            Text(text = text, style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(suggestion.hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val LARGE_FONT = 1.5f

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
            VoiceNotice.StopFailed -> R.string.chat_stop_failed
            VoiceNotice.LiveUnavailable -> R.string.live_view_unavailable
            VoiceNotice.SecurePageBlocked -> R.string.secure_page_blocked
            VoiceNotice.TooManyDocuments -> R.string.chat_attach_too_many
            VoiceNotice.ConfirmFailed -> R.string.chat_attach_confirm_failed
            VoiceNotice.NoPicker -> R.string.chat_attach_no_picker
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
