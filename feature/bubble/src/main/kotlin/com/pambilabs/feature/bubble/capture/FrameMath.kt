package com.pambilabs.feature.bubble.capture

import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.ScreenGeometry
import kotlin.math.max
import kotlin.math.roundToInt

/** A rectangle in window pixels. */
data class PxRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

/** A width and height in pixels. */
data class PxSize(
    val width: Int,
    val height: Int,
)

/** The size the picture is sent at: longest side at most [maxSide], same shape, never upscaled. */
object Downscale {
    const val MAX_SIDE = 1280

    fun fit(
        width: Int,
        height: Int,
        maxSide: Int = MAX_SIDE,
    ): PxSize {
        require(width > 0 && height > 0) { "empty frame" }
        val longest = max(width, height)
        if (longest <= maxSide) return PxSize(width, height)
        val k = maxSide.toDouble() / longest
        return PxSize(max(1, (width * k).roundToInt()), max(1, (height * k).roundToInt()))
    }

    /** Picture size over screen size, sent so the server can sanity-check sizes. */
    fun scale(
        screenWidth: Int,
        pictureWidth: Int,
    ): Double = pictureWidth.toDouble() / screenWidth
}

/**
 * Tells a frame that came out black. Android blacks out windows marked FLAG_SECURE (banking, UPI PIN, many OTP
 * screens) in a screen capture; such a frame is never uploaded, and Pambi says it can't see the screen.
 *
 * The status and navigation bars are still drawn over a secure app, so only the middle band of the frame is looked
 * at. A dark-mode app still has some lit pixels (text, icons); a secure window has none.
 */
object BlankFrame {
    /** A pixel counts as lit when any channel is above this (0..255). */
    private const val LIT = 16

    /** Above this share of lit samples, the frame has content. */
    private const val MIN_LIT_SHARE = 0.002

    private const val BAND_TOP = 0.10
    private const val BAND_BOTTOM = 0.90
    private const val SAMPLES_PER_SIDE = 64

    /** [pixels] are ARGB, row by row, [width] by [height]. */
    fun looksBlank(
        pixels: IntArray,
        width: Int,
        height: Int,
    ): Boolean {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return true
        val top = (height * BAND_TOP).toInt()
        val bottom = max(top + 1, (height * BAND_BOTTOM).toInt())
        val stepX = max(1, width / SAMPLES_PER_SIDE)
        val stepY = max(1, (bottom - top) / (SAMPLES_PER_SIDE * 2))
        var samples = 0
        var lit = 0
        var y = top
        while (y < bottom) {
            var x = 0
            while (x < width) {
                val p = pixels[y * width + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r > LIT || g > LIT || b > LIT) lit++
                samples++
                x += stepX
            }
            y += stepY
        }
        return samples == 0 || lit.toDouble() / samples < MIN_LIT_SHARE
    }
}

/**
 * Turns a box on the picture into pixels in the guide overlay.
 *
 * The picture is the whole default display at the moment of the tap, so a box maps to the screen by multiplying by
 * the screen size; the picture's own scale does not matter. The overlay window is laid out in screen coordinates
 * (LAYOUT_IN_SCREEN, LAYOUT_NO_LIMITS, cutout mode ALWAYS); [overlayOrigin] is where the system actually put its top
 * left corner, in case a device still keeps it below the status bar or beside a cutout.
 */
object BoxMapper {
    fun map(
        box: NormBox,
        captured: ScreenGeometry,
        now: ScreenGeometry,
        overlayOriginX: Int = 0,
        overlayOriginY: Int = 0,
    ): PxRect? {
        // Turned, folded or resized since the picture: the box no longer points at the same thing.
        if (!sameScreen(captured, now)) return null
        val l = (box.left * now.widthPx).roundToInt() - overlayOriginX
        val t = (box.top * now.heightPx).roundToInt() - overlayOriginY
        val r = (box.right * now.widthPx).roundToInt() - overlayOriginX
        val b = (box.bottom * now.heightPx).roundToInt() - overlayOriginY
        if (r <= l || b <= t) return null
        return PxRect(l, t, r, b)
    }

    fun sameScreen(
        a: ScreenGeometry,
        b: ScreenGeometry,
    ): Boolean = a.rotation == b.rotation && a.widthPx == b.widthPx && a.heightPx == b.heightPx
}

/** When a guide ring no longer points at the right place, and the user should look again. */
object GuideFreshness {
    const val MAX_AGE_MILLIS = 20_000L

    fun isStale(
        capturedAtMillis: Long,
        nowMillis: Long,
        captured: ScreenGeometry,
        now: ScreenGeometry,
        keyboardOpen: Boolean = false,
    ): Boolean = nowMillis - capturedAtMillis > MAX_AGE_MILLIS || !BoxMapper.sameScreen(captured, now) || keyboardOpen
}
