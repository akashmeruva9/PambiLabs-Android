package com.pambilabs.feature.bubble.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleRulesTest {
    @Test
    fun `the bubble hides while Pambi's app is in front and comes back after`() {
        assertTrue(BubbleRules.overlayHidden(shareDialog = false, appInFront = true))
        assertFalse(BubbleRules.overlayHidden(shareDialog = false, appInFront = false))
        assertTrue(BubbleRules.overlayHidden(shareDialog = true, appInFront = false))
    }

    @Test
    fun `in the app the bubble stays quiet when a task needs the user`() {
        assertFalse(BubbleRules.saysNeedsYou(freshWait = true, appInFront = true, busyWithVoice = false))
    }

    @Test
    fun `outside the app the bubble says it once, and not over its own voice`() {
        assertTrue(BubbleRules.saysNeedsYou(freshWait = true, appInFront = false, busyWithVoice = false))
        assertFalse(BubbleRules.saysNeedsYou(freshWait = false, appInFront = false, busyWithVoice = false))
        assertFalse(BubbleRules.saysNeedsYou(freshWait = true, appInFront = false, busyWithVoice = true))
    }

    @Test
    fun `a waiting task is announced in its own language, then the conversation's`() {
        assertEquals("te-IN", BubbleRules.needsYouLanguage("రేపు బస్ బుక్ చేయి", null, "hi-IN", "hi-IN"))
        assertEquals("hi-IN", BubbleRules.needsYouLanguage("book bus", "बस मिल गई, आपकी मंज़ूरी चाहिए", null, null))
        assertEquals("ta-IN", BubbleRules.needsYouLanguage("book bus", "Found it", "ta-IN", "hi-IN"))
        // Nothing known: the phone's voice falls back to the app's language, then the phone's own.
        assertNull(BubbleRules.needsYouLanguage("book bus", null, null, "hi-IN"))
    }
}
