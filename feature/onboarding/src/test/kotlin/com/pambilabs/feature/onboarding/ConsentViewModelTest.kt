package com.pambilabs.feature.onboarding

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.ConsentType
import com.pambilabs.core.data.account.DeviceRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.session.SessionRepository
import com.pambilabs.core.security.DeviceKeyInfo
import com.pambilabs.core.security.DeviceKeyManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class ConsentViewModelTest {
    private val account = mockk<AccountRepository>()
    private val devices = mockk<DeviceRepository>()
    private val deviceKey = mockk<DeviceKeyManager>()
    private val session = mockk<SessionRepository>(relaxed = true)
    private val config =
        AppConfig(
            apiBaseUrl = "https://api.example.test",
            webBaseUrl = "https://example.test",
            supportEmail = "help@example.test",
            versionName = "1.0",
        )

    private fun newViewModel() = ConsentViewModel(account, devices, deviceKey, session, config)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { deviceKey.ensureKey() } returns DeviceKeyInfo("pub", isHardwareBacked = true, isStrongBox = false)
        coEvery { devices.registerDevice(any(), any()) } returns AuthResult.Success(Unit)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing is pre-ticked and links come from config`() {
        val vm = newViewModel()
        assertTrue(
            vm.uiState.value.granted
                .isEmpty(),
        )
        assertFalse(vm.uiState.value.canContinue)
        assertEquals("https://example.test/privacy", vm.uiState.value.privacyUrl)
        assertEquals("https://example.test/terms", vm.uiState.value.termsUrl)
    }

    @Test
    fun `continue needs every required consent`() {
        val vm = newViewModel()
        vm.onConsentToggled(ConsentType.TermsAndPrivacy, true)
        assertFalse(vm.uiState.value.canContinue)

        vm.onConsentToggled(ConsentType.StoreProfileForTasks, true)
        assertFalse(vm.uiState.value.canContinue, "the age confirmation is needed too")

        vm.onConsentToggled(ConsentType.AgeOver18, true)
        assertTrue(vm.uiState.value.canContinue)

        vm.onConsentToggled(ConsentType.TermsAndPrivacy, false)
        assertFalse(vm.uiState.value.canContinue)

        vm.onConsentToggled(ConsentType.TermsAndPrivacy, true)
        vm.onConsentToggled(ConsentType.AgeOver18, false)
        assertFalse(vm.uiState.value.canContinue, "under 18 cannot continue")
    }

    @Test
    fun `records exactly what was granted and completes`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Success(Unit)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()

        coVerify { account.recordConsents(ConsentType.entries.toSet()) }
        assertTrue(vm.uiState.value.completed)
    }

    @Test
    fun `cannot submit without consent`() {
        val vm = newViewModel()
        vm.onContinue()
        coVerify(exactly = 0) { account.recordConsents(any()) }
    }

    @Test
    fun `failure shows an error and does not complete`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()

        assertFalse(vm.uiState.value.completed)
        assertEquals(AuthError.Network, vm.uiState.value.error)
    }

    @Test
    fun `registers the device public key after consent`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Success(Unit)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()

        coVerify { devices.registerDevice("pub", true) }
        assertTrue(vm.uiState.value.completed)
    }

    @Test
    fun `device registration failure blocks completion so the user can retry`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Success(Unit)
        coEvery { devices.registerDevice(any(), any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()

        assertFalse(vm.uiState.value.completed)
        assertEquals(AuthError.Network, vm.uiState.value.error)
    }

    @Test
    fun `onboarding is marked complete only after everything succeeded`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Success(Unit)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()
        coVerify(exactly = 1) { session.markOnboarded() }
    }

    @Test
    fun `onboarding is not marked complete when registration fails`() {
        coEvery { account.recordConsents(any()) } returns AuthResult.Success(Unit)
        coEvery { devices.registerDevice(any(), any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = newViewModel()
        ConsentType.entries.forEach { vm.onConsentToggled(it, true) }

        vm.onContinue()
        coVerify(exactly = 0) { session.markOnboarded() }
    }
}
