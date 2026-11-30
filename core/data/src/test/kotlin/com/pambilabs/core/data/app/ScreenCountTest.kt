package com.pambilabs.core.data.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScreenCountTest {
    @Test
    fun `the app is in front while any screen is started`() {
        val count = ScreenCount()
        assertTrue(count.started())
        assertTrue(count.started())
        assertTrue(count.stopped(recreating = false))
        assertFalse(count.stopped(recreating = false))
    }

    @Test
    fun `a screen recreated for a rotation keeps the app in front`() {
        val count = ScreenCount()
        count.started()
        assertTrue(count.stopped(recreating = true))
        assertTrue(count.started())
    }

    @Test
    fun `an extra stop never counts below zero`() {
        val count = ScreenCount()
        assertFalse(count.stopped(recreating = false))
        assertTrue(count.started())
        assertFalse(count.stopped(recreating = false))
    }
}

class WhoSpeaksTest {
    @Test
    fun `in the app only the app speaks`() {
        assertTrue(WhoSpeaks.app(appInFront = true, bubbleOn = true))
        assertFalse(WhoSpeaks.bubble(appInFront = true))
    }

    @Test
    fun `outside the app with the bubble on only the bubble speaks`() {
        assertFalse(WhoSpeaks.app(appInFront = false, bubbleOn = true))
        assertTrue(WhoSpeaks.bubble(appInFront = false))
    }

    @Test
    fun `with the bubble off the app speaks wherever the user is`() {
        assertTrue(WhoSpeaks.app(appInFront = false, bubbleOn = false))
        assertTrue(WhoSpeaks.app(appInFront = true, bubbleOn = false))
    }
}
