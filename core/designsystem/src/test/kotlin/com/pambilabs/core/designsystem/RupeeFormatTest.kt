package com.pambilabs.core.designsystem

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RupeeFormatTest {
    @Test
    fun `uses Indian grouping`() {
        assertEquals("₹1,23,456", formatRupees(12_345_600))
        assertEquals("₹34,900", formatRupees(3_490_000))
    }

    @Test
    fun `whole rupees have no decimals and fractions keep two`() {
        assertEquals("₹349", formatRupees(34_900))
        assertEquals("₹349.50", formatRupees(34_950))
        assertEquals("₹0.05", formatRupees(5))
    }

    @Test
    fun `groups lakhs and crores`() {
        assertEquals("₹1,000", formatRupees(100_000))
        assertEquals("₹10,000", formatRupees(1_000_000))
        assertEquals("₹1,00,000", formatRupees(10_000_000))
        assertEquals("₹1,00,00,000", formatRupees(1_000_000_000))
    }

    @Test
    fun `negative amounts keep the sign in front`() {
        assertEquals("-₹1,234", formatRupees(-123_400))
    }

    @Test
    fun `zero`() {
        assertEquals("₹0", formatRupees(0))
    }
}
