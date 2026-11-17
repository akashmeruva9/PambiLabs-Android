package com.pambilabs.feature.onboarding

import app.cash.turbine.test
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LanguageViewModelTest {
    private val localeManager = mockk<LocaleManager>(relaxed = true)

    @Test
    fun `cannot continue until a language is chosen`() {
        every { localeManager.currentLanguage() } returns null
        val vm = LanguageViewModel(localeManager)

        assertFalse(vm.uiState.value.canContinue)
    }

    @Test
    fun `preselects the language already applied`() {
        every { localeManager.currentLanguage() } returns SupportedLanguage.TAMIL
        val vm = LanguageViewModel(localeManager)

        assertEquals(SupportedLanguage.TAMIL, vm.uiState.value.selected)
        assertTrue(vm.uiState.value.canContinue)
    }

    @Test
    fun `selecting a language applies it and updates state`() =
        runTest {
            every { localeManager.currentLanguage() } returns null
            val vm = LanguageViewModel(localeManager)

            vm.uiState.test {
                assertEquals(null, awaitItem().selected)
                vm.onLanguageSelected(SupportedLanguage.HINDI)
                assertEquals(SupportedLanguage.HINDI, awaitItem().selected)
            }
            verify { localeManager.setLanguage(SupportedLanguage.HINDI) }
        }
}
