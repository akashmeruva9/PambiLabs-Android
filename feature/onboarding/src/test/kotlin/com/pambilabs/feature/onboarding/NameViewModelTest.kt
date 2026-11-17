package com.pambilabs.feature.onboarding

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NameViewModelTest {
    private val account = mockk<AccountRepository>()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `needs at least two visible characters`() {
        val vm = NameViewModel(account)
        vm.onNameChanged(" A ")
        assertFalse(vm.uiState.value.canContinue)
        vm.onNameChanged("Asha")
        assertTrue(vm.uiState.value.canContinue)
    }

    @Test
    fun `name is trimmed before saving`() {
        coEvery { account.saveName(any()) } returns AuthResult.Success(Unit)
        val vm = NameViewModel(account)
        vm.onNameChanged("  Asha  ")

        vm.onContinue()

        coVerify { account.saveName("Asha") }
        assertTrue(vm.uiState.value.saved)
    }

    @Test
    fun `failure keeps the user on the screen with an error`() {
        coEvery { account.saveName(any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = NameViewModel(account)
        vm.onNameChanged("Asha")

        vm.onContinue()

        assertFalse(vm.uiState.value.saved)
        assertEquals(AuthError.Network, vm.uiState.value.error)
    }

    @Test
    fun `length is capped`() {
        val vm = NameViewModel(account)
        vm.onNameChanged("a".repeat(100))
        assertEquals(NameUiState.MAX_LENGTH, vm.uiState.value.name.length)
    }
}
