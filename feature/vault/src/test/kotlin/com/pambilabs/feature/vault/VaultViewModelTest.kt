package com.pambilabs.feature.vault

import androidx.fragment.app.FragmentActivity
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VaultViewModelTest {
    private val authenticator = mockk<BiometricAuthenticator>()
    private val activity = mockk<FragmentActivity>()

    private fun answer(result: BiometricResult) {
        coEvery { authenticator.authenticate(activity, any(), any()) } returns result
    }

    @Test
    fun `starts locked`() {
        assertFalse(VaultViewModel(authenticator).uiState.value.isUnlocked)
    }

    @Test
    fun `unlocks only after the user authenticates`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)

            vm.unlock(activity, "t", null)

            assertTrue(vm.uiState.value.isUnlocked)
        }

    @Test
    fun `cancelling keeps the vault locked without an error`() =
        runTest {
            answer(BiometricResult.Canceled)
            val vm = VaultViewModel(authenticator)

            vm.unlock(activity, "t", null)

            assertFalse(vm.uiState.value.isUnlocked)
            assertNull(vm.uiState.value.problem)
        }

    @Test
    fun `no screen lock keeps the vault closed and says why`() =
        runTest {
            answer(BiometricResult.Unavailable)
            val vm = VaultViewModel(authenticator)

            vm.unlock(activity, "t", null)

            assertFalse(vm.uiState.value.isUnlocked)
            assertEquals(BiometricResult.Unavailable, vm.uiState.value.problem)
        }

    @Test
    fun `lock puts the vault back behind authentication`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)
            vm.unlock(activity, "t", null)

            vm.lock()

            assertFalse(vm.uiState.value.isUnlocked)
        }

    @Test
    fun `leaving the app locks it`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)
            vm.unlock(activity, "t", null)

            vm.onAppStopped()

            assertFalse(vm.uiState.value.isUnlocked)
        }

    @Test
    fun `opening the file picker does not lock it, and the pick may be used`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)
            vm.unlock(activity, "t", null)

            vm.onPickerOpened(nowMillis = 1_000)
            vm.onAppStopped()

            assertTrue(vm.uiState.value.isUnlocked)
            assertTrue(vm.onPickerClosed(nowMillis = 5_000))
            vm.onAppStopped()
            assertFalse(vm.uiState.value.isUnlocked)
        }

    @Test
    fun `a pick after a long time away locks it and is dropped`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)
            vm.unlock(activity, "t", null)
            vm.onPickerOpened(nowMillis = 0)
            vm.onAppStopped()

            assertFalse(vm.onPickerClosed(nowMillis = VaultViewModel.PICKER_GRACE_MILLIS + 1))
            assertFalse(vm.uiState.value.isUnlocked)
        }

    @Test
    fun `a picker opened while locked gives no grace`() {
        val vm = VaultViewModel(authenticator)

        vm.onPickerOpened(nowMillis = 0)

        assertFalse(vm.onPickerClosed(nowMillis = 1))
    }
}
