package com.pambilabs.feature.settings

import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SettingsViewModelTest {
    private val locale =
        mockk<LocaleManager>(relaxed = true) {
            every { currentLanguage() } returns SupportedLanguage.ENGLISH
        }
    private val config = AppConfig("https://api.example.test", "https://example.test", "help@example.test", "1.2.3")

    @Test
    fun `exposes links and version from config`() {
        val state = SettingsViewModel(locale, config).uiState.value

        assertEquals(SupportedLanguage.ENGLISH, state.language)
        assertEquals("https://example.test/privacy", state.privacyUrl)
        assertEquals("https://example.test/terms", state.termsUrl)
        assertEquals("mailto:help@example.test", state.supportMailto)
        assertEquals("1.2.3", state.versionName)
    }

    @Test
    fun `choosing a language applies it and closes the dialog`() {
        val vm = SettingsViewModel(locale, config)
        vm.onLanguageRowClicked()
        assertTrue(vm.uiState.value.isLanguageDialogOpen)

        vm.onLanguageSelected(SupportedLanguage.TAMIL)

        assertEquals(SupportedLanguage.TAMIL, vm.uiState.value.language)
        assertFalse(vm.uiState.value.isLanguageDialogOpen)
        verify { locale.setLanguage(SupportedLanguage.TAMIL) }
    }

    @Test
    fun `dismissing the dialog changes nothing`() {
        val vm = SettingsViewModel(locale, config)
        vm.onLanguageRowClicked()

        vm.onLanguageDialogDismissed()

        assertFalse(vm.uiState.value.isLanguageDialogOpen)
        verify(exactly = 0) { locale.setLanguage(any()) }
    }
}
