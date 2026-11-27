package com.pambilabs.feature.bubble.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleLayoutTest {
    private val width = 1080
    private val height = 2340
    private val window = 168

    // --- snapping to an edge ---

    @Test
    fun `a bubble let go on the left half snaps to the left edge`() {
        assertEquals(Edge.Left, BubbleLayout.nearestEdge(windowX = 300, windowWidth = window, screenWidth = width))
        assertEquals(0, BubbleLayout.edgeX(Edge.Left, window, width))
    }

    @Test
    fun `a bubble let go on the right half snaps flush to the right edge`() {
        assertEquals(Edge.Right, BubbleLayout.nearestEdge(windowX = 500, windowWidth = window, screenWidth = width))
        assertEquals(912, BubbleLayout.edgeX(Edge.Right, window, width))
    }

    @Test
    fun `the middle is decided by the bubble's centre, not its left side`() {
        // Left side at 400 but centre at 484: still the left half.
        assertEquals(Edge.Left, BubbleLayout.nearestEdge(400, window, width))
        // Centre exactly at the middle goes right.
        assertEquals(Edge.Right, BubbleLayout.nearestEdge(456, window, width))
    }

    @Test
    fun `the bubble is kept on screen top to bottom, clear of the insets`() {
        assertEquals(0, BubbleLayout.clampY(-50, window, height))
        assertEquals(height - window, BubbleLayout.clampY(9999, window, height))
        assertEquals(98, BubbleLayout.clampY(10, window, height, topInset = 98))
        assertEquals(height - 63 - window, BubbleLayout.clampY(9999, window, height, bottomInset = 63))
        assertEquals(1200, BubbleLayout.clampY(1200, window, height))
    }

    @Test
    fun `a screen shorter than the bubble still gives a valid position`() {
        assertEquals(0, BubbleLayout.clampY(40, windowHeight = 300, screenHeight = 200))
    }

    // --- docking ---

    @Test
    fun `docked, the disc's centre moves to the window's screen side, so half of it is past the edge`() {
        assertEquals(84f, BubbleLayout.dockShift(Edge.Right, window))
        assertEquals(-84f, BubbleLayout.dockShift(Edge.Left, window))
    }

    // --- drop on the "×" to turn off ---

    @Test
    fun `the target sits at the bottom centre`() {
        assertEquals(540 to 2004, BubbleLayout.dismissCenter(width, height, bottomMargin = 336))
    }

    @Test
    fun `a drop counts within the catch radius and not outside it`() {
        val (tx, ty) = BubbleLayout.dismissCenter(width, height, 336)
        assertTrue(BubbleLayout.inDismissZone(tx, ty, tx, ty, 192))
        assertTrue(BubbleLayout.inDismissZone(tx + 100, ty - 100, tx, ty, 192))
        // On the edge of the circle counts.
        assertTrue(BubbleLayout.inDismissZone(tx + 192, ty, tx, ty, 192))
        assertFalse(BubbleLayout.inDismissZone(tx + 150, ty - 150, tx, ty, 192))
        // Dragged along the right edge at the same height: nowhere near.
        assertFalse(BubbleLayout.inDismissZone(996, ty, tx, ty, 192))
    }
}
