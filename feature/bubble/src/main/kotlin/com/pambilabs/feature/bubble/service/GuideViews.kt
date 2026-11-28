package com.pambilabs.feature.bubble.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.PathParser
import androidx.core.graphics.withTranslation
import com.pambilabs.core.data.screen.GuideGesture
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.feature.bubble.capture.PxRect
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.graphics.toArgb as composeArgb

/** Where the hand sits: below the target pointing up, or above it pointing down when there is no room below. */
internal enum class HandSide { Below, Above }

internal fun handSideFor(
    target: PxRect,
    height: Int,
    room: Int,
): HandSide = if (height - target.bottom >= room) HandSide.Below else HandSide.Above

/** What the guide draws for one step. */
internal data class GuideMark(
    /** The target in this view's pixels, or null (a scroll step, or the model was not sure where). */
    val target: PxRect?,
    val gesture: GuideGesture,
    /** The step in the user's words, in the label beside the pointer. */
    val label: String,
    /** The step is a final button: an amber "You press this" in the label; Pambi never goes past it. */
    val finalAction: Boolean,
    /** The words of that amber chip, in the user's language. */
    val youPress: String,
)

/**
 * Points at the target over the user's own app, the way a person beside them would: a hand that taps at the
 * button (or an outline round the field to type in, or an arrow that shows which way to scroll), a soft glow, and a
 * short label with the step in the user's language.
 *
 * Its window is not touchable (and at most 0.8 opaque), so the user's own tap goes straight through to the real
 * button: Pambi never taps for them. Motions are short (each under 300 ms) and stop when the phone's "Remove
 * animations" is on. Decorative for TalkBack; the step is announced in words instead.
 */
@SuppressLint("ViewConstructor")
internal class GuideLayerView(
    context: Context,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val accent = PambiPalette.Signal.composeArgb()
    private val ring =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3 * density
            color = accent
        }
    private val halo =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7 * density
            color = Color.WHITE
        }

    /** A soft glow: a few wide, faint strokes of the accent, widest and faintest outside. */
    private val glows =
        GLOW_LAYERS.map { (widthDp, alpha) ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = widthDp * density
                color = accent
                this.alpha = alpha
            }
        }
    private val glowAlphas = GLOW_LAYERS.map { it.second }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val edge =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3 * density
            color = Color.WHITE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
    private val ripple =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3 * density
            color = accent
        }
    private val caret =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 3 * density
            color = accent
            strokeCap = Paint.Cap.ROUND
        }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Ink.composeArgb() }
    private val chip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AMBER }
    private val labelText =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Bone.composeArgb()
            textSize = LABEL_SP * resources.displayMetrics.scaledDensity
        }
    private val chipText =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Ink.composeArgb()
            textSize = CHIP_SP * resources.displayMetrics.scaledDensity
            isFakeBoldText = true
        }

    /** The hand, from Material's "touch_app" (24 × 24, fingertip near the top). */
    private val hand: Path = PathParser.createPathFromPathData(HAND_PATH)

    // Reused on every draw.
    private val box = RectF()
    private val tmp = RectF()
    private val arrowPath = Path()
    private val matrix = Matrix()
    private val drawnHand = Path()

    /** The step to draw, or null to draw nothing. */
    var mark: GuideMark? = null
        set(value) {
            field = value
            layout = null
            updateMotion()
            invalidate()
        }

    /** Kept for screenshots and callers that only have a ring to show. */
    var target: PxRect?
        get() = mark?.target
        set(value) {
            mark = mark?.copy(target = value) ?: value?.let { GuideMark(it, GuideGesture.Tap, "", false, "") }
        }

    /** 0..1 through one motion cycle; frozen at rest when animations are off. */
    private var t = REST
    private var motion: ValueAnimator? = null
    private var layout: StaticLayout? = null

    /** Where the label was drawn, so the screen watcher can ignore it. */
    private val labelBounds = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Pambi's own drawings in this view's pixels, so watching the screen does not count them as a change. */
    fun decorations(): List<PxRect> {
        val m = mark ?: return emptyList()
        val out = mutableListOf<PxRect>()
        val reach = (HAND_DP + GLOW_PAD_DP + GAP_DP) * density
        m.target?.let { r ->
            out +=
                PxRect(
                    (r.left - reach).toInt(),
                    (r.top - reach).toInt(),
                    (r.right + reach).toInt(),
                    (r.bottom + reach).toInt(),
                )
        }
        if (m.target == null && m.gesture.isScroll()) {
            val (cx, cy) = scrollCentre()
            val half = (SCROLL_DP + GLOW_PAD_DP) * density
            out += PxRect((cx - half).toInt(), (cy - half * 2).toInt(), (cx + half).toInt(), (cy + half * 2).toInt())
        }
        if (!labelBounds.isEmpty) {
            out +=
                PxRect(
                    labelBounds.left.toInt(),
                    labelBounds.top.toInt(),
                    labelBounds.right.toInt(),
                    labelBounds.bottom.toInt(),
                )
        }
        return out
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateMotion()
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        motion = null
        super.onDetachedFromWindow()
    }

    private fun updateMotion() {
        motion?.cancel()
        motion = null
        val m = mark
        if (m == null || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
            t = REST
            return
        }
        motion =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = CYCLE_MILLIS
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    t = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onDraw(canvas: Canvas) {
        val m = mark ?: return
        labelBounds.setEmpty()
        val r = m.target
        if (r != null) {
            val side = handSideFor(r, height, handRoom())
            val pad = PAD_DP * density
            box.set(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad)
            val corner = (if (m.gesture == GuideGesture.Type) FIELD_CORNER_DP else CORNER_DP) * density
            drawGlow(canvas, box, corner)
            canvas.drawRoundRect(box, corner, corner, halo)
            canvas.drawRoundRect(box, corner, corner, ring)
            when (m.gesture) {
                GuideGesture.Type -> {
                    drawCaret(canvas, box)
                }

                GuideGesture.Look -> {
                    Unit
                }

                GuideGesture.ScrollUp, GuideGesture.ScrollDown -> {
                    drawScroll(
                        canvas,
                        m.gesture,
                        box.centerX(),
                        box.centerY(),
                    )
                }

                GuideGesture.Tap -> {
                    drawHand(canvas, box, side)
                }
            }
            drawLabel(canvas, m, anchor = box, handSide = side)
        } else if (m.gesture.isScroll()) {
            val (cx, cy) = scrollCentre()
            drawScroll(canvas, m.gesture, cx, cy)
            tmp.set(cx, cy - SCROLL_DP * density * 2, cx, cy + SCROLL_DP * density * 2)
            drawLabel(canvas, m, anchor = tmp, handSide = HandSide.Below)
        }
    }

    private fun handRoom(): Int = ((HAND_DP + GAP_DP + LABEL_ROOM_DP) * density).toInt()

    private fun scrollCentre(): Pair<Float, Float> = width * SCROLL_X to height / 2f

    /** The glow breathes once per cycle. */
    private fun drawGlow(
        canvas: Canvas,
        r: RectF,
        corner: Float,
    ) {
        val breath = if (motion == null) 1f else GLOW_MIN + (1f - GLOW_MIN) * (0.5f + 0.5f * sin(t * 2 * PI).toFloat())
        glows.forEachIndexed { i, p ->
            p.alpha = (glowAlphas[i] * breath).toInt()
            canvas.drawRoundRect(r, corner, corner, p)
        }
    }

    /**
     * The hand taps the target: it moves in (250 ms), lifts off (250 ms) with a ring spreading from the fingertip,
     * then rests.
     */
    private fun drawHand(
        canvas: Canvas,
        r: RectF,
        side: HandSide,
    ) {
        val press =
            when {
                motion == null -> 0f
                t < PRESS_END -> t / PRESS_END
                t < LIFT_END -> 1f - (t - PRESS_END) / (LIFT_END - PRESS_END)
                else -> 0f
            }
        val gap = GAP_DP * density * (1f - press)
        val size = HAND_DP * density
        val k = size / HAND_UNITS
        val tipX = r.centerX()
        val tipY = if (side == HandSide.Below) r.bottom - INSET_DP * density + gap else r.top + INSET_DP * density - gap
        matrix.reset()
        matrix.setTranslate(-HAND_TIP_X, -HAND_TIP_Y)
        matrix.postScale(k, k)
        if (side == HandSide.Above) matrix.postRotate(180f)
        matrix.postTranslate(tipX, tipY)
        hand.transform(matrix, drawnHand)
        canvas.drawPath(drawnHand, edge)
        canvas.drawPath(drawnHand, fill)
        if (motion != null && t in RIPPLE_START..RIPPLE_END) {
            val f = (t - RIPPLE_START) / (RIPPLE_END - RIPPLE_START)
            ripple.alpha = ((1f - f) * RIPPLE_ALPHA).toInt()
            canvas.drawCircle(
                tipX,
                if (side ==
                    HandSide.Below
                ) {
                    r.bottom - INSET_DP * density
                } else {
                    r.top + INSET_DP * density
                },
                f * RIPPLE_DP * density,
                ripple,
            )
        }
    }

    /** A caret that blinks inside the field, at the start of the line. */
    private fun drawCaret(
        canvas: Canvas,
        r: RectF,
    ) {
        if (motion != null && t > BLINK_ON) return
        val x = r.left + CARET_INSET_DP * density
        val h = minOf(r.height() * CARET_HEIGHT, CARET_MAX_DP * density) / 2f
        canvas.drawLine(x, r.centerY() - h, x, r.centerY() + h, caret)
    }

    /** Three chevrons gliding the way to scroll (down: towards the bottom). */
    private fun drawScroll(
        canvas: Canvas,
        gesture: GuideGesture,
        cx: Float,
        cy: Float,
    ) {
        val dir = if (gesture == GuideGesture.ScrollDown) 1f else -1f
        val glide = if (motion == null) 0f else (if (t < GLIDE_END) t / GLIDE_END else 1f) * SCROLL_GLIDE_DP * density
        val half = SCROLL_DP * density / 2f
        val gap = half * CHEVRON_GAP
        for (i in 0 until CHEVRONS) {
            val y = cy + dir * (i - 1) * gap + dir * glide
            val a = ((CHEVRONS - i).toFloat() / CHEVRONS * 255).toInt()
            arrowPath.reset()
            arrowPath.moveTo(cx - half, y - dir * half / 2)
            arrowPath.lineTo(cx, y + dir * half / 2)
            arrowPath.lineTo(cx + half, y - dir * half / 2)
            edge.strokeWidth = CHEVRON_STROKE_DP * density + 4 * density
            edge.style = Paint.Style.STROKE
            canvas.drawPath(arrowPath, edge)
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = CHEVRON_STROKE_DP * density
            fill.strokeCap = Paint.Cap.ROUND
            fill.strokeJoin = Paint.Join.ROUND
            fill.alpha = a
            canvas.drawPath(arrowPath, fill)
            fill.alpha = 255
            fill.style = Paint.Style.FILL
            edge.strokeWidth = 3 * density
        }
    }

    /** The step in a small dark bubble, on the side away from the hand; the amber chip first on a final button. */
    private fun drawLabel(
        canvas: Canvas,
        m: GuideMark,
        anchor: RectF,
        handSide: HandSide,
    ) {
        if (m.label.isBlank()) return
        val maxW = minOf(LABEL_MAX_DP * density, width - 2 * MARGIN_DP * density).toInt()
        val pad = LABEL_PAD_DP * density
        val text =
            layout ?: StaticLayout.Builder
                .obtain(m.label, 0, m.label.length, labelText, (maxW - 2 * pad).toInt())
                .setMaxLines(LABEL_LINES)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
                .also { layout = it }
        var textW = 0f
        for (i in 0 until text.lineCount) textW = maxOf(textW, text.getLineWidth(i))
        val chipH = if (m.finalAction) CHIP_H_DP * density else 0f
        val chipW = if (m.finalAction) chipText.measureText(m.youPress) + CHIP_PAD_DP * density * 2 else 0f
        val w = maxOf(textW, chipW) + 2 * pad
        val h = text.height + 2 * pad + if (m.finalAction) chipH + CHIP_GAP_DP * density else 0f
        val gap = GAP_DP * density
        // The label goes on the side away from the hand, so the hand never covers it; when both must go above
        // (a button at the very bottom), the label sits above the hand.
        val hand = if (m.gesture == GuideGesture.Tap && m.target != null) (HAND_DP + GAP_DP) * density else 0f
        val aboveHand = if (handSide == HandSide.Above) hand else 0f
        val above = handSide == HandSide.Below
        var top = if (above) anchor.top - gap - h else anchor.bottom + gap
        if (top < MARGIN_DP * density) top = anchor.bottom + gap + (if (handSide == HandSide.Below) hand else 0f)
        if (top + h > height - MARGIN_DP * density) {
            top = maxOf(MARGIN_DP * density, anchor.top - gap - h - aboveHand)
        }
        val left = (anchor.centerX() - w / 2).coerceIn(MARGIN_DP * density, width - MARGIN_DP * density - w)
        labelBounds.set(left, top, left + w, top + h)
        val corner = LABEL_CORNER_DP * density
        canvas.drawRoundRect(labelBounds, corner, corner, bubble)
        var y = top + pad
        if (m.finalAction) {
            tmp.set(left + pad, y, left + pad + chipW, y + chipH)
            canvas.drawRoundRect(tmp, chipH / 2, chipH / 2, chip)
            val baseline = tmp.centerY() - (chipText.descent() + chipText.ascent()) / 2
            canvas.drawText(m.youPress, tmp.left + CHIP_PAD_DP * density, baseline, chipText)
            y += chipH + CHIP_GAP_DP * density
        }
        canvas.withTranslation(left + pad, y) { text.draw(this) }
    }

    private fun GuideGesture.isScroll() = this == GuideGesture.ScrollUp || this == GuideGesture.ScrollDown

    private companion object {
        const val PAD_DP = 8f
        const val CORNER_DP = 16f
        const val FIELD_CORNER_DP = 10f
        const val GAP_DP = 14f
        const val INSET_DP = 6f
        const val HAND_DP = 68f
        const val HAND_UNITS = 24f
        const val HAND_TIP_X = 11.5f
        const val HAND_TIP_Y = 5f
        const val GLOW_PAD_DP = 30f
        const val LABEL_ROOM_DP = 40f
        const val REST = 0.9f
        const val CYCLE_MILLIS = 1_400L
        const val PRESS_END = 0.18f
        const val LIFT_END = 0.36f
        const val RIPPLE_START = 0.18f
        const val RIPPLE_END = 0.4f
        const val RIPPLE_DP = 26f
        const val RIPPLE_ALPHA = 200
        const val GLOW_MIN = 0.45f
        const val BLINK_ON = 0.5f
        const val CARET_INSET_DP = 14f
        const val CARET_HEIGHT = 0.5f
        const val CARET_MAX_DP = 28f
        const val SCROLL_X = 0.82f
        const val SCROLL_DP = 40f
        const val SCROLL_GLIDE_DP = 18f
        const val GLIDE_END = 0.2f
        const val CHEVRONS = 3
        const val CHEVRON_GAP = 0.9f
        const val CHEVRON_STROKE_DP = 6f
        const val LABEL_MAX_DP = 260f
        const val LABEL_PAD_DP = 12f
        const val LABEL_CORNER_DP = 16f
        const val LABEL_SP = 15f
        const val LABEL_LINES = 2
        const val MARGIN_DP = 12f
        const val CHIP_SP = 13f
        const val CHIP_H_DP = 24f
        const val CHIP_PAD_DP = 10f
        const val CHIP_GAP_DP = 8f
        val AMBER = Color.rgb(0xF2, 0xB8, 0x4B)
        val GLOW_LAYERS = listOf(30f to 18, 20f to 30, 12f to 54)
        const val HAND_PATH =
            "M9 11.24V7.5C9 6.12 10.12 5 11.5 5S14 6.12 14 7.5v3.74c1.21-.81 2-2.18 2-3.74C16 5.01 13.99 3 11.5 3S7 " +
                "5.01 7 7.5c0 1.56.79 2.93 2 3.74zm9.84 4.63l-4.54-2.26c-.17-.07-.35-.11-.54-.11H13v-6c0-.83-.67-1.5-" +
                "1.5-1.5S10 6.67 10 7.5v10.74l-3.43-.72c-.08-.01-.15-.03-.24-.03-.31 0-.59.13-.79.33l-.79.8 4.94 " +
                "4.94c.27.27.65.44 1.06.44h6.79c.75 0 1.33-.55 1.44-1.28l.75-5.27c.01-.07.02-.14.02-.2 0-.62-.38-" +
                "1.16-.91-1.38z"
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
