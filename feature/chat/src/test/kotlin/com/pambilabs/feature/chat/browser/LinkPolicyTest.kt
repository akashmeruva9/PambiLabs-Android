package com.pambilabs.feature.chat.browser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LinkPolicyTest {
    @Test
    fun `web pages load in the browser`() {
        for (url in listOf(
            "https://www.zepto.com/cart",
            "HTTPS://x.in",
            "http://example.com",
            "about:blank",
            "data:text/html,hi",
            "blob:https://x.in/1",
        )) {
            assertEquals(LinkAction.Load, linkAction(url), url)
        }
    }

    @Test
    fun `payment links open the user's payment app`() {
        for (url in listOf(
            "upi://pay?pa=shop@okaxis&am=73",
            "UPI://pay",
            "phonepe://pay",
            "tez://upi/pay",
            "paytmmp://pay",
            "gpay://upi/pay",
        )) {
            assertEquals(LinkAction.PaymentApp, linkAction(url), url)
        }
    }

    @Test
    fun `intent links and other apps' links open outside`() {
        assertEquals(LinkAction.AndroidIntent, linkAction("intent://pay#Intent;scheme=upi;package=com.phonepe.app;end"))
        for (url in listOf(
            "tel:+911234567890",
            "mailto:help@zepto.com",
            "sms:123",
            "geo:12.9,77.6",
            "market://details?id=x",
            "whatsapp://send",
        )) {
            assertEquals(LinkAction.OtherApp, linkAction(url), url)
        }
    }

    @Test
    fun `local files, app content and scripts are never opened from a page`() {
        for (url in listOf(
            "file:///sdcard/a.pdf",
            "content://com.pambilabs/secret",
            "javascript:alert(1)",
            "JavaScript:x",
            "chrome://settings",
            "",
            "no-scheme",
            "1http://x",
            " :x",
        )) {
            assertEquals(LinkAction.Block, linkAction(url), url)
        }
    }

    @Test
    fun `another app opens straight away only when the user tapped`() {
        assertFalse(needsConfirmation(LinkAction.PaymentApp, userTapped = true))
        assertTrue(needsConfirmation(LinkAction.PaymentApp, userTapped = false))
        assertTrue(needsConfirmation(LinkAction.AndroidIntent, userTapped = false))
        assertTrue(needsConfirmation(LinkAction.OtherApp, userTapped = false))
        assertFalse(needsConfirmation(LinkAction.Load, userTapped = false))
        assertFalse(needsConfirmation(LinkAction.Block, userTapped = false))
    }
}
