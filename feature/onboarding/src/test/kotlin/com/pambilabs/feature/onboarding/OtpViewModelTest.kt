package com.pambilabs.feature.onboarding

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.auth.OtpChallenge
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OtpViewModelTest {
    private val auth = mockk<AuthRepository>()

    private fun viewModel() =
        OtpViewModel(
            SavedStateHandle(
                mapOf("challengeId" to "c1", "maskedPhone" to "+91 98••• ••210", "resendAfterSeconds" to 3),
            ),
            auth,
        )

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `entering all six digits verifies automatically`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            coEvery { auth.verifyOtp("c1", "123456") } returns AuthResult.Success(Unit)
            val vm = viewModel()

            vm.onCodeChanged("123456")
            runCurrent()

            assertTrue(vm.uiState.value.verified)
            coVerify(exactly = 1) { auth.verifyOtp("c1", "123456") }
        }

    @Test
    fun `wrong code shows an error and clears the field for another try`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            coEvery { auth.verifyOtp(any(), any()) } returns AuthResult.Failure(AuthError.InvalidCode)
            val vm = viewModel()

            vm.onCodeChanged("000000")
            runCurrent()

            assertEquals(AuthError.InvalidCode, vm.uiState.value.error)
            assertEquals("", vm.uiState.value.code)
            assertFalse(vm.uiState.value.verified)
        }

    @Test
    fun `non digits are dropped and partial codes do not verify`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val vm = viewModel()

            vm.onCodeChanged("12ab3")
            runCurrent()

            assertEquals("123", vm.uiState.value.code)
            coVerify(exactly = 0) { auth.verifyOtp(any(), any()) }
        }

    @Test
    fun `resend unlocks after the countdown and restarts it`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            coEvery { auth.resendOtp("c1") } returns
                AuthResult.Success(OtpChallenge("c1", "+91 98••• ••210", resendAfterSeconds = 3))
            val vm = viewModel()
            runCurrent()
            assertFalse(vm.uiState.value.canResend)

            advanceTimeBy(3_001)
            assertEquals(0, vm.uiState.value.secondsUntilResend)
            assertTrue(vm.uiState.value.canResend)

            vm.onResend()
            runCurrent()
            assertEquals(3, vm.uiState.value.secondsUntilResend)
            assertFalse(vm.uiState.value.canResend)
        }
}
