package com.pambilabs.core.data.review

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReceiptPatternsTest {
    // As the backend sends them for CPGRAMS (pambi.govform.portals).
    private val cpgrams =
        ReceiptPatterns(
            reference = """\b[A-Z][A-Z0-9]{1,11}/[EP]/20\d{2}/\d{3,9}\b""",
            confirmation =
                """registration\s+(?:number|no\.?)|registered\s+successfully|has\s+been\s+(?:registered|lodged)""",
        )

    @Test
    fun `the number on a confirmation page is read`() {
        val page =
            "Thank you.\nYour grievance has been registered successfully.\n" +
                "Registration Number: DARPG/E/2026/0004567"
        assertEquals("DARPG/E/2026/0004567", cpgrams.find(page))
    }

    @Test
    fun `the form page itself is not a confirmation`() {
        assertNull(cpgrams.find("Grievance description\nEarlier complaint GOVAP/E/2026/0000123"))
    }

    @Test
    fun `the number nearest the confirmation words wins`() {
        val page = "Earlier: GOVAP/E/2026/0000123 " + "x".repeat(300) + " Registration Number: DARPG/E/2026/0004567"
        assertEquals("DARPG/E/2026/0004567", cpgrams.find(page))
    }

    @Test
    fun `a broken pattern finds nothing instead of crashing`() {
        assertNull(ReceiptPatterns("([", "registered").find("registered DARPG/E/2026/0004567"))
    }
}
