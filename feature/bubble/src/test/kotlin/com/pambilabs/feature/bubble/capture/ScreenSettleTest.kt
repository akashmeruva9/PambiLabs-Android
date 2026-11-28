package com.pambilabs.feature.bubble.capture

import com.pambilabs.feature.bubble.capture.ScreenSettle.Verdict
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScreenSettleTest {
    private val cols = 10
    private val rows = 20

    /** A screen of one brightness, with rows [from] until [to] another. */
    private fun frame(
        base: Int = 240,
        from: Int = 0,
        to: Int = 0,
        band: Int = base,
    ) = FrameSignature(cols, rows, IntArray(cols * rows) { i -> if (i / cols in from until to) band else base })

    private val page = frame()

    @Test
    fun `a new page that stays still is settled`() {
        val s = ScreenSettle(page)
        val next = frame(from = 2, to = 12, band = 40)
        assertEquals(Verdict.Waiting, s.feed(page, 150))
        assertEquals(Verdict.Changing, s.feed(next, 300))
        assertEquals(Verdict.Changing, s.feed(next, 600))
        assertEquals(Verdict.Settled, s.feed(next, 300 + ScreenSettle.SETTLE_MILLIS))
    }

    @Test
    fun `a list that keeps scrolling is not settled until it stops`() {
        val s = ScreenSettle(page)
        var t = 0L
        for (i in 0 until 10) {
            t += 150
            assertEquals(Verdict.Changing, s.feed(frame(from = i, to = i + 4, band = 30), t))
        }
        val stopped = frame(from = 9, to = 13, band = 30)
        t += 150
        s.feed(stopped, t)
        assertEquals(Verdict.Changing, s.feed(stopped, t + 300))
        assertEquals(Verdict.Settled, s.feed(stopped, t + ScreenSettle.SETTLE_MILLIS))
    }

    @Test
    fun `a blinking clock or caret is not a change`() {
        val s = ScreenSettle(page)
        // One cell of 200 flips: 0.5% of the screen.
        val blink = FrameSignature(cols, rows, page.cells.copyOf().also { it[5] = 0 })
        assertEquals(Verdict.Waiting, s.feed(blink, 150))
        assertEquals(Verdict.Waiting, s.feed(page, 300))
    }

    @Test
    fun `Pambi's own pointer moving under the mask does not count`() {
        // The pointer covers rows 8 to 14 of the screen.
        val mask = BooleanArray(cols * rows) { it / cols in 8 until 14 }
        val s = ScreenSettle(page, mask)
        val pointerMoved = frame(from = 8, to = 14, band = 0)
        assertEquals(Verdict.Waiting, s.feed(pointerMoved, 150))
        assertEquals(Verdict.Waiting, s.feed(page, 300))
        assertEquals(Verdict.Changing, s.feed(frame(from = 0, to = 4, band = 0), 450))
    }

    @Test
    fun `nothing changing for long gives up`() {
        val s = ScreenSettle(page, giveUpMillis = 5_000)
        assertEquals(Verdict.Waiting, s.feed(page, 4_900))
        assertEquals(Verdict.GaveUp, s.feed(page, 5_000))
    }

    @Test
    fun `the mask covers the cells under the given rectangles`() {
        val mask = ScreenSettle.maskFor(listOf(PxRect(0, 0, 540, 120)), 1080, 2400, cols, rows)
        // Row 0 spans y 0..120 (centre 60); the left half of its cells are inside.
        assertTrue(mask[0] && mask[4])
        assertFalse(mask[5])
        assertFalse(mask[cols])
    }

    @Test
    fun `signatures sample the middle of each cell`() {
        val sig = Signatures.sample(100, 200, cols = 2, rows = 2) { x, y -> if (x < 50 && y < 100) 10 else 200 }
        assertEquals(listOf(10, 200, 200, 200), sig.cells.toList())
    }
}
