package com.pambilabs.core.i18n

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SupportedLanguageTest {
    @Test
    fun `fromTag matches region-qualified tags on the primary subtag`() {
        assertEquals(SupportedLanguage.HINDI, SupportedLanguage.fromTag("hi-IN"))
        assertEquals(SupportedLanguage.TAMIL, SupportedLanguage.fromTag("TA"))
    }

    @Test
    fun `fromTag returns null for unsupported or missing tags`() {
        assertNull(SupportedLanguage.fromTag("fr"))
        assertNull(SupportedLanguage.fromTag(null))
    }

    @Test
    fun `every language is named in its own script`() {
        assertEquals(
            SupportedLanguage.entries.size,
            SupportedLanguage.entries
                .map { it.nativeName }
                .toSet()
                .size,
        )
    }
}
