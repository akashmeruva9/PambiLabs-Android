package com.pambilabs.feature.bubble.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.sp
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
        BubbleOption.ScamCheck -> R.string.bubble_option_scam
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
 * The bubble's options, beside it: 2–4 small solid pills of one width, an icon and a short label each, lined up
 * against the bubble's side ([towardsEnd] when the bubble is on the right edge). Pambi says nothing when they open;
 * TalkBack reads each one. They come in with a short fade (instant with "Remove animations", which sets the
 * animation scale Compose follows).
 *
 * The pills look 36dp tall with 6dp between them; each still takes touches over 48dp, because Compose widens a
 * small clickable's touch area to the minimum target size. The 6dp margin keeps that area inside the window.
 */
@Composable
fun BubbleOptions(
    options: List<BubbleOption>,
    onPick: (BubbleOption) -> Unit,
    modifier: Modifier = Modifier,
    towardsEnd: Boolean = true,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(OPTION_GAP.dp),
        horizontalAlignment = if (towardsEnd) Alignment.End else Alignment.Start,
        modifier = modifier.padding(OPTION_GAP.dp).width(IntrinsicSize.Max),
    ) {
        options.forEachIndexed { i, option ->
            val shown = remember { Animatable(0f) }
            LaunchedEffect(Unit) { shown.animateTo(1f, tween(MOTION_SHORT, delayMillis = i * STAGGER_MILLIS)) }
            BigOption(
                icon = option.icon(),
                label = stringResource(option.label()),
                accent = option == BubbleOption.NeedsYou,
                onClick = { onPick(option) },
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = shown.value },
            )
        }
    }
}

private const val STAGGER_MILLIS = 40
private const val OPTION_GAP = 6

/**
 * One small solid option pill: an 18dp icon and a 14sp label, 36dp tall to the eye. Its touch area is 48dp: Compose
 * widens a small clickable's touch area to the minimum target size, so leave about 6dp free around it.
 */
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
        shape = CircleShape,
        color = if (accent) scheme.primary else scheme.surfaceContainerHigh,
        contentColor = if (accent) scheme.onPrimary else scheme.onSurface,
        shadowElevation = 4.dp,
        modifier =
            modifier
                .widthIn(max = OPTION_MAX_WIDTH.dp)
                .heightIn(min = OPTION_HEIGHT.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (accent) scheme.onPrimary else scheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                maxLines = 2,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

private const val OPTION_HEIGHT = 36
private const val OPTION_MAX_WIDTH = 240
