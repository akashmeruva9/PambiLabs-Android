package com.pambilabs.feature.bubble.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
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
 * The floating bubble: Pambi's mark on an ink disc with a light rim, so it stands out on any app, light or dark.
 * A plain View (no Compose) to keep the always-on part of the bubble small in memory.
 *
 * Tap: ask about the screen. Drag: move it (it snaps to the nearer edge). Long press: offer to turn it off.
 * TalkBack reads "Ask Pambi about this screen" and offers "Turn off the bubble" as an action.
 */
@SuppressLint("ViewConstructor")
internal class BubbleView(
    context: Context,
    private val listener: Listener,
) : View(context) {
    interface Listener {
        fun onTap()

        fun onLongPress()

        fun onDrag(
            dx: Int,
            dy: Int,
        )

        fun onDragEnd()
    }

    private val density = resources.displayMetrics.density
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Ink.composeArgb() }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Bone.composeArgb() }
    private val letter =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PambiPalette.Bone.composeArgb()
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PambiPalette.Signal.composeArgb() }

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
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                listener.onLongPress()
            }
        }

    init {
        contentDescription = context.getString(R.string.bubble_content_description)
        isClickable = true
        isFocusable = true
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.bubble_action_turn_off)) { _, _ ->
            listener.onLongPress()
            true
        }
        ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK, null) { _, _ ->
            listener.onTap()
            true
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val c = size / 2f
        canvas.drawCircle(c, c, c, rim)
        canvas.drawCircle(c, c, c - RIM_DP * density, disc)
        // The "p" and its dot, from the logo's geometry (see PambiMark), scaled to the disc.
        val k = (size - 2 * RIM_DP * density) / 100f
        val ox = RIM_DP * density
        val s = 0.8f * k

        fun x(v: Float) = ox + (29f + v * 0.8f) * k

        fun y(v: Float) = ox + (-6f + v * 0.8f) * k
        letter.strokeWidth = 12f * s
        canvas.drawLine(x(5.5f), y(65.5f), x(5.5f), y(112.5f), letter)
        canvas.drawCircle(x(20f), y(80f), 14.5f * s, letter)
        canvas.drawCircle(x(48.5f), y(56f), 7.8f * s, dot)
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
                postDelayed(longPress, longPressMillis)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downX, event.rawY - downY) > slop) {
                    dragging = true
                    removeCallbacks(longPress)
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

    private companion object {
        const val RIM_DP = 3f
    }
}
