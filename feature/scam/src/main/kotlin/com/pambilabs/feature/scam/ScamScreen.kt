package com.pambilabs.feature.scam

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.scam.ScamAction
import com.pambilabs.core.data.scam.ScamActionKind
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamVerdict
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListDivider
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiSectionHeader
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
    viewModel: ScamViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The message or screenshot may show someone's OTP or account number: no screenshots, hidden in recents.
    SecureWindowEffect()
    val context = LocalContext.current
    val cannotOpen = stringResource(R.string.scam_cannot_open)
    val pickImage =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.onImagePicked(uri.toString())
        }
    val actions =
        remember(viewModel, onBack, onOpenChat) {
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
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp)
                .testTag(SCAM_SCREEN_TAG),
    ) {
        Header(onBack = actions.onBack, showSubtitle = state.phase == ScamPhase.Editing)
        when (state.phase) {
            ScamPhase.Editing -> Editing(state, actions)
            ScamPhase.Checking -> Checking()
            ScamPhase.Result -> state.check?.let { Verdict(it, state.speaking, actions) }
            ScamPhase.Failed -> Problem(state.error ?: ScamError.Server, actions)
        }
    }
    if (state.blockGuideOpen) BlockGuide(onClose = { actions.onBlockGuide(false) })
}

internal const val SCAM_SCREEN_TAG = "scam-screen"

@Composable
private fun Header(
    onBack: (() -> Unit)?,
    showSubtitle: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp).size(48.dp)) {
                Icon(
                    ScamIcons.Back,
                    contentDescription = stringResource(R.string.scam_back),
                    modifier = Modifier.mirrorInRtl(),
                )
            }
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
private fun Editing(
    state: ScamUiState,
    actions: ScamActions,
) {
    OutlinedTextField(
        value = state.text,
        onValueChange = actions.onText,
        label = { Text(stringResource(R.string.scam_input_label)) },
        placeholder = { Text(stringResource(R.string.scam_input_hint)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        minLines = 5,
        maxLines = 12,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    )
    when {
        state.readingImage -> {
            PambiGroupedCard {
                PambiListRow(
                    title = stringResource(R.string.scam_screenshot_reading),
                    onClick = {},
                    leading = { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp) },
                    chevron = false,
                    last = true,
                )
            }
        }

        state.image != null -> {
            PambiGroupedCard {
                PambiListRow(
                    title = stringResource(R.string.scam_screenshot_added),
                    onClick = actions.onPickImage,
                    leading = { PambiIconAvatar(ScamIcons.Image, size = 40.dp, accent = true) },
                    chevron = false,
                    last = true,
                    endPadding = 4.dp,
                    trailing = {
                        IconButton(onClick = actions.onRemoveImage, modifier = Modifier.size(48.dp)) {
                            Icon(ScamIcons.Close, contentDescription = stringResource(R.string.scam_remove_screenshot))
                        }
                    },
                )
            }
        }

        else -> {
            OutlinedButton(
                onClick = actions.onPickImage,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(ScamIcons.Image, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.scam_add_screenshot),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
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
        PambiGroupedCard {
            PambiListRow(
                title = stringResource(R.string.scam_call_open_chat),
                subtitle = stringResource(R.string.scam_call_hint),
                onClick = onOpenChat,
                leading = { PambiIconAvatar(ScamIcons.Phone, size = 40.dp) },
                titleMaxLines = 2,
                subtitleMaxLines = 3,
                last = true,
            )
        }
    }
    PambiInfoNote(stringResource(R.string.scam_privacy_note), icon = ScamIcons.Shield)
}

// --- waiting ---

@Composable
private fun Checking() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                Text(
                    text = stringResource(R.string.scam_checking),
                    style = MaterialTheme.typography.titleLarge,
                    modifier =
                        Modifier
                            .padding(start = 16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            listOf(
                R.string.scam_checking_step_links,
                R.string.scam_checking_step_patterns,
                R.string.scam_checking_step_advice,
            ).forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .padding(horizontal = 12.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                    Text(
                        stringResource(step),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

// --- the verdict ---

/** Colour, icon and words together: colour is never the only signal, and there is no green "safe". */
internal data class VerdictTone(
    val container: Color,
    val onContainer: Color,
    val accent: Color,
    val icon: ImageVector,
)

@Composable
internal fun toneOf(verdict: ScamVerdict): VerdictTone {
    val dark = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE
    return when (verdict) {
        ScamVerdict.LikelyScam -> {
            if (dark) {
                VerdictTone(Color(0xFF3A0E0C), Color(0xFFFFDAD6), Color(0xFFFF8A80), ScamIcons.Warning)
            } else {
                VerdictTone(Color(0xFFFBE2DF), Color(0xFF410002), Color(0xFFB3261E), ScamIcons.Warning)
            }
        }

        ScamVerdict.Suspicious -> {
            if (dark) {
                VerdictTone(Color(0xFF33260A), Color(0xFFFFEAB8), Color(0xFFFFC857), ScamIcons.ShieldAlert)
            } else {
                VerdictTone(Color(0xFFFBEFD3), Color(0xFF3D2800), Color(0xFF8A5A00), ScamIcons.ShieldAlert)
            }
        }

        ScamVerdict.NoSigns -> {
            if (dark) {
                VerdictTone(Color(0xFF15202A), Color(0xFFDCE6EF), Color(0xFF9FB8CF), ScamIcons.Info)
            } else {
                VerdictTone(Color(0xFFE2E9EF), Color(0xFF14232F), Color(0xFF3E5A73), ScamIcons.Info)
            }
        }
    }
}

private const val DARK_LUMINANCE = 0.3f

@Composable
private fun Verdict(
    check: ScamCheck,
    speaking: Boolean,
    actions: ScamActions,
) {
    VerdictCard(check, speaking, actions.onListen)
    if (check.degraded) PambiInfoNote(stringResource(R.string.scam_degraded), accent = true)
    // The degraded note above already says the check was not complete.
    val reasons = if (check.degraded) check.reasons.filter { it.code != "could_not_check_fully" } else check.reasons
    if (reasons.isNotEmpty()) {
        PambiSectionHeader(stringResource(R.string.scam_why))
        PambiGroupedCard {
            reasons.forEachIndexed { i, reason ->
                Bullet(text = reason.text, icon = toneOf(check.verdict).icon, tint = toneOf(check.verdict).accent)
                if (i != reasons.lastIndex) PambiListDivider(startIndent = 52.dp)
            }
        }
    }
    if (check.actions.isNotEmpty()) {
        PambiSectionHeader(stringResource(R.string.scam_what_to_do))
        Actions(check.actions, actions.onAction)
    }
    Checked(check)
    if (check.disclaimer.isNotBlank()) {
        Text(
            check.disclaimer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    TextButton(
        onClick = actions.onCheckAnother,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(R.string.scam_check_another), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun VerdictCard(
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
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = tone.container,
        contentColor = tone.onContainer,
        modifier = Modifier.fillMaxWidth().testTag(VERDICT_TAG),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(20.dp)) {
            // TalkBack reads the verdict first, as one heading, then the summary.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { heading() },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(tone.accent.copy(alpha = 0.18f)),
                ) {
                    Icon(tone.icon, contentDescription = null, tint = tone.accent, modifier = Modifier.size(32.dp))
                }
                Column(modifier = Modifier.padding(start = 14.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    typeLabel(check)?.let {
                        Text(
                            stringResource(R.string.scam_type_line, it),
                            style = MaterialTheme.typography.bodyLarge,
                            color = tone.onContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
            if (check.spokenSummary.isNotBlank()) {
                Text(
                    check.spokenSummary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (check.audioId != null) {
                Button(
                    onClick = onListen,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = tone.onContainer,
                            contentColor = tone.container,
                        ),
                    modifier = Modifier.heightIn(min = 56.dp).sizeIn(minWidth = 160.dp),
                ) {
                    Icon(
                        if (speaking) ScamIcons.Stop else ScamIcons.Speaker,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        stringResource(if (speaking) R.string.scam_stop_listening else R.string.scam_listen),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
    }
}

internal const val VERDICT_TAG = "scam-verdict"

@Composable
private fun typeLabel(check: ScamCheck): String? {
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
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
    }
}

/**
 * Advice is text, never a button. A call is the one filled button (it opens the dialler with the number); a link
 * and the block guide are rows that open something.
 */
@Composable
private fun Actions(
    list: List<ScamAction>,
    onAction: (ScamAction) -> Unit,
) {
    val advice = list.filter { it.kind == ScamActionKind.Advice }
    val call = list.filter { it.kind == ScamActionKind.Call }
    val rows = list.filter { it.kind == ScamActionKind.OpenUrl || it.kind == ScamActionKind.Guide }
    // The server puts the 1930 call first when money or a code has already gone; then it leads here too.
    val callFirst = list.firstOrNull()?.kind == ScamActionKind.Call
    if (callFirst) call.forEach { CallButton(it, onAction) }
    if (advice.isNotEmpty()) {
        PambiGroupedCard {
            advice.forEachIndexed { i, a ->
                Bullet(a.label, ScamIcons.Check, MaterialTheme.colorScheme.primary)
                if (i != advice.lastIndex) PambiListDivider(startIndent = 52.dp)
            }
        }
    }
    if (!callFirst) call.forEach { CallButton(it, onAction) }
    if (rows.isNotEmpty()) {
        PambiGroupedCard {
            rows.forEachIndexed { i, a ->
                val website = stringResource(R.string.scam_opens_website)
                PambiListRow(
                    title = a.label,
                    subtitle = if (a.kind == ScamActionKind.OpenUrl) a.target?.let(::hostOf) else null,
                    onClick = { onAction(a) },
                    leading = {
                        PambiIconAvatar(
                            if (a.kind == ScamActionKind.OpenUrl) ScamIcons.OpenInNew else ScamIcons.Block,
                            size = 40.dp,
                        )
                    },
                    titleMaxLines = 3,
                    last = i == rows.lastIndex,
                    modifier =
                        if (a.kind == ScamActionKind.OpenUrl) {
                            Modifier.semantics { contentDescription = "${a.label}. $website" }
                        } else {
                            Modifier
                        },
                )
            }
        }
    }
}

private fun hostOf(url: String): String? = url.toUri().host?.removePrefix("www.")

@Composable
private fun CallButton(
    action: ScamAction,
    onAction: (ScamAction) -> Unit,
) {
    val hint = stringResource(R.string.scam_opens_dialer)
    Button(
        onClick = { onAction(action) },
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .semantics { contentDescription = "${action.label}. $hint" },
    ) {
        Icon(ScamIcons.Phone, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(
            action.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun Checked(check: ScamCheck) {
    val lines =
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
    if (lines.isEmpty()) return
    PambiSectionHeader(stringResource(R.string.scam_checked))
    PambiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(14.dp)) {
            lines.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// --- problems ---

@Composable
private fun Problem(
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(20.dp)) {
            Icon(
                if (error == ScamError.Network) ScamIcons.Offline else ScamIcons.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            Text(
                message,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    PambiInfoNote(stringResource(R.string.scam_error_general_rule), accent = true, icon = ScamIcons.Shield)
    val canRetry = error == ScamError.Network || error == ScamError.Server || error == ScamError.TooMany
    if (canRetry) {
        Button(onClick = actions.onRetry, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.scam_try_again), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (error != ScamError.SignedOut) {
        OutlinedButton(onClick = actions.onEdit, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.scam_edit_message), style = MaterialTheme.typography.titleMedium)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.scam_block_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            listOf(R.string.scam_block_phone, R.string.scam_block_whatsapp, R.string.scam_block_report).forEach {
                Bullet(stringResource(it), ScamIcons.Check, MaterialTheme.colorScheme.primary)
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.scam_block_close), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
