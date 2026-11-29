package com.pambilabs.feature.bubble.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.feature.bubble.R
import kotlin.math.abs
import kotlin.math.hypot
import androidx.compose.ui.graphics.toArgb as composeArgb

/**
 * The floating bubble: Pambi's mark on a solid ink disc with a soft shadow. A plain View (no Compose) to keep the
 * always-on part of the bubble small in memory.
 *
 * The window is [WINDOW_DP] square (the touch target); the disc inside is [DISC_DP]. When idle it docks: the disc
 * slides half past the screen edge and fades to 70%; any touch brings it back.
 *
 * Tap: ask about the screen. Drag: move it (it snaps to the nearer edge; drop it on the "×" to turn it off).
 * Long press: Minimise or Turn off. TalkBack: "Ask Pambi about this screen", with Open, Minimise and Turn off actions.
 */
@SuppressLint("ViewConstructor")
internal class BubbleView(
    context: Context,
    private val listener: Listener,
) : View(context) {
    interface Listener {
        fun onTouchStart()

        fun onTap()

        fun onLongPress()

        fun onDragStart()

        fun onDrag(
            dx: Int,
            dy: Int,
        )

        fun onDragEnd()

        fun onMinimise()

        fun onTurnOff()
    }

    private val density = resources.displayMetrics.density
    private val disc =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Ink.composeArgb()
            setShadowLayer(SHADOW_BLUR_DP * density, 0f, SHADOW_DY_DP * density, SHADOW_COLOR)
        }
    private val hairline =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            color = PambiPalette.Bone.copy(alpha = HAIRLINE_ALPHA).composeArgb()
        }
    private val letter =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Bone.composeArgb()
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Signal.composeArgb() }

    private val liveRing =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = LIVE_RING_DP * density
            color = PambiPalette.Signal.composeArgb()
        }

    /** True while the screen is shared: an accent ring says Pambi can see the screen (when asked). */
    var live: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            describe()
            invalidate()
        }

    /**
     * Something in the app waits for the user's OK (an approval or a review): a badge on the bubble. The bubble only
     * takes the user to the app; the OK itself is given there (rules §1A).
     */
    var needsYou: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            describe()
            invalidate()
        }

    private val badgeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Bone.composeArgb() }

    private fun describe() {
        val base =
            context.getString(
                if (live) R.string.live_bubble_content_description else R.string.bubble_content_description,
            )
        contentDescription =
            if (needsYou) context.getString(R.string.bubble_needs_you_description, base) else base
    }

    /** What Pambi is doing, drawn on the bubble itself; the bubble is the whole interface while sharing. */
    var mood: BubbleMood = BubbleMood.Idle
        set(value) {
            if (field == value) return
            field = value
            val words =
                when (value) {
                    BubbleMood.Listening -> R.string.bubble_state_listening
                    BubbleMood.Thinking -> R.string.bubble_state_thinking
                    BubbleMood.Speaking -> R.string.bubble_state_speaking
                    BubbleMood.Idle -> null
                }
            words?.let { announceForAccessibility(context.getString(it)) }
            animateMood()
            invalidate()
        }

    /** The microphone's loudness, 0..1, while listening. */
    var level: Float = 0f
        set(value) {
            field = value
            if (mood == BubbleMood.Listening) invalidate()
        }

    private var phase = 0f
    private var moodAnim: ValueAnimator? = null
    private val moodPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = PambiPalette.Signal.composeArgb()
        }
    private val wave = android.graphics.Path()

    private fun animateMood() {
        moodAnim?.cancel()
        moodAnim = null
        phase = 0f
        // "Remove animations" on: the state still shows, standing still.
        if (mood == BubbleMood.Idle || !ValueAnimator.areAnimatorsEnabled()) return
        moodAnim =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (mood == BubbleMood.Thinking) THINK_MILLIS else PULSE_MILLIS
                repeatCount = ValueAnimator.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    private fun drawMood(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
    ) {
        val room = (minOf(width, height) / 2f - r - density).coerceAtLeast(2f * density)
        moodPaint.strokeWidth = MOOD_STROKE_DP * density
        when (mood) {
            BubbleMood.Idle -> {
                Unit
            }

            BubbleMood.Listening -> {
                // A ring that breathes with the voice.
                val grow = room * (0.35f + 0.65f * level.coerceIn(0f, 1f))
                moodPaint.alpha = 255
                canvas.drawCircle(cx, cy, r + grow * 0.6f, moodPaint)
                moodPaint.alpha = (120 * (1f - phase)).toInt()
                canvas.drawCircle(cx, cy, r + room * phase, moodPaint)
                moodPaint.alpha = 255
            }

            BubbleMood.Thinking -> {
                val rr = r + room * 0.5f
                canvas.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, phase * 360f, THINK_SWEEP, false, moodPaint)
            }

            BubbleMood.Speaking -> {
                // A gentle wave around the disc.
                wave.reset()
                val base = r + room * 0.5f
                val amp = room * 0.35f
                for (i in 0..WAVE_POINTS) {
                    val a = (i.toFloat() / WAVE_POINTS) * 2f * Math.PI.toFloat()
                    val rad = base + amp * kotlin.math.sin(a * WAVE_LOBES + phase * 2f * Math.PI.toFloat())
                    val x = cx + rad * kotlin.math.cos(a)
                    val y = cy + rad * kotlin.math.sin(a)
                    if (i == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                }
                wave.close()
                canvas.drawPath(wave, moodPaint)
            }
        }
    }

    /** The edge the window sits on, so docking slides the right way. */
    var edge: Edge = Edge.Right
        set(value) {
            field = value
            invalidate()
        }

    /** 0 = fully shown, 1 = docked (half past the edge, faded). */
    private var docked = 0f
    private var dockAnim: ValueAnimator? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressMillis = ViewConfiguration.getLongPressTimeout().toLong()
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var longPressed = false
    private val longPress =
        Runnable {
            if (!dragging) {
                longPressed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                listener.onLongPress()
            }
        }

    init {
        // The shadow layer on a circle is drawn by the GPU only from Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = context.getString(R.string.bubble_content_description)
        isClickable = true
        isFocusable = true
        ViewCompat.replaceAccessibilityAction(
            this,
            AccessibilityActionCompat.ACTION_CLICK,
            context.getString(R.string.bubble_action_open),
        ) { _, _ ->
            listener.onTap()
            true
        }
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.bubble_action_minimise)) { _, _ ->
            listener.onMinimise()
            true
        }
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.bubble_action_turn_off)) { _, _ ->
            listener.onTurnOff()
            true
        }
    }

    /** Slides the disc half past the edge and fades it. */
    fun dock(animate: Boolean = true) = animateDock(1f, animate)

    /** Brings the disc fully back. */
    fun undock(animate: Boolean = true) = animateDock(0f, animate)

    private fun animateDock(
        to: Float,
        animate: Boolean,
    ) {
        if (docked == to && dockAnim?.isRunning != true) return
        dockAnim?.cancel()
        if (!animate) {
            docked = to
            alpha = 1f - (1f - DOCKED_ALPHA) * docked
            invalidate()
            return
        }
        dockAnim =
            ValueAnimator.ofFloat(docked, to).apply {
                duration = DOCK_MILLIS
                addUpdateListener {
                    docked = it.animatedValue as Float
                    alpha = 1f - (1f - DOCKED_ALPHA) * docked
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        moodAnim?.cancel()
        dockAnim?.cancel()
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val d = DISC_DP * density
        val r = d / 2f
        val cx = width / 2f + BubbleLayout.dockShift(edge, width) * docked
        val cy = height / 2f
        canvas.drawCircle(cx, cy, r, disc)
        canvas.drawCircle(cx, cy, r - density / 2f, hairline)
        if (live && mood == BubbleMood.Idle) canvas.drawCircle(cx, cy, r + LIVE_RING_DP * density / 2f, liveRing)
        drawMood(canvas, cx, cy, r)
        // The "p" and its dot, from the logo's geometry (see PambiMark), scaled to the disc.
        val k = d / 100f
        val ox = cx - r
        val oy = cy - r
        val s = 0.8f * k

        fun x(v: Float) = ox + (29f + v * 0.8f) * k

        fun y(v: Float) = oy + (-6f + v * 0.8f) * k
        letter.strokeWidth = 12f * s
        canvas.drawLine(x(5.5f), y(65.5f), x(5.5f), y(112.5f), letter)
        canvas.drawCircle(x(20f), y(80f), 14.5f * s, letter)
        canvas.drawCircle(x(48.5f), y(56f), 7.8f * s, dot)
        if (needsYou) {
            // A badge at the disc's top corner, away from the edge it docks on.
            val bx = if (edge == Edge.Right) cx - r * BADGE_AT else cx + r * BADGE_AT
            val by = cy - r * BADGE_AT
            canvas.drawCircle(bx, by, (BADGE_DP + 2f) * density / 2f, badgeRing)
            canvas.drawCircle(bx, by, BADGE_DP * density / 2f, dot)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                lastX = downX
                lastY = downY
                dragging = false
                longPressed = false
                undock()
                listener.onTouchStart()
                postDelayed(longPress, longPressMillis)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && !longPressed && hypot(event.rawX - downX, event.rawY - downY) > slop) {
                    dragging = true
                    removeCallbacks(longPress)
                    listener.onDragStart()
                }
                if (dragging) {
                    val dx = (event.rawX - lastX).toInt()
                    val dy = (event.rawY - lastY).toInt()
                    if (abs(dx) + abs(dy) > 0) {
                        listener.onDrag(dx, dy)
                        lastX += dx
                        lastY += dy
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                when {
                    dragging -> listener.onDragEnd()
                    !longPressed -> performClick()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                if (dragging) listener.onDragEnd()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        listener.onTap()
        return true
    }

    companion object {
        /** The window, and so the touch target. */
        const val WINDOW_DP = 56f

        /** The visible disc. */
        const val DISC_DP = 48f
        private const val MOOD_STROKE_DP = 2.5f
        private const val PULSE_MILLIS = 1_200L
        private const val THINK_MILLIS = 900L
        private const val THINK_SWEEP = 100f
        private const val WAVE_POINTS = 72
        private const val WAVE_LOBES = 6f
        const val DOCKED_ALPHA = 0.7f
        private const val LIVE_RING_DP = 2.5f
        private const val DOCK_MILLIS = 220L
        private const val SHADOW_BLUR_DP = 3f
        private const val SHADOW_DY_DP = 1f
        private const val SHADOW_COLOR = 0x47000000
        private const val HAIRLINE_ALPHA = 0.14f
        private const val BADGE_DP = 12f
        private const val BADGE_AT = 0.72f
    }
}

/**
 * The minimised bubble: a slim tab on the screen edge. The window keeps a 48dp touch target; only a thin pill is
 * drawn, at the edge. Tap (or TalkBack's Open) brings the bubble back; it also offers Turn off.
 */
@SuppressLint("ViewConstructor")
internal class EdgeTabView(
    context: Context,
    private val onRestore: () -> Unit,
    private val onTurnOff: () -> Unit,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val tab =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Signal.copy(alpha = TAB_ALPHA).composeArgb()
        }

    var edge: Edge = Edge.Right
        set(value) {
            field = value
            invalidate()
        }

    init {
        contentDescription = context.getString(R.string.bubble_tab_content_description)
        isClickable = true
        isFocusable = true
        ViewCompat.replaceAccessibilityAction(
            this,
            AccessibilityActionCompat.ACTION_CLICK,
            context.getString(R.string.bubble_action_restore),
        ) { _, _ ->
            onRestore()
            true
        }
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.bubble_action_turn_off)) { _, _ ->
            onTurnOff()
            true
        }
        setOnClickListener { onRestore() }
    }

    override fun onDraw(canvas: Canvas) {
        val w = TAB_WIDTH_DP * density
        val h = TAB_HEIGHT_DP * density
        val top = (height - h) / 2f
        val left = if (edge == Edge.Left) 0f else width - w
        // Rounded on the screen side too, but tucked half past it, so it reads as a handle on the edge.
        val shift = w / 2f * (if (edge == Edge.Left) -1f else 1f)
        canvas.drawRoundRect(left + shift, top, left + w + shift, top + h, w, w, tab)
    }

    companion object {
        const val WINDOW_WIDTH_DP = 48f
        const val WINDOW_HEIGHT_DP = 64f
        private const val TAB_WIDTH_DP = 12f
        private const val TAB_HEIGHT_DP = 44f
        private const val TAB_ALPHA = 0.85f
    }
}

/** The "×" shown at the bottom while the bubble is dragged. Dropping the bubble on it turns the bubble off. */
@SuppressLint("ViewConstructor")
internal class DismissTargetView(
    context: Context,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val circle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cross =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Bone.composeArgb()
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = CROSS_STROKE_DP * density
        }

    /** True while the bubble is over the target: letting go turns it off. */
    var hot: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }

    init {
        contentDescription = context.getString(R.string.bubble_dismiss_target)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = (if (hot) HOT_RADIUS_DP else RADIUS_DP) * density
        circle.color =
            if (hot) DANGER else PambiPalette.Ink.copy(alpha = IDLE_ALPHA).composeArgb()
        canvas.drawCircle(cx, cy, r, circle)
        val a = CROSS_DP * density / 2f
        canvas.drawLine(cx - a, cy - a, cx + a, cy + a, cross)
        canvas.drawLine(cx - a, cy + a, cx + a, cy - a, cross)
    }

    companion object {
        const val WINDOW_DP = 96f

        /** How close (centre to centre) the bubble must be for a drop to count. */
        const val CATCH_RADIUS_DP = 64f

        /** The target's centre, above the bottom of the screen (clear of the navigation bar). */
        const val BOTTOM_MARGIN_DP = 112f
        private const val RADIUS_DP = 28f
        private const val HOT_RADIUS_DP = 34f
        private const val CROSS_DP = 18f
        private const val CROSS_STROKE_DP = 2.5f
        private const val IDLE_ALPHA = 0.85f

        /** Red for danger only (design brief): this turns the bubble off. */
        private const val DANGER = 0xFFD93025.toInt()
    }
}

/** What the bubble shows it is doing while the screen is shared. */
enum class BubbleMood {
    Idle,
    Listening,
    Thinking,
    Speaking,
}
