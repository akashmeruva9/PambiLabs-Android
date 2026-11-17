package com.pambilabs.core.data.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PhoneNumberTest {
    @Test
    fun `accepts a plain 10 digit mobile number`() {
        assertEquals("+919876543210", PhoneNumber.parse("9876543210")?.e164)
    }

    @Test
    fun `strips country code and trunk prefix from pasted numbers`() {
        assertEquals("9876543210", PhoneNumber.normalizeInput("+91 98765 43210"))
        assertEquals("9876543210", PhoneNumber.normalizeInput("09876543210"))
        assertNotNull(PhoneNumber.parse("+91-98765-43210"))
    }

    @Test
    fun `rejects numbers that are too short or do not start with 6 to 9`() {
        assertNull(PhoneNumber.parse("98765"))
        assertNull(PhoneNumber.parse("5876543210"))
    }

    @Test
    fun `input is capped at 10 digits and ignores non digits`() {
        assertEquals("9876543210", PhoneNumber.normalizeInput("98765abc4321099"))
    }
}
