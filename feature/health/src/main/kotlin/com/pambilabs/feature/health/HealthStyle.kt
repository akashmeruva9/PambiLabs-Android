package com.pambilabs.feature.health

import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

// Shared styling for the health screens. It lives here, not in core/designsystem, so the health polish stays in
// this module. The bar: one hero per screen, colour only where it means something, whitespace over borders.

/** What a colour means on a health screen. */
internal enum class Tone { Neutral, Accent, Check, Done, Danger }

/** The ink and the soft background for one [Tone], checked for 4.5:1 text contrast on both themes' canvases. */
@Immutable
internal data class ToneColors(
    val content: Color,
    val container: Color,
)

@Composable
internal fun toneColors(tone: Tone): ToneColors {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < HALF
    val ink =
        when (tone) {
            Tone.Neutral -> colors.onSurfaceVariant

            Tone.Accent -> colors.primary

            // Amber: 5.6:1 on bone (light), 10:1 on obsidian (dark).
            Tone.Check -> if (dark) Color(0xFFF2B84B) else Color(0xFF7A4F00)

            // Green: 5.3:1 on bone, 9.8:1 on obsidian.
            Tone.Done -> if (dark) Color(0xFF63D394) else Color(0xFF1B6B3F)

            // Red: 5.9:1 on bone, 7.4:1 on obsidian.
            Tone.Danger -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
        }
    val container =
        when (tone) {
            Tone.Neutral -> colors.surfaceContainerHighest
            else -> ink.copy(alpha = if (dark) TINT_DARK else TINT_LIGHT)
        }
    return ToneColors(ink, container)
}

private const val HALF = 0.5f
private const val TINT_LIGHT = 0.10f
private const val TINT_DARK = 0.14f

/** A section title: sentence case, labelLarge, muted. A heading for TalkBack. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp).semantics { heading() },
    )
}

/** An icon in a soft tinted circle, the leading element of a row. */
@Composable
internal fun SoftIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    size: Dp = 40.dp,
) {
    val c = toneColors(tone)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(c.container),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurface else c.content,
            modifier = Modifier.size(size * ICON_RATIO),
        )
    }
}

private const val ICON_RATIO = 0.5f

/** A small status chip in words, so colour is never the only signal. */
@Composable
internal fun StatusChip(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = toneColors(tone)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .clip(RoundedCornerShape(50))
                .background(c.container)
                .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.content, modifier = Modifier.padding(end = 4.dp).size(14.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.content)
    }
}

/** A quiet note: an icon and muted text on the page, no box. */
@Composable
internal fun QuietNote(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = HealthIcons.Info,
    tone: Tone = Tone.Neutral,
) {
    val c = toneColors(tone)
    Row(verticalAlignment = Alignment.Top, modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Icon(icon, contentDescription = null, tint = c.content, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurfaceVariant else c.content,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

/** One soft group of rows: no border, a tonal surface, dividers only between rows. */
@Composable
internal fun RowGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

@Composable
internal fun RowDivider(startIndent: Dp = 68.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
    )
}

private const val DIVIDER_ALPHA = 0.7f

/**
 * The actions pinned to the bottom of a screen: at most one filled button and one tonal or text button. A soft
 * scrim above it lets scrolling content fade out under it instead of being cut by a line.
 */
@Composable
internal fun BottomActions(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background))),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(background)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            content = content,
        )
    }
}

/** The height of what is pinned at the bottom, so the list can always scroll its last row clear of it. */
@Composable
internal fun rememberPinnedHeight(): MutableState<Dp> = remember { mutableStateOf(0.dp) }

/** Reports this element's height into [into], for [rememberPinnedHeight]. */
internal fun Modifier.reportHeight(
    density: Density,
    into: MutableState<Dp>,
): Modifier = onSizeChanged { into.value = with(density) { it.height.toDp() } }

/** The list's bottom padding: room for the pinned bar, or a calm margin when there is none. */
internal fun bottomRoom(pinned: Dp): Dp = maxOf(pinned + 8.dp, 32.dp)

/** True when the user turned animations off in the phone's settings. */
@Composable
internal fun reduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** A gentle pulse (alpha 1 to 0.45) for live state; still when animations are off. */
@Composable
internal fun pulseAlpha(): Float {
    if (reduceMotion()) return 1f
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse-alpha",
    )
    return alpha
}

private const val PULSE_LOW = 0.45f
private const val PULSE_MS = 900

/** A loading placeholder bar with a soft moving sheen, instead of a bare spinner. */
@Composable
internal fun ShimmerBar(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
) {
    val base = MaterialTheme.colorScheme.onSurface.copy(alpha = SHIMMER_BASE)
    val sheen = MaterialTheme.colorScheme.onSurface.copy(alpha = SHIMMER_PEAK)
    val still = reduceMotion()
    val progress =
        if (still) {
            0f
        } else {
            val transition = rememberInfiniteTransition(label = "shimmer")
            val p by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing)),
                label = "shimmer-x",
            )
            p
        }
    Box(
        modifier
            .heightIn(min = height)
            .height(height)
            .clip(RoundedCornerShape(50))
            .drawBehind {
                drawRect(base)
                if (!still) {
                    val x = size.width * (progress * 2f - 0.5f)
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, sheen, Color.Transparent),
                            startX = x - size.width / 2f,
                            endX = x + size.width / 2f,
                        ),
                        topLeft = Offset.Zero,
                    )
                }
            },
    )
}

private const val SHIMMER_BASE = 0.07f
private const val SHIMMER_PEAK = 0.10f
private const val SHIMMER_MS = 1_400

/** "8:00 AM" or "08:00", following the phone's 12/24-hour setting. */
@Composable
internal fun rememberClockFormatter(): DateTimeFormatter {
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    return remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a") }
}
