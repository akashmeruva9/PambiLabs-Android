package com.pambilabs.feature.bubble.live

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BubbleOptionsTest {
    @Test
    fun `three options, and Needs your OK first only when a task waits`() {
        assertEquals(
            listOf(BubbleOption.HelpOnScreen, BubbleOption.ScamCheck, BubbleOption.TalkToPambi),
            BubbleOption.shown(needsYou = false),
        )
        assertEquals(BubbleOption.NeedsYou, BubbleOption.shown(needsYou = true).first())
        assertEquals(4, BubbleOption.shown(needsYou = true).size)
    }
}
