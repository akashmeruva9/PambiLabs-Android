package com.pambilabs.feature.bubble.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import com.pambilabs.feature.bubble.ui.MOTION_SHORT

/** What a tap on the bubble offers while the screen is not shared. */
enum class BubbleOption {
    /** A task in the app waits for the user's OK: open it there. Only when there is one; always first. */
    NeedsYou,

    /** Share the screen and talk about it (what a tap did before). */
    HelpOnScreen,

    /** Share the screen and ask at once whether it is a scam. */
    ScamCheck,

    /** Open the app's chat with the microphone ready. */
    TalkToPambi,
    ;

    companion object {
        /** The options, in order: "Needs your OK" first and only when a task waits. */
        fun shown(needsYou: Boolean): List<BubbleOption> =
            listOfNotNull(NeedsYou.takeIf { needsYou }, HelpOnScreen, ScamCheck, TalkToPambi)
    }
}

@androidx.annotation.StringRes
fun BubbleOption.label(): Int =
    when (this) {
        BubbleOption.NeedsYou -> R.string.bubble_option_needs_you
        BubbleOption.HelpOnScreen -> R.string.bubble_option_help
        BubbleOption.ScamCheck -> R.string.ask_action_scam
        BubbleOption.TalkToPambi -> R.string.bubble_option_talk
    }

private fun BubbleOption.icon(): ImageVector =
    when (this) {
        BubbleOption.NeedsYou -> BubbleIcons.ShieldCheck
        BubbleOption.HelpOnScreen -> BubbleIcons.Touch
        BubbleOption.ScamCheck -> BubbleIcons.Shield
        BubbleOption.TalkToPambi -> BubbleIcons.Mic
    }

/**
 * The bubble's options, beside it: 2–4 large solid buttons, an icon and a short label each. Pambi says nothing when
 * they open; TalkBack reads each one. They come in with a short fade (instant with "Remove animations", which sets
 * the animation scale Compose follows).
 */
@Composable
fun BubbleOptions(
    options: List<BubbleOption>,
    onPick: (BubbleOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        options.forEachIndexed { i, option ->
            val shown = remember { Animatable(0f) }
            LaunchedEffect(Unit) { shown.animateTo(1f, tween(MOTION_SHORT, delayMillis = i * STAGGER_MILLIS)) }
            BigOption(
                icon = option.icon(),
                label = stringResource(option.label()),
                accent = option == BubbleOption.NeedsYou,
                onClick = { onPick(option) },
                modifier = Modifier.graphicsLayer { alpha = shown.value },
            )
        }
    }
}

private const val STAGGER_MILLIS = 40

/** One large, solid option: an icon in a soft circle and a short label. At least 56dp tall. */
@Composable
fun BigOption(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = if (accent) scheme.primary else scheme.surfaceContainerHigh,
        contentColor = if (accent) scheme.onPrimary else scheme.onSurface,
        shadowElevation = 8.dp,
        modifier =
            modifier
                .widthIn(min = OPTION_MIN_WIDTH.dp, max = OPTION_MAX_WIDTH.dp)
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (accent) scheme.onPrimary.copy(alpha = 0.18f) else scheme.secondaryContainer),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (accent) scheme.onPrimary else scheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

private const val OPTION_MIN_WIDTH = 200
private const val OPTION_MAX_WIDTH = 300
