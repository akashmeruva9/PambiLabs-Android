package com.pambilabs.feature.bubble.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What a colour means on the bubble's screens. Orange stays the accent for the one primary action; these tones
 * carry meaning only: red for danger, amber for "check this", green for safe or done, neutral for the rest.
 */
internal enum class Tone { Danger, Caution, Safe, Neutral }

/** A tone's readable content colour (≥ 4.5:1 on its own tinted surface) and that soft surface. */
internal data class ToneColors(
    val content: Color,
    val surface: Color,
)

@Composable
internal fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
internal fun toneColors(tone: Tone): ToneColors {
    val dark = isDarkSurface()
    val content =
        when (tone) {
            Tone.Danger -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
            Tone.Caution -> if (dark) Color(0xFFF2B84B) else Color(0xFF7A4A00)
            Tone.Safe -> if (dark) Color(0xFF5BD08F) else Color(0xFF1E6B40)
            Tone.Neutral -> MaterialTheme.colorScheme.onSurface
        }
    val surface =
        when {
            tone == Tone.Neutral -> MaterialTheme.colorScheme.secondaryContainer

            dark -> content.copy(alpha = TINT_DARK)

            // On light surfaces a brighter base keeps the tint warm instead of muddy.
            tone == Tone.Danger -> Color(0xFFE5484D).copy(alpha = TINT_LIGHT)

            tone == Tone.Caution -> Color(0xFFF5A800).copy(alpha = TINT_LIGHT_AMBER)

            else -> Color(0xFF2E9E5B).copy(alpha = TINT_LIGHT)
        }
    // Solid, never see-through: the overlay sits over another app, so a tint is mixed onto the card's own colour.
    return ToneColors(content, surface.compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh))
}

private const val TINT_DARK = 0.12f
private const val TINT_LIGHT = 0.12f
private const val TINT_LIGHT_AMBER = 0.16f

/** An icon inside a soft tinted circle, for leading elements. Decorative: the row next to it says what it is. */
@Composable
internal fun SoftIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    size: Dp = 40.dp,
    tint: Color? = null,
) {
    val c = toneColors(tone)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(c.surface),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint ?: if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurfaceVariant else c.content,
            modifier = Modifier.size(size * ICON_RATIO),
        )
    }
}

private const val ICON_RATIO = 0.5f

/** A sentence-case section label in a muted colour. A heading for TalkBack. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * A row that opens and shuts the part under it ("Why we think so"). The whole row is the 48dp target; TalkBack
 * hears whether it is open.
 */
@Composable
internal fun ExpandableSection(
    title: String,
    openByDefault: Boolean,
    stateOpen: String,
    stateShut: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(openByDefault) }
    val turn by animateFloatAsState(if (open) HALF_TURN else 0f, tween(MOTION_SHORT), label = "chevron")
    Column(modifier.fillMaxWidth().animateContentSize(tween(MOTION_MEDIUM))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { open = !open }
                    .semantics {
                        heading()
                        stateDescription = if (open) stateOpen else stateShut
                    },
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                BubbleIcons.ChevronDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp).rotate(turn),
            )
        }
        if (open) content()
    }
}

private const val HALF_TURN = 180f

/** Material 3 motion, kept at or under 300ms. Compose scales these with the system's animation setting. */
internal const val MOTION_SHORT = 150
internal const val MOTION_MEDIUM = 250

/** Placeholder lines with a soft moving sheen, shown while the answer is on its way instead of a bare spinner. */
@Composable
internal fun ShimmerLines(
    modifier: Modifier = Modifier,
    lines: Int = 3,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val sheen = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkSurface()) 0.10f else 0.06f)
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(SHIMMER_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "x",
    )
    Column(modifier) {
        repeat(lines) { i ->
            Box(
                Modifier
                    .padding(top = if (i == 0) 0.dp else 12.dp)
                    .fillMaxWidth(if (i == lines - 1) LAST_LINE else 1f)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(base)
                    .drawWithCache {
                        val w = size.width
                        val brush =
                            Brush.linearGradient(
                                listOf(Color.Transparent, sheen, Color.Transparent),
                                start = Offset(w * x - w * 0.4f, 0f),
                                end = Offset(w * x, 0f),
                            )
                        onDrawBehind { drawRect(brush) }
                    },
            )
        }
    }
}

private const val SHIMMER_MILLIS = 1400
private const val LAST_LINE = 0.6f
