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
}
