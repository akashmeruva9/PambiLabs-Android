package com.pambilabs.feature.onboarding

import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.auth.OtpChallenge
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneViewModelTest {
    private val auth = mockk<AuthRepository>()
    private val challenge = OtpChallenge(id = "c1", maskedPhone = "+91 98••• ••210", resendAfterSeconds = 30)

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `continue is disabled until the number is a valid mobile number`() {
        val vm = PhoneViewModel(auth)
        assertFalse(vm.uiState.value.canContinue)

        vm.onInputChanged("98765")
        assertFalse(vm.uiState.value.canContinue)

        vm.onInputChanged("9876543210")
        assertTrue(vm.uiState.value.canContinue)
    }

    @Test
    fun `pasted number with country code is normalised`() {
        val vm = PhoneViewModel(auth)
        vm.onInputChanged("+91 98765 43210")
        assertEquals("9876543210", vm.uiState.value.input)
    }

    @Test
    fun `successful send exposes the challenge once and can be consumed`() {
        coEvery { auth.requestOtp(any()) } returns AuthResult.Success(challenge)
        val vm = PhoneViewModel(auth)
        vm.onInputChanged("9876543210")

        vm.onContinue()
        assertEquals(challenge, vm.uiState.value.sentChallenge)
        assertFalse(vm.uiState.value.isSending)

        vm.onNavigated()
        assertNull(vm.uiState.value.sentChallenge)
    }

    @Test
    fun `failure shows an error and clears it when the user edits`() {
        coEvery { auth.requestOtp(any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = PhoneViewModel(auth)
        vm.onInputChanged("9876543210")

        vm.onContinue()
        assertEquals(AuthError.Network, vm.uiState.value.error)

        vm.onInputChanged("987654321")
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `invalid number never reaches the repository`() {
        val vm = PhoneViewModel(auth)
        vm.onInputChanged("123")
        vm.onContinue()
        coVerify(exactly = 0) { auth.requestOtp(any()) }
    }
}
