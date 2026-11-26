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
    fun `a save goes ahead only after the user confirms`() =
        runTest {
            answer(BiometricResult.Success)
            val vm = VaultViewModel(authenticator)

            assertTrue(vm.confirm(activity, "t", null))
            assertNull(vm.uiState.value.problem)
        }

    @Test
    fun `cancelling stops the save without an error`() =
        runTest {
            answer(BiometricResult.Canceled)
            val vm = VaultViewModel(authenticator)

            assertFalse(vm.confirm(activity, "t", null))
            assertNull(vm.uiState.value.problem)
        }

    @Test
    fun `no screen lock stops the save and says why, once`() =
        runTest {
            answer(BiometricResult.Unavailable)
            val vm = VaultViewModel(authenticator)

            assertFalse(vm.confirm(activity, "t", null))
            assertEquals(BiometricResult.Unavailable, vm.uiState.value.problem)

            vm.onProblemShown()
            assertNull(vm.uiState.value.problem)
        }
}
