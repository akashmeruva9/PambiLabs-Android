package com.pambilabs.feature.bubble.ask

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pambilabs.core.data.screen.Caution
import com.pambilabs.core.data.screen.CautionKind
import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamCheck
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiListDivider
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiTag
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons

/** What the panel can be asked to do. Each is one function call on the view model. */
class AskActions(
    val onClose: () -> Unit = {},
    val onMic: () -> Unit = {},
    val onQuickAction: (ScreenAction) -> Unit = {},
    val onDoThisForMe: () -> Unit = {},
    val onTypeInstead: () -> Unit = {},
    val onTypedChanged: (String) -> Unit = {},
    val onTypedSent: () -> Unit = {},
    val onReplay: () -> Unit = {},
    val onStopSpeaking: () -> Unit = {},
    val onShowMe: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onGoalChanged: (String) -> Unit = {},
    val onGoalBack: () -> Unit = {},
    val onGoalConfirmed: () -> Unit = {},
    val onScamAction: (ScamAction) -> Unit = {},
)

/**
 * The answer panel: a sheet at the bottom over the dimmed app the user asked about. Voice first, big type, one
 * thing at a time. While the picture is being taken it draws nothing at all, so it is not in the picture.
 */
@Composable
fun AskPanel(
    state: AskUiState,
    actions: AskActions,
    modifier: Modifier = Modifier,
) {
    if (state.phase == AskPhase.Capturing) return
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxSheet = maxHeight * SHEET_MAX
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM)),
        )
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheet),
        ) {
            Column(
                modifier =
                    Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .imePadding()
                        .padding(bottom = 12.dp),
            ) {
                Header(onClose = actions.onClose)
                Column(
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                ) {
                    when (state.phase) {
                        AskPhase.Ready, AskPhase.Listening -> {
                            Listen(state, actions)
                        }

                        AskPhase.Thinking -> {
                            Thinking(state)
                        }

                        AskPhase.Answer -> {
                            Answer(state, actions)
                        }

                        AskPhase.Error -> {
                            Problem(state, actions)
                        }

                        AskPhase.Secure -> {
                            Notice(
                                BubbleIcons.Lock,
                                R.string.ask_secure_title,
                                R.string.ask_secure_body,
                                actions.onClose,
                            )
                        }

                        AskPhase.CaptureFailed -> {
                            Notice(
                                BubbleIcons.Warning,
                                R.string.ask_capture_failed_title,
                                R.string.ask_capture_failed_body,
                                actions.onClose,
                            )
                        }

                        AskPhase.Handoff -> {
                            Handoff(state, actions)
                        }

                        AskPhase.Capturing -> {
                            Unit
                        }
                    }
                }
            }
        }
    }
}

private const val SCRIM = 0.45f
private const val SHEET_MAX = 0.86f

@Composable
private fun Header(onClose: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
    ) {
        PambiMark(size = 28.dp)
        Text(
            text = stringResource(R.string.ask_brand),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 10.dp).weight(1f),
        )
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(BubbleIcons.Close, contentDescription = stringResource(R.string.ask_close))
        }
    }
}

// --- asking ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Listen(
    state: AskUiState,
    actions: AskActions,
) {
    val listening = state.phase == AskPhase.Listening
    Text(
        text = stringResource(if (listening) R.string.ask_listening else R.string.ask_prompt),
        style = MaterialTheme.typography.headlineMedium,
        modifier =
            Modifier.padding(top = 8.dp).semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
    Text(
        text = stringResource(if (listening) R.string.ask_listening_hint else R.string.ask_prompt_hint),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
    if (state.typing) {
        TypedQuestion(state, actions)
    } else {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
            MicButton(listening = listening, onClick = actions.onMic)
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = actions.onTypeInstead, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(BubbleIcons.Keyboard, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.ask_type_instead), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    QuickActions(actions, Modifier.padding(top = 12.dp))
}

@Composable
private fun MicButton(
    listening: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "mic")
    val grow by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (listening) PULSE else 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "grow",
    )
    val label = stringResource(if (listening) R.string.ask_mic_stop else R.string.ask_mic_start)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(120.dp)) {
        if (listening) {
            Box(
                Modifier
                    .size(96.dp)
                    .scale(grow)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.18f)),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = label },
        ) {
            Icon(
                if (listening) BubbleIcons.Stop else BubbleIcons.Mic,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

private const val PULSE = 1.25f
private val StepText =
    androidx.compose.ui.text
        .TextStyle(fontSize = 18.sp, lineHeight = 26.sp)
private const val PULSE_MILLIS = 700

@Composable
private fun TypedQuestion(
    state: AskUiState,
    actions: AskActions,
) {
    OutlinedTextField(
        value = state.typedQuestion,
        onValueChange = actions.onTypedChanged,
        label = { Text(stringResource(R.string.ask_type_hint)) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { actions.onTypedSent() }),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = actions.onMic, modifier = Modifier.size(48.dp)) {
            Icon(BubbleIcons.Mic, contentDescription = stringResource(R.string.ask_mic_start))
        }
        Button(
            onClick = actions.onTypedSent,
            enabled = state.typedQuestion.isNotBlank(),
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.ask_send)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(
    actions: AskActions,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        val explain = { actions.onQuickAction(ScreenAction.Explain) }
        val translate = { actions.onQuickAction(ScreenAction.Translate) }
        val scam = { actions.onQuickAction(ScreenAction.ScamCheck) }
        ActionChip(BubbleIcons.Info, R.string.ask_action_explain, onClick = explain)
        ActionChip(BubbleIcons.Translate, R.string.ask_action_translate, onClick = translate)
        ActionChip(BubbleIcons.Shield, R.string.ask_action_scam, onClick = scam)
        ActionChip(BubbleIcons.Sparkle, R.string.ask_action_do, accent = true, onClick = actions.onDoThisForMe)
    }
}

@Composable
private fun ActionChip(
    icon: ImageVector,
    @StringRes label: Int,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .heightIn(min = 52.dp)
                .clip(CircleShape)
                .background(if (accent) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHigh)
                .border(1.dp, if (accent) colors.primary.copy(alpha = 0.5f) else colors.outlineVariant, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (accent) colors.primary else colors.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp),
            color = colors.onSurface,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun Thinking(state: AskUiState) {
    val words =
        when (state.action) {
            ScreenAction.ScamCheck -> R.string.ask_thinking_scam
            ScreenAction.Translate -> R.string.ask_thinking_translate
            else -> R.string.ask_thinking
        }
    Text(
        stringResource(words),
        style = MaterialTheme.typography.headlineMedium,
        modifier =
            Modifier.padding(top = 8.dp).semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
    state.heard?.let { Heard(it) }
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    Text(
        stringResource(R.string.ask_nothing_kept),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Heard(text: String) {
    Text(
        stringResource(R.string.ask_you_asked, text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

// --- the answer ---

@Composable
private fun Answer(
    state: AskUiState,
    actions: AskActions,
) {
    val answer = state.answer ?: return
    state.heard?.let { Heard(it) }
    // A caution is shown, and spoken, before anything else.
    answer.caution?.let { CautionCard(it, Modifier.padding(top = 12.dp)) }
    val spoken: @Composable () -> Unit = {
        Text(
            text = answer.text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 30.sp),
            modifier =
                Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.canReplay) {
            SpeakRow(state.speaking, actions)
        }
    }
    val scam = answer.scam
    // For a scam check the verdict comes first, then what Pambi says, then why and what to do.
    if (scam != null) ScamCard(scam, actions, Modifier.padding(top = 12.dp), summary = spoken) else spoken()
    if (answer.steps.isNotEmpty()) {
        Steps(answer.steps, Modifier.padding(top = 16.dp))
        Button(
            onClick = actions.onShowMe,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 56.dp),
            shape = CircleShape,
        ) {
            Icon(BubbleIcons.Touch, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                stringResource(R.string.ask_show_me),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        OutlinedButton(
            onClick = actions.onMic,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            shape = CircleShape,
        ) {
            Icon(BubbleIcons.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.ask_ask_again), modifier = Modifier.padding(start = 6.dp))
        }
        if (answer.suggestedGoal != null) {
            OutlinedButton(
                onClick = actions.onDoThisForMe,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = CircleShape,
            ) {
                Icon(BubbleIcons.Sparkle, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.ask_action_do), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun SpeakRow(
    speaking: Boolean,
    actions: AskActions,
) {
    TextButton(
        onClick = if (speaking) actions.onStopSpeaking else actions.onReplay,
        modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
    ) {
        Icon(
            if (speaking) BubbleIcons.Stop else BubbleIcons.Speaker,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text(
            stringResource(if (speaking) R.string.ask_stop_speaking else R.string.ask_replay),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun Steps(
    steps: List<GuideStep>,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        PambiSectionHeader(stringResource(R.string.ask_steps), count = steps.size)
        PambiGroupedCard(Modifier.padding(top = 8.dp)) {
            steps.forEachIndexed { i, step ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    val stepLabel = stringResource(R.string.ask_step_number, step.n)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (i == 0) colors.primary else colors.surfaceContainerHighest)
                                .semantics { contentDescription = stepLabel },
                    ) {
                        Text(
                            step.n.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (i == 0) colors.onPrimary else colors.onSurface,
                        )
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(step.say, style = MaterialTheme.typography.bodyLarge.merge(StepText))
                        if (step.finalAction) {
                            PambiTag(
                                stringResource(R.string.ask_final_button),
                                accent = true,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
                if (i < steps.lastIndex) PambiListDivider(startIndent = 58.dp)
            }
        }
    }
}

@Composable
private fun CautionCard(
    caution: Caution,
    modifier: Modifier = Modifier,
) {
    val title =
        when (caution.kind) {
            CautionKind.FinalStep -> R.string.ask_caution_final
            CautionKind.SensitiveInput -> R.string.ask_caution_sensitive
            CautionKind.ScamSuspected -> R.string.ask_caution_scam
            CautionKind.Unsure -> R.string.ask_caution_unsure
            CautionKind.Other -> R.string.ask_caution_other
        }
    WarnCard(icon = BubbleIcons.Warning, title = stringResource(title), body = caution.say, modifier = modifier)
}

@Composable
private fun WarnCard(
    icon: ImageVector,
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (strong) colors.errorContainer else colors.tertiaryContainer
    val content = if (strong) colors.onErrorContainer else colors.onTertiaryContainer
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(container)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics(mergeDescendants = true) {},
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = content,
                modifier = Modifier.semantics { heading() },
            )
            if (body != null) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = content,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ScamCard(
    scam: ScamCheck,
    actions: AskActions,
    modifier: Modifier = Modifier,
    summary: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        val (title, strong) =
            when (scam.verdict) {
                ScamVerdict.LikelyScam -> R.string.ask_scam_likely to true
                ScamVerdict.Suspicious -> R.string.ask_scam_suspicious to false
                ScamVerdict.NoSigns -> R.string.ask_scam_no_signs to false
            }
        val note =
            when {
                !scam.available -> stringResource(R.string.ask_scam_first_look)
                scam.verdict == ScamVerdict.NoSigns -> stringResource(R.string.ask_scam_no_signs_note)
                else -> null
            }
        WarnCard(
            icon = BubbleIcons.Shield,
            title = stringResource(title),
            body = note,
            strong = strong,
        )
        summary()
        if (scam.reasons.isNotEmpty()) {
            PambiSectionHeader(stringResource(R.string.ask_scam_why), modifier = Modifier.padding(top = 12.dp))
            PambiGroupedCard(Modifier.padding(top = 8.dp)) {
                scam.reasons.forEachIndexed { i, r ->
                    Text(
                        r.text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    if (i < scam.reasons.lastIndex) PambiListDivider(startIndent = 16.dp)
                }
            }
        }
        if (scam.actions.isNotEmpty()) {
            PambiSectionHeader(stringResource(R.string.ask_scam_what_to_do), modifier = Modifier.padding(top = 12.dp))
            PambiGroupedCard(Modifier.padding(top = 8.dp)) {
                scam.actions.forEachIndexed { i, a ->
                    val opens = a.target != null
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .then(
                                    if (opens) {
                                        Modifier.clickable(role = Role.Button, onClick = { actions.onScamAction(a) })
                                    } else {
                                        Modifier
                                    },
                                ).padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        val icon =
                            when (a.kind) {
                                ScamActionKind.Call -> BubbleIcons.Phone
                                ScamActionKind.OpenUrl -> BubbleIcons.OpenLink
                                else -> BubbleIcons.Check
                            }
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (opens) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            a.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (opens) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (opens) colors.primary else colors.onSurface,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                    if (i < scam.actions.lastIndex) PambiListDivider(startIndent = 48.dp)
                }
            }
        }
    }
}

// --- when it did not work ---

@Composable
private fun Problem(
    state: AskUiState,
    actions: AskActions,
) {
    val words =
        when (state.problem) {
            AskProblem.Network -> R.string.ask_error_network
            AskProblem.NotHeard -> R.string.ask_error_not_heard
            AskProblem.TooLarge -> R.string.ask_error_too_large
            AskProblem.RateLimited -> R.string.ask_error_rate
            AskProblem.ConsentNeeded -> R.string.ask_error_consent
            AskProblem.SignedOut -> R.string.ask_error_signed_out
            AskProblem.Unavailable -> R.string.ask_error_unavailable
            AskProblem.MicUnavailable -> R.string.ask_error_mic
            AskProblem.Unknown, null -> R.string.ask_error_unknown
        }
    WarnCard(
        icon = BubbleIcons.Warning,
        title = stringResource(words),
        body = null,
        modifier = Modifier.padding(top = 8.dp),
    )
    val retryable = state.problem !in setOf(AskProblem.ConsentNeeded, AskProblem.SignedOut)
    val speakAgain = state.problem == AskProblem.NotHeard || state.problem == AskProblem.MicUnavailable
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        OutlinedButton(
            onClick = actions.onClose,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            shape = CircleShape,
        ) {
            Text(stringResource(R.string.ask_close))
        }
        if (retryable) {
            Button(
                onClick = if (speakAgain) actions.onMic else actions.onRetry,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = CircleShape,
            ) { Text(stringResource(R.string.ask_try_again)) }
        }
    }
    if (speakAgain) QuickActions(actions, Modifier.padding(top = 16.dp))
}

@Composable
private fun Notice(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes body: Int,
    onClose: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .padding(top = 8.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
    }
    Text(
        stringResource(title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(top = 16.dp).semantics { heading() },
    )
    Text(
        stringResource(body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    Button(
        onClick = onClose,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 52.dp),
        shape = CircleShape,
    ) { Text(stringResource(R.string.ask_close)) }
}

// --- do this for me ---

@Composable
private fun Handoff(
    state: AskUiState,
    actions: AskActions,
) {
    Text(
        stringResource(R.string.ask_handoff_title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
    OutlinedTextField(
        value = state.goalDraft,
        onValueChange = actions.onGoalChanged,
        label = { Text(stringResource(R.string.ask_handoff_label)) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
        minLines = 2,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            BubbleIcons.Eye,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            stringResource(R.string.ask_handoff_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        OutlinedButton(
            onClick = actions.onGoalBack,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            shape = CircleShape,
        ) {
            Text(stringResource(R.string.ask_handoff_back))
        }
        Button(
            onClick = actions.onGoalConfirmed,
            enabled = state.goalDraft.trim().length >= AskViewModel.MIN_GOAL && !state.sendingGoal,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(),
        ) { Text(stringResource(R.string.ask_handoff_start)) }
    }
    Spacer(Modifier.width(1.dp))
}

/** The bubble's own colours: a high-contrast ink disc with Pambi's mark, the same on any app. */
internal object BubbleColors {
    val Disc = PambiPalette.Ink
    val Rim = PambiPalette.Bone
    val Accent = PambiPalette.Signal
}
