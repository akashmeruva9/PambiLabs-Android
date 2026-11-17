package com.pambilabs.feature.task

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UpiLinkTest {
    @Test
    fun `accepts a plain upi payment link`() {
        assertTrue(isSafeUpiLink("upi://pay?pa=shop%40bank&pn=Shop&am=349.00&cu=INR"))
    }

    @Test
    fun `refuses other schemes and actions`() {
        assertFalse(isSafeUpiLink("https://evil.example/pay"))
        assertFalse(isSafeUpiLink("intent://pay#Intent;scheme=upi;end"))
        assertFalse(isSafeUpiLink("upi://mandate?pa=x"))
        assertFalse(isSafeUpiLink("javascript:alert(1)"))
        assertFalse(isSafeUpiLink(""))
    }

    @Test
    fun `refuses links with whitespace tricks`() {
        assertFalse(isSafeUpiLink("upi://pay?pa=x\nhttps://evil"))
        assertFalse(isSafeUpiLink("upi://pay?pa=x y"))
    }
}
