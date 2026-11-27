package com.pambilabs.feature.bubble.service

import kotlin.math.hypot

/** Which screen edge the bubble sits on. */
internal enum class Edge { Left, Right }

/**
 * Where the bubble's window goes, in screen pixels. Plain maths, kept apart from Android so it can be tested.
 *
 * The bubble's window is always fully on screen (so its whole touch target works); docking only slides the disc
 * inside it until half of it is past the screen edge.
 */
internal object BubbleLayout {
    /** The nearer edge for a window whose left is at [windowX]. */
    fun nearestEdge(
        windowX: Int,
        windowWidth: Int,
        screenWidth: Int,
    ): Edge = if (windowX + windowWidth / 2 < screenWidth / 2) Edge.Left else Edge.Right

    /** The window's x when it sits against [edge]. */
    fun edgeX(
        edge: Edge,
        windowWidth: Int,
        screenWidth: Int,
    ): Int = if (edge == Edge.Left) 0 else (screenWidth - windowWidth).coerceAtLeast(0)

    /** Keeps the window's top on screen, clear of [topInset] (the status bar) and [bottomInset]. */
    fun clampY(
        y: Int,
        windowHeight: Int,
        screenHeight: Int,
        topInset: Int = 0,
        bottomInset: Int = 0,
    ): Int {
        val max = (screenHeight - bottomInset - windowHeight).coerceAtLeast(topInset)
        return y.coerceIn(topInset, max)
    }

    /**
     * How far the disc's centre moves, inside a window [windowWidth] wide, when docked: to the window's edge, so
     * half the disc is past the screen edge. Negative is towards the left.
     */
    fun dockShift(
        edge: Edge,
        windowWidth: Int,
    ): Float {
        val half = windowWidth / 2f
        return if (edge == Edge.Left) -half else half
    }

    /** Where the "×" (drop to turn off) target's centre is: bottom centre, [bottomMargin] above the bottom. */
    fun dismissCenter(
        screenWidth: Int,
        screenHeight: Int,
        bottomMargin: Int,
    ): Pair<Int, Int> = screenWidth / 2 to screenHeight - bottomMargin

    /** True when the bubble's centre is within [radius] of the target's centre: letting go turns the bubble off. */
    fun inDismissZone(
        bubbleCenterX: Int,
        bubbleCenterY: Int,
        targetCenterX: Int,
        targetCenterY: Int,
        radius: Int,
    ): Boolean = hypot((bubbleCenterX - targetCenterX).toDouble(), (bubbleCenterY - targetCenterY).toDouble()) <= radius
}
