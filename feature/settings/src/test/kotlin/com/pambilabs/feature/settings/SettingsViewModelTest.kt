package com.pambilabs.feature.settings

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.UiMode
import com.pambilabs.core.data.family.UiPrefs
import com.pambilabs.core.data.family.UiPrefsRepository
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val locale =
        mockk<LocaleManager>(relaxed = true) {
            every { currentLanguage() } returns SupportedLanguage.ENGLISH
        }
    private val account =
        mockk<AccountRepository>(relaxed = true) {
            coEvery { profileName() } returns AuthResult.Success("Asha")
        }
    private val location = mockk<LocationProvider> { every { hasPermission() } returns true }
    private val speakFlow = MutableStateFlow(true)
    private val speech =
        mockk<SpeakReplies>(relaxed = true) {
            every { enabled } returns speakFlow
        }
    private val bubbleFlow = MutableStateFlow(false)
    private val bubble = mockk<BubblePrefs>(relaxed = true) { every { enabled } returns bubbleFlow }
    private val uiPrefsFlow = MutableStateFlow(UiPrefs())
    private val uiPrefs =
        mockk<UiPrefsRepository>(relaxed = true) {
            every { prefs } returns uiPrefsFlow
            coEvery { refresh() } returns FamilyResult.Success(UiPrefs())
        }
    private val config = AppConfig("https://api.example.test", "https://example.test", "help@example.test", "1.2.3")

    @Test
    fun `exposes links and version from config`() {
        val state = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs).uiState.value

        assertEquals(SupportedLanguage.ENGLISH, state.language)
        assertEquals("https://example.test/privacy", state.privacyUrl)
        assertEquals("https://example.test/terms", state.termsUrl)
        assertEquals("mailto:help@example.test", state.supportMailto)
        assertEquals("1.2.3", state.versionName)
    }

    @Test
    fun `choosing a language applies it and closes the dialog`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        vm.onLanguageRowClicked()
        assertTrue(vm.uiState.value.isLanguageDialogOpen)

        vm.onLanguageSelected(SupportedLanguage.TAMIL)

        assertEquals(SupportedLanguage.TAMIL, vm.uiState.value.language)
        assertFalse(vm.uiState.value.isLanguageDialogOpen)
        verify { locale.setLanguage(SupportedLanguage.TAMIL) }
    }

    @Test
    fun `dismissing the dialog changes nothing`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        vm.onLanguageRowClicked()

        vm.onLanguageDialogDismissed()

        assertFalse(vm.uiState.value.isLanguageDialogOpen)
        verify(exactly = 0) { locale.setLanguage(any()) }
    }

    @Test
    fun `the saved name and whether location is on are read at the start and again on return`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        assertEquals("Asha", vm.uiState.value.name)
        assertTrue(vm.uiState.value.locationOn)

        // The user turned location off in the phone's settings and came back.
        every { location.hasPermission() } returns false
        vm.refresh()

        assertFalse(vm.uiState.value.locationOn)
    }

    @Test
    fun `renaming saves to the backend and shows the new name`() {
        coEvery { account.saveName(any()) } returns AuthResult.Success(Unit)
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        vm.onNameRowClicked()
        assertEquals("Asha", vm.uiState.value.nameDraft)

        vm.onNameDraftChanged("  Asha Rao ")
        vm.onNameSaved()

        coVerify { account.saveName("Asha Rao") }
        assertEquals("Asha Rao", vm.uiState.value.name)
        assertFalse(vm.uiState.value.isNameDialogOpen)
    }

    @Test
    fun `a name that cannot be saved stays open with a message`() {
        coEvery { account.saveName(any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        vm.onNameRowClicked()
        vm.onNameDraftChanged("Ravi")

        vm.onNameSaved()

        assertTrue(vm.uiState.value.isNameDialogOpen)
        assertEquals(AuthError.Network, vm.uiState.value.nameError)
        assertEquals("Asha", vm.uiState.value.name)

        vm.onNameDraftChanged("R")
        vm.onNameSaved()
        coVerify(exactly = 1) { account.saveName(any()) }
    }

    @Test
    fun `spoken replies are on until the user turns them off, and the choice is kept`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        assertTrue(vm.uiState.value.speakReplies)

        vm.onSpeakRepliesChanged(false)

        assertFalse(vm.uiState.value.speakReplies)
        coVerify { speech.setEnabled(false) }

        // The saved choice is what the screen follows: it was stored as off, then changed elsewhere.
        speakFlow.value = false
        assertFalse(vm.uiState.value.speakReplies)
        speakFlow.value = true
        assertTrue(vm.uiState.value.speakReplies)
    }

    @Test
    fun `the bubble row follows the bubble switch`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        assertFalse(vm.uiState.value.bubbleOn)

        bubbleFlow.value = true

        assertTrue(vm.uiState.value.bubbleOn)
    }

    @Test
    fun `simple mode follows the account and is saved through the backend`() {
        coEvery { uiPrefs.setMode(UiMode.Simple) } coAnswers {
            uiPrefsFlow.value = UiPrefs(UiMode.Simple, 1.3f)
            FamilyResult.Success(uiPrefsFlow.value)
        }
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        assertFalse(vm.uiState.value.simpleMode)

        vm.onSimpleModeChanged(true)

        assertTrue(vm.uiState.value.simpleMode)
        assertEquals(1.3f, vm.uiState.value.textScale)
        coVerify { uiPrefs.setMode(UiMode.Simple) }
    }

    @Test
    fun `a change that cannot be saved says so and keeps the old mode`() {
        coEvery { uiPrefs.setMode(any()) } returns FamilyResult.Failure(FamilyError.Network)
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)

        vm.onSimpleModeChanged(true)

        assertFalse(vm.uiState.value.simpleMode)
        assertTrue(vm.uiState.value.uiError)
    }

    @Test
    fun `picking a text size closes the dialog and saves it`() {
        val vm = SettingsViewModel(locale, account, location, speech, bubble, config, uiPrefs)
        vm.onTextSizeRowClicked()
        assertTrue(vm.uiState.value.isTextSizeDialogOpen)

        vm.onTextSizeSelected(1.6f)

        assertFalse(vm.uiState.value.isTextSizeDialogOpen)
        coVerify { uiPrefs.setTextScale(1.6f) }
    }
}
