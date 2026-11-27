package com.pambilabs.feature.bubble.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.feature.bubble.capture.PxRect
import androidx.compose.ui.graphics.toArgb as composeArgb

/** Where the arrow sits: above the target pointing down, or below it pointing up, whichever has more room. */
internal enum class ArrowSide { Above, Below }

internal fun arrowSideFor(
    target: PxRect,
    height: Int,
): ArrowSide = if (target.centerY > height / 2) ArrowSide.Above else ArrowSide.Below

/**
 * Marks the target over the user's own app: a ring around it and an arrow pointing at it. It never fills the target
 * itself, and its window is not touchable (and at most 0.8 opaque), so the user's tap goes straight through to the
 * real button. The ring is decorative for TalkBack; the step is announced in words instead.
 */
@SuppressLint("ViewConstructor")
internal class GuideLayerView(
    context: Context,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val ring =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3 * density
            color = PambiPalette.Signal.composeArgb()
        }
    private val halo =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7 * density
            color = android.graphics.Color.WHITE
        }

    /** A soft glow: a few wide, faint strokes of the accent, widest and faintest outside. */
    private val glows =
        GLOW_LAYERS.map { (widthDp, alpha) ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = widthDp * density
                color = PambiPalette.Signal.composeArgb()
                this.alpha = alpha
            }
        }
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Signal.composeArgb() }
    private val arrowEdge =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3 * density
            color = android.graphics.Color.WHITE
            strokeJoin = Paint.Join.ROUND
        }

    // Reused on every draw.
    private val box = RectF()
    private val arrowPath = Path()

    /** The target in this view's pixels, or null to draw nothing. */
    var target: PxRect? = null
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val t = target ?: return
        val pad = PAD_DP * density
        val r = box.apply { set(t.left - pad, t.top - pad, t.right + pad, t.bottom + pad) }
        val corner = CORNER_DP * density
        glows.forEach { canvas.drawRoundRect(r, corner, corner, it) }
        canvas.drawRoundRect(r, corner, corner, halo)
        canvas.drawRoundRect(r, corner, corner, ring)
        drawArrow(canvas, r, arrowSideFor(t, height))
    }

    private fun drawArrow(
        canvas: Canvas,
        r: RectF,
        side: ArrowSide,
    ) {
        val cx = r.centerX()
        val gap = GAP_DP * density
        val len = ARROW_DP * density
        val half = ARROW_HALF_DP * density
        val shaft = SHAFT_HALF_DP * density
        val path = arrowPath.apply { reset() }
        if (side == ArrowSide.Above) {
            val tip = r.top - gap
            val head = tip - half * 1.4f
            path.moveTo(cx, tip)
            path.lineTo(cx - half, head)
            path.lineTo(cx - shaft, head)
            path.lineTo(cx - shaft, tip - len)
            path.lineTo(cx + shaft, tip - len)
            path.lineTo(cx + shaft, head)
            path.lineTo(cx + half, head)
        } else {
            val tip = r.bottom + gap
            val head = tip + half * 1.4f
            path.moveTo(cx, tip)
            path.lineTo(cx - half, head)
            path.lineTo(cx - shaft, head)
            path.lineTo(cx - shaft, tip + len)
            path.lineTo(cx + shaft, tip + len)
            path.lineTo(cx + shaft, head)
            path.lineTo(cx + half, head)
        }
        path.close()
        canvas.drawPath(path, arrowEdge)
        canvas.drawPath(path, arrow)
    }

    private companion object {
        const val PAD_DP = 8f
        const val CORNER_DP = 16f
        const val GAP_DP = 18f
        const val ARROW_DP = 48f
        const val ARROW_HALF_DP = 14f
        const val SHAFT_HALF_DP = 5f
        val GLOW_LAYERS = listOf(30f to 18, 20f to 30, 12f to 54)
    }
}

/**
 * The small touchable pill that goes with the guide: the step in words and its buttons (Stop, and Next, Done or
 * Look again). Plain Views, high contrast, big type, every button at least 48dp.
 */
@SuppressLint("ViewConstructor")
internal class GuidePillView(
    context: Context,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density

    /** "Step 1 of 2", small and muted above the spoken words. */
    val counter: TextView
    val text: TextView
    val secondary: Button
    val primary: Button

    /** A touch outside the pill (its window watches for them): close a menu, keep the bubble. */
    var onOutsideTouch: (() -> Unit)? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch?.invoke()
            return false
        }
        return super.dispatchTouchEvent(event)
    }

    init {
        orientation = VERTICAL
        val pad = (18 * density).toInt()
        setPadding(pad, (16 * density).toInt(), (12 * density).toInt(), (12 * density).toInt())
        background =
            GradientDrawable().apply {
                cornerRadius = 28 * density
                setColor(PambiPalette.Ink.composeArgb())
            }
        elevation = 8 * density
        counter =
            TextView(context).apply {
                setTextColor(PambiPalette.Stone.composeArgb())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, COUNTER_SP)
                // The whole step is announced in one sentence instead.
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                compoundDrawablePadding = (8 * density).toInt()
                setCompoundDrawablesRelative(dot(), null, null, null)
                gravity = Gravity.CENTER_VERTICAL
            }
        addView(
            counter,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (6 * density).toInt()
            },
        )
        text =
            TextView(context).apply {
                setTextColor(PambiPalette.Bone.composeArgb())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
                setLineSpacing(0f, LINE_SPACING)
                maxLines = MAX_LINES
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }
        addView(
            text,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * density).toInt()
                marginEnd = (6 * density).toInt()
            },
        )
        val row =
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.END
            }
        secondary = pillButton(filled = false)
        primary = pillButton(filled = true)
        val gap = (4 * density).toInt()
        row.addView(
            secondary,
            LayoutParams(LayoutParams.WRAP_CONTENT, (BUTTON_DP * density).toInt()).apply {
                marginEnd =
                    gap
            },
        )
        row.addView(primary, LayoutParams(LayoutParams.WRAP_CONTENT, (BUTTON_DP * density).toInt()))
        addView(
            row,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin =
                    (10 * density).toInt()
            },
        )
    }

    /** The small accent dot before the counter: Pambi is pointing at something live. */
    private fun dot(): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(PambiPalette.Signal.composeArgb())
            val d = (DOT_DP * density).toInt()
            setSize(d, d)
            setBounds(0, 0, d, d)
        }

    private fun pillButton(filled: Boolean): Button =
        Button(context, null, 0, 0).apply {
            isAllCaps = false
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, BUTTON_TEXT_SP)
            minWidth = (BUTTON_MIN_WIDTH_DP * density).toInt()
            minimumWidth = (BUTTON_MIN_WIDTH_DP * density).toInt()
            minHeight = (BUTTON_DP * density).toInt()
            minimumHeight = (BUTTON_DP * density).toInt()
            val hp = (20 * density).toInt()
            setPadding(hp, 0, hp, 0)
            background =
                GradientDrawable().apply {
                    cornerRadius = BUTTON_DP * density / 2
                    // Stop is a quiet text button; the way forward is the one filled button.
                    setColor(if (filled) PambiPalette.Signal.composeArgb() else android.graphics.Color.TRANSPARENT)
                }
            setTextColor(if (filled) PambiPalette.Ink.composeArgb() else PambiPalette.Stone.composeArgb())
        }

    private companion object {
        const val TEXT_SP = 18f
        const val COUNTER_SP = 13f
        const val LINE_SPACING = 1.1f
        const val DOT_DP = 8f
        const val BUTTON_TEXT_SP = 16f
        const val BUTTON_DP = 48f
        const val BUTTON_MIN_WIDTH_DP = 88f
        const val MAX_LINES = 4
    }
}
