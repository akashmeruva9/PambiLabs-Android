package com.pambilabs.feature.scam

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.scam.ScamAction
import com.pambilabs.core.data.scam.ScamActionKind
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamReportPortal
import com.pambilabs.core.data.scam.ScamVerdict
import com.pambilabs.core.designsystem.SecureWindowEffect
import com.pambilabs.core.designsystem.mirrorInRtl

/**
 * "Is this a scam?": paste or share a message, link or screenshot and get a verdict, read out loud. [onBack] is
 * null when there is nowhere to go back to (opened from the share sheet). [onOpenChat] opens the chat, where a
 * call can be described by voice; null hides that option.
 */
@Composable
fun ScamRoute(
    onBack: (() -> Unit)?,
    onOpenChat: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenReportChat: ((String) -> Unit)? = null,
    reportCheckId: String? = null,
    viewModel: ScamViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // From the bubble's "Report scam": open that check, then its report sheet, filled from the check.
    LaunchedEffect(reportCheckId) { reportCheckId?.let(viewModel::onOpenCheck) }
    val ready = state.check?.takeIf { state.reportWhenReady && onOpenReportChat != null }
    val readyDescription = ready?.let { reportDescription(it) }
    LaunchedEffect(ready, readyDescription) {
        if (ready != null && readyDescription != null) {
            viewModel.onReportOpen(REPORT_PORTALS.first(), readyDescription)
        }
    }
    // A report started: its chat shows the live steps, the code box, the take-over and the review.
    LaunchedEffect(state.openChat) {
        val chat = state.openChat ?: return@LaunchedEffect
        viewModel.onReportChatOpened()
        onOpenReportChat?.invoke(chat)
    }
    // The message or screenshot may show someone's OTP or account number: no screenshots, hidden in recents.
    SecureWindowEffect()
    val context = LocalContext.current
    val cannotOpen = stringResource(R.string.scam_cannot_open)
    val pickImage =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.onImagePicked(uri.toString())
        }
    val actions =
        remember(viewModel, onBack, onOpenChat, onOpenReportChat) {
            ScamActions(
                onBack = onBack,
                onText = viewModel::onTextChanged,
                onPickImage = {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onRemoveImage = viewModel::onImageRemoved,
                onCheck = viewModel::onCheck,
                onRetry = viewModel::onRetry,
                onEdit = viewModel::onEdit,
                onCheckAnother = viewModel::onCheckAnother,
                onListen = viewModel::onListen,
                onBlockGuide = viewModel::onBlockGuide,
                onOpenChat = onOpenChat,
                onAction = { action -> context.perform(action, cannotOpen, viewModel::onBlockGuide) },
                onReport = if (onOpenReportChat != null) viewModel::onReportOpen else null,
                report =
                    ReportActions(
                        onChange = viewModel::onReportChange,
                        onStart = viewModel::onReportStart,
                        onDismiss = viewModel::onReportDismiss,
                        onCall1930 = {
                            context.perform(
                                ScamAction("lost_money_1930", ScamActionKind.Call, "", "tel:1930"),
                                cannotOpen,
                                viewModel::onBlockGuide,
                            )
                        },
                    ),
            )
        }
    ScamScreen(state = state, actions = actions, modifier = modifier)
}

/** What the screen can ask for. */
internal data class ScamActions(
    val onBack: (() -> Unit)?,
    val onText: (String) -> Unit,
    val onPickImage: () -> Unit,
    val onRemoveImage: () -> Unit,
    val onCheck: () -> Unit,
    val onRetry: () -> Unit,
    val onEdit: () -> Unit,
    val onCheckAnother: () -> Unit,
    val onListen: () -> Unit,
    val onBlockGuide: (Boolean) -> Unit,
    val onOpenChat: (() -> Unit)?,
    val onAction: (ScamAction) -> Unit,
    /** Opens "Report it with Pambi" for a portal, with the description to start from; null hides those rows. */
    val onReport: ((ScamReportPortal, String) -> Unit)? = null,
    val report: ReportActions? = null,
)

/** Calls open the dialler with the number filled in; the user presses call. Pambi never calls by itself. */
private fun Context.perform(
    action: ScamAction,
    cannotOpen: String,
    onGuide: (Boolean) -> Unit,
) {
    val intent =
        when (action.kind) {
            ScamActionKind.Call -> {
                action.target?.let { Intent(Intent.ACTION_DIAL, it.toUri()) }
            }

            ScamActionKind.OpenUrl -> {
                action.target?.let { Intent(Intent.ACTION_VIEW, it.toUri()) }
            }

            ScamActionKind.Guide -> {
                onGuide(true)
                null
            }

            ScamActionKind.Advice -> {
                null
            }
        } ?: return
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, cannotOpen, Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun ScamScreen(
    state: ScamUiState,
    actions: ScamActions,
    modifier: Modifier = Modifier,
) {
    // On an answer, the app's own words follow the answer's language, so nothing English sits next to Hindi.
    InLanguage(if (state.phase == ScamPhase.Result) state.check?.language else null) {
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp)
                    .testTag(SCAM_SCREEN_TAG),
        ) {
            Header(onBack = actions.onBack, showSubtitle = state.phase == ScamPhase.Editing)
            Spacer(Modifier.height(24.dp))
            Crossfade(targetState = state.phase, animationSpec = tween(STATE_FADE_MS), label = "scam-phase") { phase ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (phase) {
                        ScamPhase.Editing -> Editing(state, actions)
                        ScamPhase.Checking -> Checking()
                        ScamPhase.Result -> state.check?.let { Verdict(it, state.speaking, actions) }
                        ScamPhase.Failed -> Problem(state.error ?: ScamError.Server, actions)
                    }
                }
            }
        }
        if (state.blockGuideOpen) BlockGuide(onClose = { actions.onBlockGuide(false) })
        val draft = state.report
        val check = state.check
        if (draft != null && check != null && actions.report != null) ReportSheet(draft, check, actions.report)
    }
}

internal const val SCAM_SCREEN_TAG = "scam-screen"

private const val STATE_FADE_MS = 220

@Composable
private fun Header(
    onBack: (() -> Unit)?,
    showSubtitle: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp).size(48.dp)) {
                Icon(
                    ScamIcons.Back,
                    contentDescription = stringResource(R.string.scam_back),
                    modifier = Modifier.mirrorInRtl(),
                )
            }
        } else {
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = stringResource(R.string.scam_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() },
        )
        if (showSubtitle) {
            Text(
                text = stringResource(R.string.scam_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// --- typing the message ---

@Composable
private fun ColumnScope.Editing(
    state: ScamUiState,
    actions: ScamActions,
) {
    TextField(
        value = state.text,
        onValueChange = actions.onText,
        label = { Text(stringResource(R.string.scam_input_label)) },
        placeholder = { Text(stringResource(R.string.scam_input_hint)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        minLines = 5,
        maxLines = 12,
        shape = RoundedCornerShape(20.dp),
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        modifier = Modifier.fillMaxWidth(),
    )
    ScreenshotRow(state, actions)
    Button(
        onClick = actions.onCheck,
        enabled = state.canCheck,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Icon(ScamIcons.Shield, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.scam_check),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
    val onOpenChat = actions.onOpenChat
    if (onOpenChat != null) {
        Spacer(Modifier.height(12.dp))
        SectionLabel(stringResource(R.string.scam_call_section))
        LinkRow(
            icon = ScamIcons.Phone,
            tint = MaterialTheme.colorScheme.onSurface,
            title = stringResource(R.string.scam_call_open_chat),
            subtitle = stringResource(R.string.scam_call_hint),
            onClick = onOpenChat,
            modifier = Modifier.clip(RoundedCornerShape(16.dp)),
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            ScamIcons.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Text(
            stringResource(R.string.scam_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

/** Add, reading or added: one quiet row under the message, never a second big button. */
@Composable
private fun ScreenshotRow(
    state: ScamUiState,
    actions: ScamActions,
) {
    val colors = MaterialTheme.colorScheme
    when {
        state.readingImage -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                Text(
                    stringResource(R.string.scam_screenshot_reading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }

        state.image != null -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceContainerLow)
                        .clickable(role = Role.Button, onClick = actions.onPickImage)
                        .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            ) {
                SoftIcon(ScamIcons.Image, tint = colors.primary)
                Text(
                    stringResource(R.string.scam_screenshot_added),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                IconButton(onClick = actions.onRemoveImage, modifier = Modifier.size(48.dp)) {
                    Icon(ScamIcons.Close, contentDescription = stringResource(R.string.scam_remove_screenshot))
                }
            }
        }

        else -> {
            TextButton(
                onClick = actions.onPickImage,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(ScamIcons.Image, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.scam_add_screenshot),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

// --- waiting ---

@Composable
private fun Checking() {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        SoftIcon(
            ScamIcons.Shield,
            tint = colors.primary,
            size = 48.dp,
            iconSize = 24.dp,
            modifier = Modifier.pulse(colors.primary, active = true),
        )
        Text(
            text = stringResource(R.string.scam_checking),
            style = MaterialTheme.typography.titleLarge,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(CircleShape),
        trackColor = colors.surfaceContainerHigh,
    )
    listOf(
        R.string.scam_checking_step_links,
        R.string.scam_checking_step_patterns,
        R.string.scam_checking_step_advice,
    ).forEach { step ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 32.dp)) {
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.outline),
            )
            Text(
                stringResource(step),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
    // Where the answer will appear: a calm placeholder, not a bare spinner.
    Spacer(Modifier.height(12.dp))
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainerLow)
                .padding(20.dp),
    ) {
        val bar = colors.surfaceContainerHighest
        Box(Modifier.size(48.dp).clip(CircleShape).shimmer(bar))
        Box(
            Modifier
                .fillMaxWidth(0.45f)
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .shimmer(bar),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(8.dp))
                .shimmer(bar),
        )
        Box(
            Modifier
                .fillMaxWidth(0.8f)
                .height(14.dp)
                .clip(RoundedCornerShape(8.dp))
                .shimmer(bar),
        )
    }
}

// --- the verdict ---

@Composable
private fun ColumnScope.Verdict(
    check: ScamCheck,
    speaking: Boolean,
    actions: ScamActions,
) {
    VerdictHero(check, speaking, actions.onListen)
    if (check.degraded) CautionNote(stringResource(R.string.scam_degraded))
    if (check.actions.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        SectionLabel(stringResource(R.string.scam_what_to_do))
        val description = reportDescription(check)
        val onReport = actions.onReport
        val reportable = onReport != null && check.checkId.isNotBlank() && check.verdict != ScamVerdict.NoSigns
        Actions(
            check.actions,
            actions.onAction,
            reports = if (reportable) REPORT_PORTALS else emptyList(),
            onReport = { portal -> onReport?.invoke(portal, description) },
        )
    }
    // The degraded note above already says the check was not complete.
    val reasons = if (check.degraded) check.reasons.filter { it.code != "could_not_check_fully" } else check.reasons
    Why(check, reasons)
    if (check.disclaimer.isNotBlank()) {
        Text(
            check.disclaimer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
    FilledTonalButton(
        onClick = actions.onCheckAnother,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(stringResource(R.string.scam_check_another), style = MaterialTheme.typography.titleSmall)
    }
}

/** The answer first: a big icon, one verdict word, the kind of scam, one plain sentence, and Listen. */
@Composable
private fun VerdictHero(
    check: ScamCheck,
    speaking: Boolean,
    onListen: () -> Unit,
) {
    val tone = toneOf(check.verdict)
    val title =
        stringResource(
            when (check.verdict) {
                ScamVerdict.LikelyScam -> R.string.scam_verdict_likely
                ScamVerdict.Suspicious -> R.string.scam_verdict_suspicious
                ScamVerdict.NoSigns -> R.string.scam_verdict_no_signs
            },
        )
    val type = typeLabel(check)
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = tone.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().testTag(VERDICT_TAG),
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 22.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                SoftIcon(tone.icon, tint = tone.accent, size = 56.dp, iconSize = 30.dp)
                Spacer(Modifier.weight(1f))
                if (check.audioId != null) ListenButton(speaking, tone.accent, onListen)
            }
            Spacer(Modifier.height(16.dp))
            // TalkBack reads the verdict and its kind as one heading, then the summary.
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(end = 8.dp).semantics(mergeDescendants = true) { heading() },
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, lineHeight = 32.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = tone.accent,
                )
                if (type != null) {
                    Text(
                        type,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (check.spokenSummary.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    check.spokenSummary,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
                    modifier = Modifier.padding(end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

internal const val VERDICT_TAG = "scam-verdict"

/** A round Listen / Stop button that breathes while the answer is being read out. */
@Composable
private fun ListenButton(
    speaking: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val label = stringResource(if (speaking) R.string.scam_stop_listening else R.string.scam_listen)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(56.dp)
                .pulse(accent, active = speaking)
                .clip(CircleShape)
                .background(if (speaking) accent else accent.copy(alpha = 0.16f))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
    ) {
        Icon(
            if (speaking) ScamIcons.Stop else ScamIcons.Speaker,
            contentDescription = null,
            tint = if (speaking) MaterialTheme.colorScheme.surface else accent,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun CautionNote(text: String) {
    val amber = cautionColor()
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp)) {
        Icon(
            ScamIcons.ShieldAlert,
            contentDescription = null,
            tint = amber,
            modifier = Modifier.padding(top = 2.dp).size(18.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
internal fun typeLabel(check: ScamCheck): String? {
    if (check.verdict == ScamVerdict.NoSigns) return null
    val res =
        when (check.scamType) {
            "digital_arrest" -> R.string.scam_type_digital_arrest
            "courier_customs" -> R.string.scam_type_courier_customs
            "kyc_bank_update" -> R.string.scam_type_kyc_bank_update
            "utility_disconnection" -> R.string.scam_type_utility_disconnection
            "upi_collect_qr" -> R.string.scam_type_upi_collect_qr
            "investment_trading" -> R.string.scam_type_investment_trading
            "task_job" -> R.string.scam_type_task_job
            "loan_app" -> R.string.scam_type_loan_app
            "lottery_prize_refund" -> R.string.scam_type_lottery_prize_refund
            "impersonation_family" -> R.string.scam_type_impersonation_family
            "fake_support" -> R.string.scam_type_fake_support
            "sim_telecom" -> R.string.scam_type_sim_telecom
            "sextortion" -> R.string.scam_type_sextortion
            "phishing_link" -> R.string.scam_type_phishing_link
            "apk_malware" -> R.string.scam_type_apk_malware
            "", "none" -> return null
            else -> R.string.scam_type_other
        }
    return stringResource(res)
}

@Composable
private fun Bullet(
    text: String,
    icon: ImageVector,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 3.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 14.dp))
    }
}

/**
 * Advice is text, never a button. The 1930 call is the one filled button only when the server puts it first
 * (money or a code has already gone); otherwise it is a row like the others. Every row opens something: the
 * dialler with the number filled in, an official site, or the block guide.
 */
@Composable
private fun Actions(
    list: List<ScamAction>,
    onAction: (ScamAction) -> Unit,
    reports: List<ScamReportPortal> = emptyList(),
    onReport: (ScamReportPortal) -> Unit = {},
) {
    val advice = list.filter { it.kind == ScamActionKind.Advice }
    val callFirst = list.firstOrNull()?.kind == ScamActionKind.Call
    val primary = if (callFirst) list.first() else null
    val rows =
        list.filter {
            it !== primary &&
                (it.kind == ScamActionKind.Call || it.kind == ScamActionKind.OpenUrl || it.kind == ScamActionKind.Guide)
        }
    if (primary != null) CallButton(primary, onAction)
    if (advice.isNotEmpty()) {
        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            advice.forEach { Bullet(it.label, ScamIcons.Check, MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (rows.isNotEmpty() || reports.isNotEmpty()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            // Money first (1930), then "Pambi reports it", then the plain "open the portal" rows.
            val calls = rows.filter { it.kind == ScamActionKind.Call }
            val rest = rows.filter { it.kind != ScamActionKind.Call }
            calls.forEach { a -> ActionRow(a, onAction) { RowDivider() } }
            reports.forEachIndexed { i, p ->
                ReportRow(p, onReport)
                if (i != reports.lastIndex || rest.isNotEmpty()) RowDivider()
            }
            rest.forEachIndexed { i, a -> ActionRow(a, onAction) { if (i != rest.lastIndex) RowDivider() } }
        }
    }
}

@Composable
private fun ActionRow(
    action: ScamAction,
    onAction: (ScamAction) -> Unit,
    after: @Composable () -> Unit,
) {
    val hint =
        when (action.kind) {
            ScamActionKind.Call -> stringResource(R.string.scam_opens_dialer)
            ScamActionKind.OpenUrl -> stringResource(R.string.scam_opens_website)
            else -> null
        }
    val (icon, tint) =
        when (action.kind) {
            ScamActionKind.Call -> ScamIcons.Phone to dangerColor()
            ScamActionKind.OpenUrl -> ScamIcons.OpenInNew to MaterialTheme.colorScheme.onSurface
            else -> ScamIcons.Block to MaterialTheme.colorScheme.onSurface
        }
    LinkRow(
        icon = icon,
        tint = tint,
        title = action.label,
        subtitle = if (action.kind == ScamActionKind.OpenUrl) action.target?.let(::hostOf) else null,
        onClick = { onAction(action) },
        modifier = if (hint != null) Modifier.semantics { contentDescription = "${action.label}. $hint" } else Modifier,
    )
    after()
}

/** "Report it with Pambi" for one portal: Pambi fills the form, the user checks it and presses Submit. */
@Composable
private fun ReportRow(
    portal: ScamReportPortal,
    onReport: (ScamReportPortal) -> Unit,
) {
    LinkRow(
        icon = ScamIcons.Shield,
        tint = MaterialTheme.colorScheme.primary,
        title =
            stringResource(
                if (portal ==
                    ScamReportPortal.Chakshu
                ) {
                    R.string.scam_report_row_chakshu
                } else {
                    R.string.scam_report_row_cybercrime
                },
            ),
        subtitle = stringResource(R.string.scam_report_row_hint),
        onClick = { onReport(portal) },
    )
}

internal val REPORT_PORTALS = listOf(ScamReportPortal.Chakshu, ScamReportPortal.NcrpSuspect)

/** A tappable row: an icon in a soft circle, a title, an optional muted line, and a chevron. */
@Composable
private fun LinkRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        SoftIcon(icon, tint = tint)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 3)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }
        }
        Icon(
            ScamIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp).mirrorInRtl(),
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 66.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/** A deep red that holds white text at over 6:1 in light and dark; red is kept for danger. */
private val CallRed = Color(0xFFB3261E)

private fun hostOf(url: String): String? = url.toUri().host?.removePrefix("www.")

@Composable
private fun CallButton(
    action: ScamAction,
    onAction: (ScamAction) -> Unit,
) {
    val hint = stringResource(R.string.scam_opens_dialer)
    Button(
        onClick = { onAction(action) },
        colors = ButtonDefaults.buttonColors(containerColor = CallRed, contentColor = Color.White),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .semantics { contentDescription = "${action.label}. $hint" },
    ) {
        Icon(ScamIcons.Phone, contentDescription = null, modifier = Modifier.size(22.dp))
        Text(
            action.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** "Why we think so" and what Pambi looked at, folded away until asked for. */
@Composable
private fun Why(
    check: ScamCheck,
    reasons: List<com.pambilabs.core.data.scam.ScamReason>,
) {
    val checked =
        buildList {
            if (check.foundLinks.isNotEmpty()) {
                add(stringResource(R.string.scam_checked_links, check.foundLinks.joinToString(", ")))
            }
            if (check.foundNumbers.isNotEmpty()) {
                add(stringResource(R.string.scam_checked_numbers, check.foundNumbers.joinToString(", ")))
            }
            if (check.foundUpiIds.isNotEmpty()) {
                add(stringResource(R.string.scam_checked_upi, check.foundUpiIds.joinToString(", ")))
            }
        }
    if (reasons.isEmpty() && checked.isEmpty()) return
    var open by rememberSaveable(check.checkId) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, animationSpec = tween(STATE_FADE_MS), label = "why-turn")
    val tone = toneOf(check.verdict)
    val state = stringResource(if (open) R.string.scam_expanded else R.string.scam_collapsed)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .animateContentSize(tween(STATE_FADE_MS)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { open = !open }
                    .semantics { stateDescription = state }
                    .testTag(WHY_TAG)
                    .padding(horizontal = 16.dp),
        ) {
            Text(
                stringResource(R.string.scam_why),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Icon(
                ScamIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp).rotate(turn),
            )
        }
        if (open) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                reasons.forEach { Bullet(it.text, tone.icon, tone.accent) }
                if (checked.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.scam_checked),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    checked.forEach {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

internal const val WHY_TAG = "scam-why"

// --- problems ---

/** A designed problem state: an icon in a soft circle, one sentence, one action. */
@Composable
private fun ColumnScope.Problem(
    error: ScamError,
    actions: ScamActions,
) {
    val message =
        stringResource(
            when (error) {
                ScamError.Network -> R.string.scam_error_network
                ScamError.TooMany -> R.string.scam_error_too_many
                ScamError.TooLarge -> R.string.scam_error_too_large
                ScamError.BadImage -> R.string.scam_error_bad_image
                ScamError.SignedOut -> R.string.scam_error_signed_out
                ScamError.Server -> R.string.scam_error_server
            },
        )
    Spacer(Modifier.height(24.dp))
    SoftIcon(
        if (error == ScamError.Network) ScamIcons.Offline else ScamIcons.Info,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        size = 72.dp,
        iconSize = 32.dp,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        message,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
    Text(
        stringResource(R.string.scam_error_general_rule),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    )
    Spacer(Modifier.height(16.dp))
    val canRetry = error == ScamError.Network || error == ScamError.Server || error == ScamError.TooMany
    if (canRetry) {
        Button(onClick = actions.onRetry, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.scam_try_again), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (error != ScamError.SignedOut) {
        if (canRetry) {
            TextButton(
                onClick = actions.onEdit,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.scam_edit_message), style = MaterialTheme.typography.titleSmall)
            }
        } else {
            Button(onClick = actions.onEdit, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.scam_edit_message), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// --- how to block a number ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlockGuide(onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftIcon(ScamIcons.Block, tint = MaterialTheme.colorScheme.onSurface)
                Text(
                    stringResource(R.string.scam_block_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 14.dp).semantics { heading() },
                )
            }
            val steps = listOf(R.string.scam_block_phone, R.string.scam_block_whatsapp, R.string.scam_block_report)
            Column {
                steps.forEachIndexed { i, step ->
                    GuideStep(number = i + 1, text = stringResource(step), last = i == steps.lastIndex)
                }
            }
            FilledTonalButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.scam_block_close), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** One numbered step with a thin line down to the next, like a stepper. */
@Composable
private fun GuideStep(
    number: Int,
    text: String,
    last: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(28.dp).clip(CircleShape).background(colors.surfaceContainerHighest),
            ) {
                Text(number.toString(), style = MaterialTheme.typography.labelLarge)
            }
            if (!last) {
                Box(
                    Modifier
                        .padding(vertical = 4.dp)
                        .width(2.dp)
                        .weight(1f)
                        .background(colors.outlineVariant),
                )
            }
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = 14.dp, top = 3.dp, bottom = if (last) 0.dp else 16.dp),
        )
    }
}
