package com.pambilabs.feature.bubble.capture

import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.feature.bubble.service.HandSide
import com.pambilabs.feature.bubble.service.handSideFor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FrameMathTest {
    private val portrait = ScreenGeometry(1080, 2400, 0)

    // --- box mapping ---

    @Test
    fun `a box maps to screen pixels by the screen size, whatever the picture was scaled to`() {
        val rect = BoxMapper.map(NormBox(0.08f, 0.86f, 0.92f, 0.92f), portrait, portrait)
        assertEquals(PxRect(86, 2064, 994, 2208), rect)
    }

    @Test
    fun `the overlay's own origin is taken off, for a window the system kept below the status bar`() {
        val rect =
            BoxMapper.map(
                NormBox(0.5f, 0.5f, 0.6f, 0.6f),
                portrait,
                portrait,
                overlayOriginX = 0,
                overlayOriginY = 63,
            )
        assertEquals(PxRect(540, 1137, 648, 1377), rect)
    }

    @Test
    fun `a cutout on the left in landscape shifts the overlay, and the box with it`() {
        val landscape = ScreenGeometry(2400, 1080, 1)
        val rect = BoxMapper.map(NormBox(0.1f, 0.1f, 0.2f, 0.2f), landscape, landscape, overlayOriginX = 80)
        assertEquals(PxRect(160, 108, 400, 216), rect)
    }

    @Test
    fun `after a rotation the box no longer points at the same thing, so nothing is drawn`() {
        val turned = ScreenGeometry(2400, 1080, 1)
        assertNull(BoxMapper.map(NormBox(0.1f, 0.1f, 0.2f, 0.2f), portrait, turned))
    }

    @Test
    fun `a folded or resized screen draws nothing`() {
        assertNull(BoxMapper.map(NormBox(0.1f, 0.1f, 0.2f, 0.2f), portrait, ScreenGeometry(1080, 2340, 0)))
    }

    @Test
    fun `an empty box draws nothing`() {
        assertNull(BoxMapper.map(NormBox(0.5f, 0.5f, 0.5f, 0.6f), portrait, portrait))
    }

    @Test
    fun `the hand goes below the target unless there is no room there`() {
        assertEquals(HandSide.Above, handSideFor(PxRect(0, 2100, 100, 2200), 2400, room = 300))
        assertEquals(HandSide.Below, handSideFor(PxRect(0, 100, 100, 200), 2400, room = 300))
    }

    // --- staleness ---

    @Test
    fun `a ring goes stale after 20 seconds, a rotation or the keyboard`() {
        assertFalse(GuideFreshness.isStale(0, 19_000, portrait, portrait))
        assertTrue(GuideFreshness.isStale(0, 20_001, portrait, portrait))
        assertTrue(GuideFreshness.isStale(0, 1_000, portrait, ScreenGeometry(2400, 1080, 1)))
        assertTrue(GuideFreshness.isStale(0, 1_000, portrait, portrait, keyboardOpen = true))
    }

    // --- downscaling ---

    @Test
    fun `the longest side is cut to 1280 keeping the shape`() {
        assertEquals(PxSize(576, 1280), Downscale.fit(1080, 2400))
        assertEquals(PxSize(1280, 576), Downscale.fit(2400, 1080))
        assertEquals(PxSize(720, 1280), Downscale.fit(1440, 2560))
    }

    @Test
    fun `a small screen is never upscaled`() {
        assertEquals(PxSize(480, 800), Downscale.fit(480, 800))
        assertEquals(0.5333, Downscale.scale(1080, 576), 0.0001)
    }

    // --- black frames (FLAG_SECURE) ---

    private fun frame(
        width: Int,
        height: Int,
        fill: Int,
        paint: (IntArray) -> Unit = {},
    ): IntArray = IntArray(width * height) { fill }.also(paint)

    @Test
    fun `an all-black frame is a hidden screen`() {
        assertTrue(BlankFrame.looksBlank(frame(576, 1280, BLACK), 576, 1280))
    }

    @Test
    fun `a black frame with only the status and navigation bars drawn is still hidden`() {
        val w = 576
        val h = 1280
        val pixels =
            frame(w, h, BLACK) { p ->
                for (y in 0 until 60) for (x in 0 until w) p[y * w + x] = WHITE
                for (y in h - 80 until h) for (x in 0 until w) p[y * w + x] = WHITE
            }
        assertTrue(BlankFrame.looksBlank(pixels, w, h))
    }

    @Test
    fun `a dark-mode app with a little text is not hidden`() {
        val w = 576
        val h = 1280
        val pixels =
            frame(w, h, 0xFF0A0A0A.toInt()) { p ->
                // Two lines of light text in the middle.
                for (y in 600 until 640) for (x in 40 until 500) p[y * w + x] = WHITE
            }
        assertFalse(BlankFrame.looksBlank(pixels, w, h))
    }

    @Test
    fun `a pure black screen with a single line of text is not hidden`() {
        val w = 576
        val h = 1280
        val pixels = frame(w, h, BLACK) { p -> for (y in 640 until 660) for (x in 0 until w) p[y * w + x] = WHITE }
        assertFalse(BlankFrame.looksBlank(pixels, w, h))
    }

    @Test
    fun `a broken frame counts as hidden, so it is never sent`() {
        assertTrue(BlankFrame.looksBlank(IntArray(10), 576, 1280))
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
