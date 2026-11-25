package com.pambilabs.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/*
 * The Pambi logo (chosen 26 Nov 2026, same as pambilabs.com/brand): a heavy, round, lowercase "pambi" drawn in single
 * strokes, with an orange dot on the i. The symbol is its "p" and the dot.
 *
 * Drawn on a Canvas from the same geometry as the website's SVG, in its units: 11-unit strokes with round ends, bowls of
 * radius 14.5. The wordmark's box is x 4..220, y 30..120.
 */

private const val WORD_LEFT = 4f
private const val WORD_TOP = 30f
private const val WORD_WIDTH = 216f
private const val WORD_HEIGHT = 90f
private const val STROKE = 11f
private const val BOWL = 14.5f
private const val ARCH = 10.5f
private const val DOT = 7.2f
private const val HALF_TURN = 180f

/**
 * The wordmark. [color] is the letters (ink on light, bone on dark; by default the theme's text colour); the dot is
 * always the brand orange. Read by TalkBack as "Pambi".
 */
@Composable
fun PambiWordmark(
    height: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = "Pambi",
) {
    val described =
        if (contentDescription !=
            null
        ) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier
        }
    Canvas(modifier.height(height).width(height * (WORD_WIDTH / WORD_HEIGHT)).then(described)) {
        val k = size.height / WORD_HEIGHT

        fun o(
            x: Float,
            y: Float,
        ) = Offset((x - WORD_LEFT) * k, (y - WORD_TOP) * k)
        val stroke = STROKE * k
        line(o(11.5f, 65.5f), o(11.5f, 112.5f), color, stroke) // p
        ring(o(26f, 80f), BOWL * k, color, stroke)
        ring(o(73f, 80f), BOWL * k, color, stroke) // a
        line(o(87.5f, 65.5f), o(87.5f, 94.5f), color, stroke)
        line(o(105.5f, 65.5f), o(105.5f, 94.5f), color, stroke) // m
        arch(o(116f, 76f), ARCH * k, color, stroke)
        line(o(126.5f, 76f), o(126.5f, 94.5f), color, stroke)
        arch(o(137f, 76f), ARCH * k, color, stroke)
        line(o(147.5f, 76f), o(147.5f, 94.5f), color, stroke)
        line(o(165.5f, 37.5f), o(165.5f, 94.5f), color, stroke) // b
        ring(o(180f, 80f), BOWL * k, color, stroke)
        line(o(212.5f, 65.5f), o(212.5f, 94.5f), color, stroke) // i
        drawCircle(PambiPalette.Signal, DOT * k, o(212.5f, 46f))
    }
}

/**
 * Pambi's round mark: the logo's "p" and dot in a circle. Ink circle on the light theme, bone on the dark one, so it
 * always stands out from the page. Decorative: the message beside it says who is talking.
 */
@Composable
fun PambiMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val disc = MaterialTheme.colorScheme.onSurface
    val letter = MaterialTheme.colorScheme.surface
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 100f
        drawCircle(disc, 50f * k, Offset(50f * k, 50f * k))
        // The "p" in its own units, placed and scaled as on the website's avatar: translate(29, -6) scale(0.8).
        val s = 0.8f * k

        fun o(
            x: Float,
            y: Float,
        ) = Offset((29f + x * 0.8f) * k, (-6f + y * 0.8f) * k)
        val stroke = 12f * s
        line(o(5.5f, 65.5f), o(5.5f, 112.5f), letter, stroke)
        ring(o(20f, 80f), BOWL * s, letter, stroke)
        drawCircle(PambiPalette.Signal, 7.8f * s, o(48.5f, 56f))
    }
}

private fun DrawScope.line(
    from: Offset,
    to: Offset,
    color: Color,
    width: Float,
) = drawLine(color, from, to, strokeWidth = width, cap = StrokeCap.Round)

private fun DrawScope.ring(
    center: Offset,
    radius: Float,
    color: Color,
    width: Float,
) = drawCircle(color, radius, center, style = Stroke(width))

/** The top half of a circle, as in the arches of the "m". */
private fun DrawScope.arch(
    center: Offset,
    radius: Float,
    color: Color,
    width: Float,
) = drawArc(
    color = color,
    startAngle = HALF_TURN,
    sweepAngle = HALF_TURN,
    useCenter = false,
    topLeft = Offset(center.x - radius, center.y - radius),
    size = Size(radius * 2, radius * 2),
    style = Stroke(width, cap = StrokeCap.Round),
)
