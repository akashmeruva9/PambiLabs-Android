package com.pambilabs.feature.bubble.ask

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import com.pambilabs.feature.bubble.ui.ExpandableSection
import com.pambilabs.feature.bubble.ui.MOTION_MEDIUM
import com.pambilabs.feature.bubble.ui.MOTION_SHORT
import com.pambilabs.feature.bubble.ui.SectionLabel
import com.pambilabs.feature.bubble.ui.ShimmerLines
import com.pambilabs.feature.bubble.ui.SoftIcon
import com.pambilabs.feature.bubble.ui.Tone
import com.pambilabs.feature.bubble.ui.toneColors

/** What the panel can be asked to do. Each is one function call on the view model. */
class AskActions(
    val onClose: () -> Unit = {},
    /** Close the panel and tuck the bubble into a slim tab on the screen edge. */
    val onMinimise: () -> Unit = {},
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
 * thing at a time, one primary action. States crossfade into each other; the actions sit pinned at the bottom.
 * While the picture is being taken it draws nothing at all, so it is not in the picture.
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
                        .padding(bottom = 12.dp)
                        .animateContentSize(tween(MOTION_MEDIUM)),
            ) {
                val showHeard = state.phase == AskPhase.Thinking || state.phase == AskPhase.Answer
                Header(
                    heard = state.heard?.takeIf { showHeard },
                    onMinimise = actions.onMinimise,
                    onClose = actions.onClose,
                )
                AnimatedContent(
                    targetState = state.phase,
                    transitionSpec = {
                        fadeIn(tween(MOTION_MEDIUM, delayMillis = MOTION_SHORT / 2)) togetherWith
                            fadeOut(tween(MOTION_SHORT)) using SizeTransform(clip = false)
                    },
                    label = "phase",
                    modifier = Modifier.weight(1f, fill = false),
                ) { phase -> Phase(phase, state, actions) }
            }
        }
    }
}

private const val SCRIM = 0.45f
private const val SHEET_MAX = 0.86f

@Composable
private fun Phase(
    phase: AskPhase,
    state: AskUiState,
    actions: AskActions,
) {
    when (phase) {
        AskPhase.Ready, AskPhase.Listening -> {
            Listen(phase == AskPhase.Listening, state, actions)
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
            Notice(BubbleIcons.Lock, R.string.ask_secure_title, R.string.ask_secure_body, actions.onClose)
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

/**
 * The scrolling body of a state with its actions pinned under it. When the body runs under the actions, a soft
 * fade over its bottom edge says there is more.
 */
@Composable
private fun Layout(
    body: @Composable ColumnScope.() -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scroll: ScrollState = rememberScrollState()
    Column {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(scroll)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = if (footer == null) 8.dp else 0.dp),
            content = body,
        )
        if (footer != null) {
            Box {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
                    content = footer,
                )
                if (scroll.canScrollForward) {
                    val surface = MaterialTheme.colorScheme.surfaceContainerLow
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = -FADE)
                            .fillMaxWidth()
                            .height(FADE)
                            .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))),
                    )
                }
            }
        }
    }
}

private val FADE = 24.dp

/** Pambi, and while it answers the question the user asked, quoted, in their own words. */
@Composable
private fun Header(
    heard: String?,
    onMinimise: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
    ) {
        PambiMark(size = 32.dp)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(text = stringResource(R.string.ask_brand), style = MaterialTheme.typography.titleMedium)
            if (heard != null) {
                val spoken = stringResource(R.string.ask_you_asked, heard)
                Text(
                    text = stringResource(R.string.ask_quote, heard),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        }
        IconButton(onClick = onMinimise, modifier = Modifier.size(48.dp)) {
            Icon(
                BubbleIcons.Minimise,
                contentDescription = stringResource(R.string.ask_minimise),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(
                BubbleIcons.Close,
                contentDescription = stringResource(R.string.ask_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Title(
    @StringRes text: Int,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.headlineMedium,
        modifier =
            modifier.semantics {
                heading()
                if (live) liveRegion = LiveRegionMode.Polite
            },
    )
}

// --- asking ---

@Composable
private fun Listen(
    listening: Boolean,
    state: AskUiState,
    actions: AskActions,
) = Layout(
    body = {
        Title(
            if (listening) R.string.ask_listening else R.string.ask_prompt,
            Modifier.padding(top = 6.dp),
            live = true,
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
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                MicButton(listening = listening, onClick = actions.onMic)
            }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = actions.onTypeInstead, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(BubbleIcons.Keyboard, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.ask_type_instead), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        QuickActions(actions, Modifier.padding(top = 16.dp))
    },
)

/** The hero: a large mic. While it listens, soft rings breathe out of it. */
@Composable
private fun MicButton(
    listening: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(if (listening) R.string.ask_mic_stop else R.string.ask_mic_start)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(140.dp)) {
        if (listening) {
            val t = rememberInfiniteTransition(label = "mic")
            val wave by t.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        tween(PULSE_MILLIS, easing = LinearOutSlowInEasing),
                        RepeatMode.Restart,
                    ),
                label = "wave",
            )
            listOf(wave, (wave + 0.5f) % 1f).forEach { w ->
                Box(
                    Modifier
                        .size(88.dp)
                        .scale(1f + w * PULSE_GROW)
                        .alpha((1f - w) * PULSE_ALPHA)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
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
                modifier = Modifier.size(if (listening) 32.dp else 40.dp),
            )
        }
    }
}

private const val PULSE_GROW = 0.55f
private const val PULSE_ALPHA = 0.28f
private const val PULSE_MILLIS = 1600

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
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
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

/** The four things to ask, as two calm rows of equal tiles. */
@Composable
private fun QuickActions(
    actions: AskActions,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            ActionTile(BubbleIcons.Info, R.string.ask_action_explain) {
                actions.onQuickAction(ScreenAction.Explain)
            }
            ActionTile(BubbleIcons.Translate, R.string.ask_action_translate) {
                actions.onQuickAction(ScreenAction.Translate)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            ActionTile(BubbleIcons.Shield, R.string.ask_action_scam) {
                actions.onQuickAction(ScreenAction.ScamCheck)
            }
            ActionTile(BubbleIcons.Sparkle, R.string.ask_action_do, onClick = actions.onDoThisForMe)
        }
    }
}

@Composable
private fun RowScope.ActionTile(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.secondaryContainer)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
            color = colors.onSecondaryContainer,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun Thinking(state: AskUiState) =
    Layout(
        body = {
            val words =
                when (state.action) {
                    ScreenAction.ScamCheck -> R.string.ask_thinking_scam
                    ScreenAction.Translate -> R.string.ask_thinking_translate
                    else -> R.string.ask_thinking
                }
            Title(words, Modifier.padding(top = 6.dp), live = true)
            ShimmerLines(Modifier.fillMaxWidth().padding(top = 24.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
            ) {
                Icon(
                    BubbleIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    stringResource(R.string.ask_nothing_kept),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        },
    )

// --- the answer ---

@Composable
private fun Answer(
    state: AskUiState,
    actions: AskActions,
) {
    val answer = state.answer ?: return
    val scam = answer.scam
    if (scam != null) {
        ScamAnswer(state, scam, actions)
        return
    }
    Layout(
        body = {
            // The answer is the hero, with a small listen button beside it.
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    text = answer.text,
                    style = answerStyle(),
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (state.canReplay) SpeakButton(state.speaking, actions, Modifier.padding(start = 8.dp))
            }
            answer.caution?.let { CautionNote(it, Modifier.padding(top = 20.dp)) }
            if (answer.steps.isNotEmpty()) {
                SectionLabel(stringResource(R.string.ask_steps), Modifier.padding(top = 24.dp))
                Steps(answer.steps, Modifier.padding(top = 12.dp))
            }
        },
        footer = {
            if (answer.steps.isNotEmpty()) {
                Button(
                    onClick = actions.onShowMe,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Tonal(BubbleIcons.Mic, R.string.ask_ask_again, actions.onMic)
                if (answer.suggestedGoal !=
                    null
                ) {
                    Tonal(BubbleIcons.Sparkle, R.string.ask_action_do, actions.onDoThisForMe)
                }
            }
        },
    )
}

@Composable
private fun answerStyle() = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, lineHeight = 31.sp)

@Composable
private fun RowScope.Tonal(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
    }
}

/** Play or stop the spoken answer: a small tonal icon button with a 48dp target. */
@Composable
private fun SpeakButton(
    speaking: Boolean,
    actions: AskActions,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = if (speaking) actions.onStopSpeaking else actions.onReplay, modifier = modifier.size(48.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Icon(
                if (speaking) BubbleIcons.Stop else BubbleIcons.Speaker,
                contentDescription = stringResource(if (speaking) R.string.ask_stop_speaking else R.string.ask_replay),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The steps as a vertical stepper: numbered dots joined by a thin line. The last-button step says so in words. */
@Composable
private fun Steps(
    steps: List<GuideStep>,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        steps.forEachIndexed { i, step ->
            val last = i == steps.lastIndex
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) {}) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight()) {
                    val stepLabel = stringResource(R.string.ask_step_number, step.n)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.secondaryContainer)
                                .semantics { contentDescription = stepLabel },
                    ) {
                        Text(
                            step.n.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSecondaryContainer,
                        )
                    }
                    if (!last) {
                        Box(
                            Modifier
                                .padding(vertical = 4.dp)
                                .width(2.dp)
                                .weight(1f)
                                .clip(CircleShape)
                                .background(colors.outlineVariant),
                        )
                    }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp, bottom = if (last) 0.dp else 20.dp)) {
                    Text(
                        step.say,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp),
                    )
                    if (step.finalAction) YouPressChip(Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** "You press this", in amber: the step is the final button, and pressing it is the user's own decision. */
@Composable
private fun YouPressChip(modifier: Modifier = Modifier) {
    val c = toneColors(Tone.Caution)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .clip(CircleShape)
                .background(c.surface)
                .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(BubbleIcons.Touch, contentDescription = null, tint = c.content, modifier = Modifier.size(16.dp))
        Text(
            stringResource(R.string.ask_you_press),
            style = MaterialTheme.typography.labelLarge,
            color = c.content,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** A caution as a light inline amber note: what to watch for, in one or two lines. */
@Composable
private fun CautionNote(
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
    val c = toneColors(Tone.Caution)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.surface)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .semantics(mergeDescendants = true) {},
    ) {
        Icon(BubbleIcons.Warning, contentDescription = null, tint = c.content, modifier = Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = c.content)
            Text(
                caution.say,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

// --- scam check ---

@Composable
private fun ScamAnswer(
    state: AskUiState,
    scam: ScamCheck,
    actions: AskActions,
) = Layout(
    body = {
        Verdict(state, scam, actions)
        if (scam.actions.isNotEmpty()) {
            SectionLabel(stringResource(R.string.ask_scam_what_to_do), Modifier.padding(top = 24.dp))
            Column(Modifier.padding(top = 8.dp)) { scam.actions.forEach { ScamActionRow(it, actions) } }
        }
        if (scam.reasons.isNotEmpty()) {
            ExpandableSection(
                title = stringResource(R.string.ask_scam_why),
                // The reasons matter most when the call is close.
                openByDefault = scam.verdict == ScamVerdict.Suspicious,
                stateOpen = stringResource(R.string.ask_section_shown),
                stateShut = stringResource(R.string.ask_section_hidden),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    scam.reasons.forEach { Reason(it.text) }
                }
            }
        }
    },
    footer = {
        FilledTonalButton(
            onClick = actions.onMic,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(BubbleIcons.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.ask_ask_again), modifier = Modifier.padding(start = 8.dp))
        }
    },
)

/** The verdict first: a large icon and one word on a softly tinted surface, then one plain sentence. */
@Composable
private fun Verdict(
    state: AskUiState,
    scam: ScamCheck,
    actions: AskActions,
) {
    val answer = state.answer ?: return
    val (title, tone, icon) =
        when (scam.verdict) {
            ScamVerdict.LikelyScam -> Triple(R.string.ask_scam_likely, Tone.Danger, BubbleIcons.Shield)
            ScamVerdict.Suspicious -> Triple(R.string.ask_scam_suspicious, Tone.Caution, BubbleIcons.Warning)
            ScamVerdict.NoSigns -> Triple(R.string.ask_scam_no_signs, Tone.Neutral, BubbleIcons.ShieldCheck)
        }
    val note =
        when {
            !scam.available -> stringResource(R.string.ask_scam_first_look)
            scam.verdict == ScamVerdict.NoSigns -> stringResource(R.string.ask_scam_no_signs_note)
            else -> null
        }
    val c = toneColors(tone)
    Column(
        modifier =
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(if (tone == Tone.Neutral) MaterialTheme.colorScheme.secondaryContainer else c.surface)
                .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(c.content.copy(alpha = VERDICT_ICON_TINT)),
            ) { Icon(icon, contentDescription = null, tint = c.content, modifier = Modifier.size(28.dp)) }
            Text(
                stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                color = c.content,
                modifier = Modifier.weight(1f).padding(start = 14.dp).semantics { heading() },
            )
            if (state.canReplay) SpeakButton(state.speaking, actions)
        }
        Text(
            text = answer.text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 27.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 14.dp, end = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, end = 10.dp),
            )
        }
    }
}

private const val VERDICT_ICON_TINT = 0.16f

/** One thing to do: an icon in a soft circle and the words. Rows that open something end in a chevron. */
@Composable
private fun ScamActionRow(
    a: ScamAction,
    actions: AskActions,
) {
    val opens = a.target != null
    val (icon, tone) =
        when (a.kind) {
            ScamActionKind.Call -> BubbleIcons.Phone to Tone.Danger
            ScamActionKind.OpenUrl -> BubbleIcons.OpenLink to Tone.Neutral
            else -> BubbleIcons.Block to Tone.Neutral
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .then(
                    if (opens) Modifier.clickable(role = Role.Button) { actions.onScamAction(a) } else Modifier,
                ).padding(vertical = 6.dp)
                .semantics(mergeDescendants = true) {},
    ) {
        SoftIcon(icon, tone = tone)
        Text(
            a.label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (opens) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        if (opens) {
            Icon(
                BubbleIcons.ChevronEnd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).mirrorInRtl(),
            )
        }
    }
}

@Composable
private fun Reason(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 9.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp),
        )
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
    val icon =
        when (state.problem) {
            AskProblem.Network -> BubbleIcons.CloudOff
            AskProblem.NotHeard, AskProblem.MicUnavailable -> BubbleIcons.Mic
            AskProblem.ConsentNeeded, AskProblem.SignedOut -> BubbleIcons.Lock
            else -> BubbleIcons.Warning
        }
    val retryable = state.problem !in setOf(AskProblem.ConsentNeeded, AskProblem.SignedOut)
    val speakAgain = state.problem == AskProblem.NotHeard || state.problem == AskProblem.MicUnavailable
    Layout(
        body = {
            SoftIcon(icon, tone = Tone.Caution, size = 56.dp, modifier = Modifier.padding(top = 6.dp))
            Text(
                stringResource(words),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal),
                modifier =
                    Modifier.padding(top = 16.dp).semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            if (speakAgain) QuickActions(actions, Modifier.padding(top = 20.dp))
        },
        footer = {
            if (retryable) {
                Button(
                    onClick = if (speakAgain) actions.onMic else actions.onRetry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = CircleShape,
                ) { Text(stringResource(R.string.ask_try_again), style = MaterialTheme.typography.titleMedium) }
                TextButton(
                    onClick = actions.onClose,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.ask_close)) }
            } else {
                FilledTonalButton(
                    onClick = actions.onClose,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = CircleShape,
                ) { Text(stringResource(R.string.ask_close)) }
            }
        },
    )
}

@Composable
private fun Notice(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes body: Int,
    onClose: () -> Unit,
) = Layout(
    body = {
        SoftIcon(icon, size = 56.dp, modifier = Modifier.padding(top = 6.dp))
        Title(title, Modifier.padding(top = 16.dp))
        Text(
            stringResource(body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    },
    footer = {
        FilledTonalButton(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = CircleShape,
        ) { Text(stringResource(R.string.ask_close)) }
    },
)

// --- do this for me ---

@Composable
private fun Handoff(
    state: AskUiState,
    actions: AskActions,
) = Layout(
    body = {
        Title(R.string.ask_handoff_title, Modifier.padding(top = 6.dp))
        OutlinedTextField(
            value = state.goalDraft,
            onValueChange = actions.onGoalChanged,
            label = { Text(stringResource(R.string.ask_handoff_label)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
            minLines = 2,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        )
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 20.dp)) {
            SoftIcon(BubbleIcons.Eye, size = 36.dp)
            Text(
                stringResource(R.string.ask_handoff_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
    },
    footer = {
        Button(
            onClick = actions.onGoalConfirmed,
            enabled = state.goalDraft.trim().length >= AskViewModel.MIN_GOAL && !state.sendingGoal,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = CircleShape,
        ) { Text(stringResource(R.string.ask_handoff_start), style = MaterialTheme.typography.titleMedium) }
        TextButton(
            onClick = actions.onGoalBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.ask_handoff_back)) }
    },
)

/** The bubble's own colours: a high-contrast ink disc with Pambi's mark, the same on any app. */
internal object BubbleColors {
    val Disc = PambiPalette.Ink
    val Rim = PambiPalette.Bone
    val Accent = PambiPalette.Signal
}
