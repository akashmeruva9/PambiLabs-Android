package com.pambilabs.feature.bubble.capture

import kotlin.math.abs

/**
 * A tiny grey picture of the screen, [cols] × [rows] cells of brightness 0..255, made on the phone from the live
 * share. It is never sent anywhere: it only tells whether the screen changed.
 */
class FrameSignature(
    val cols: Int,
    val rows: Int,
    val cells: IntArray,
) {
    init {
        require(cells.size == cols * rows) { "cells do not fill the grid" }
    }
}

/** Builds a [FrameSignature] by sampling [cols] × [rows] points of an RGBA frame. */
object Signatures {
    const val COLS = 24
    const val ROWS = 48

    /** [luma] gives the brightness (0..255) at (x, y) of a [width] × [height] frame. */
    fun sample(
        width: Int,
        height: Int,
        cols: Int = COLS,
        rows: Int = ROWS,
        luma: (x: Int, y: Int) -> Int,
    ): FrameSignature {
        val cells = IntArray(cols * rows)
        for (r in 0 until rows) {
            val y = ((r + 0.5f) * height / rows).toInt().coerceIn(0, height - 1)
            for (c in 0 until cols) {
                val x = ((c + 0.5f) * width / cols).toInt().coerceIn(0, width - 1)
                cells[r * cols + c] = luma(x, y)
            }
        }
        return FrameSignature(cols, rows, cells)
    }
}

/**
 * Watches the live screen after the user touched it during the guide, and says when the screen has **changed and
 * then settled** (a new page has loaded, a list has stopped scrolling), so Pambi can look again for the next step.
 *
 * Plain logic over [FrameSignature]s, fed about every 150 ms with the newest one (the same one again when the screen
 * has not changed). Cells under Pambi's own drawings (the pointer, the pill) are masked out, so its animation never
 * counts as a change.
 */
class ScreenSettle(
    private val baseline: FrameSignature,
    /** Cells to ignore (true = ignore), the same size as the grid; null for none. */
    private val mask: BooleanArray? = null,
    private val settleMillis: Long = SETTLE_MILLIS,
    private val giveUpMillis: Long = GIVE_UP_MILLIS,
) {
    enum class Verdict {
        /** Nothing has changed yet. */
        Waiting,

        /** The screen changed and is still moving. */
        Changing,

        /** The screen changed and has been still for a moment: look again. */
        Settled,

        /** Nothing changed for a long time: stop watching. */
        GaveUp,
    }

    private var changed = false
    private var last: FrameSignature = baseline
    private var lastMoveAt = 0L

    fun feed(
        frame: FrameSignature,
        atMillis: Long,
    ): Verdict {
        if (frame.cols != baseline.cols || frame.rows != baseline.rows) return Verdict.Waiting
        try {
            if (!changed) {
                if (difference(baseline, frame) >= CHANGED) {
                    changed = true
                    lastMoveAt = atMillis
                    return Verdict.Changing
                }
                return if (atMillis >= giveUpMillis) Verdict.GaveUp else Verdict.Waiting
            }
            if (difference(last, frame) >= MOVING) lastMoveAt = atMillis
            return if (atMillis - lastMoveAt >= settleMillis) Verdict.Settled else Verdict.Changing
        } finally {
            last = frame
        }
    }

    /** The share of unmasked cells whose brightness moved by more than [LEVEL]. */
    internal fun difference(
        a: FrameSignature,
        b: FrameSignature,
    ): Float {
        var counted = 0
        var moved = 0
        for (i in a.cells.indices) {
            if (mask?.get(i) == true) continue
            counted++
            if (abs(a.cells[i] - b.cells[i]) > LEVEL) moved++
        }
        return if (counted == 0) 0f else moved.toFloat() / counted
    }

    companion object {
        /** Brightness steps a cell must move to count (above noise and compression). */
        const val LEVEL = 24

        /** A real change: at least this share of the screen. */
        const val CHANGED = 0.04f

        /** Still moving: at least this share changed since the last look. */
        const val MOVING = 0.01f
        const val SETTLE_MILLIS = 500L
        const val GIVE_UP_MILLIS = 20_000L

        /** The grid cells whose centres fall inside any of [rects] (screen pixels). */
        fun maskFor(
            rects: List<PxRect>,
            screenWidth: Int,
            screenHeight: Int,
            cols: Int = Signatures.COLS,
            rows: Int = Signatures.ROWS,
        ): BooleanArray {
            val mask = BooleanArray(cols * rows)
            if (screenWidth <= 0 || screenHeight <= 0) return mask
            for (r in 0 until rows) {
                val y = ((r + 0.5f) * screenHeight / rows).toInt()
                for (c in 0 until cols) {
                    val x = ((c + 0.5f) * screenWidth / cols).toInt()
                    mask[r * cols + c] = rects.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
                }
            }
            return mask
        }
    }
}
