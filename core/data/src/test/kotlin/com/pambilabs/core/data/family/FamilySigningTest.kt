package com.pambilabs.core.data.family

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FamilySigningTest {
    @Test
    fun `the accept message matches the documented example byte for byte`() {
        val message =
            FamilySigning.message(
                linkId = "fam-0193",
                verb = FamilyVerb.Accept,
                scopes =
                    listOf(
                        "suggest",
                        "digest",
                        "sos",
                        "alerts.help",
                        "alerts.scam",
                        "alerts.task_failed",
                        "digest",
                    ),
                consentVersion = "fo-1",
            )
        assertEquals(
            "pambi-family-v1\nfam-0193\naccept\nalerts.help,alerts.scam,alerts.task_failed,digest,suggest\nfo-1",
            message.decodeToString(),
        )
        assertFalse(message.decodeToString().endsWith("\n"), "no trailing newline")
    }

    @Test
    fun `confirm and scopes use their own verb, and an empty list is an empty line`() {
        assertEquals(
            "pambi-family-v1\nfam-1\nconfirm\ndigest\nfo-1",
            FamilySigning.message("fam-1", FamilyVerb.Confirm, setOf("digest", "sos"), "fo-1").decodeToString(),
        )
        assertEquals(
            "pambi-family-v1\nfam-1\nscopes\n\nfo-2",
            FamilySigning.message("fam-1", FamilyVerb.Scopes, setOf("sos"), "fo-2").decodeToString(),
        )
    }

    @Test
    fun `widening is any scope turned on, narrowing and sos are not`() {
        val now = setOf("digest", "alerts.scam", "sos")
        assertTrue(FamilySigning.isWidening(now, now + "task_details"))
        assertFalse(FamilySigning.isWidening(now, setOf("digest")))
        assertFalse(FamilySigning.isWidening(now, setOf("digest", "alerts.scam")))
        assertFalse(FamilySigning.isWidening(setOf("digest"), setOf("digest", "sos")))
        assertTrue(FamilySigning.isWidening(setOf("digest"), setOf("alerts.help")), "a swap is a widening")
    }

    @Test
    fun `a family QR is read strictly`() {
        val good = FamilyQr.parse("pambi-family-v1:fin-0193abc:Q3J5cHRpY1NlY3JldDEyMzQ1Ng")
        assertEquals("fin-0193abc", good?.inviteId)
        assertEquals("pambi-family-v1:fin-0193abc:Q3J5cHRpY1NlY3JldDEyMzQ1Ng", good?.raw)

        listOf(
            null,
            "",
            "upi://pay?pa=someone@upi&am=5000",
            "https://pambilabs.com/app/family",
            "pambi-family-v2:fin-1:Q3J5cHRpY1NlY3JldDEyMzQ1Ng",
            "pambi-family-v1:fam-1:Q3J5cHRpY1NlY3JldDEyMzQ1Ng",
            "pambi-family-v1:fin-1:short",
            "pambi-family-v1:fin-1:Q3J5cHRpY1NlY3JldDEyMzQ1Ng:extra",
            "pambi-family-v1:fin-1:Q3J5cHRpY1Nl Y3JldDEyMzQ1Ng",
            " pambi-family-v1:fin-1:Q3J5cHRpY1NlY3JldDEyMzQ1Ng",
            "pambi-family-v1:fin-1:Q3J5cHRpY1NlY3JldDEyMzQ1Ng\n",
            "pambi-family-v1:fin-1:" + "a".repeat(400),
        ).forEach { assertNull(FamilyQr.parse(it), "refused: $it") }
    }

    @Test
    fun `a typed code must be exactly 8 digits, spaces and dashes are ignored`() {
        assertEquals("48213907", FamilyQr.normalizeCode("4821 3907"))
        assertEquals("48213907", FamilyQr.normalizeCode("4821-3907"))
        assertNull(FamilyQr.normalizeCode("4821390"))
        assertNull(FamilyQr.normalizeCode("482139071"))
        assertNull(FamilyQr.normalizeCode("4821390a"))
        assertNull(FamilyQr.normalizeCode("४८२१३९०७"), "only ASCII digits")
    }
}
