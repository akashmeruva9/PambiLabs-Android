package com.pambilabs.feature.settings

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.SavedUpi
import com.pambilabs.core.data.account.UpiApp
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentsViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun account(saved: SavedUpi? = null) =
        mockk<AccountRepository>(relaxed = true) {
            coEvery { upi() } returns AuthResult.Success(saved)
        }

    @Test
    fun `with nothing saved the form opens at once and picking an app suggests its handle`() =
        runTest {
            val vm = PaymentsViewModel(account())
            assertTrue(vm.uiState.value.editing)
            vm.onUpiIdChanged("9876543210")
            vm.onAppChosen(UpiApp.PhonePe)
            assertEquals("9876543210@ybl", vm.uiState.value.upiId)
            // A handle the user typed is never replaced.
            vm.onUpiIdChanged("asha@okicici")
            vm.onAppChosen(UpiApp.Paytm)
            assertEquals("asha@okicici", vm.uiState.value.upiId)
        }

    @Test
    fun `a bad id is explained and never sent`() =
        runTest {
            val repo = account()
            val vm = PaymentsViewModel(repo)
            vm.onUpiIdChanged("asha")
            vm.onSave()
            assertTrue(vm.uiState.value.showFormatError)
            coVerify(exactly = 0) { repo.saveUpi(any(), any()) }
        }

    @Test
    fun `saving shows the masked id and closes the form`() =
        runTest {
            val repo = account()
            coEvery { repo.saveUpi("asha@ybl", UpiApp.PhonePe) } returns
                AuthResult.Success(SavedUpi("as•••@ybl", UpiApp.PhonePe))
            val vm = PaymentsViewModel(repo)
            vm.onUpiIdChanged("asha@ybl")
            vm.onSave()
            val s = vm.uiState.value
            assertEquals("as•••@ybl", s.saved?.masked)
            assertFalse(s.editing)
            assertEquals("", s.upiId)
        }

    @Test
    fun `a failed save keeps what was typed and says why`() =
        runTest {
            val repo = account()
            coEvery { repo.saveUpi(any(), any()) } returns AuthResult.Failure(AuthError.Network)
            val vm = PaymentsViewModel(repo)
            vm.onUpiIdChanged("asha@ybl")
            vm.onSave()
            assertEquals(AuthError.Network, vm.uiState.value.saveError)
            assertEquals("asha@ybl", vm.uiState.value.upiId)
        }

    @Test
    fun `removing asks first and then forgets it`() =
        runTest {
            val repo = account(SavedUpi("as•••@ybl", UpiApp.PhonePe))
            coEvery { repo.deleteUpi() } returns AuthResult.Success(Unit)
            val vm = PaymentsViewModel(repo)
            assertFalse(vm.uiState.value.editing)
            vm.onRemoveClicked()
            assertTrue(vm.uiState.value.confirmingRemove)
            vm.onRemoveConfirmed()
            assertNull(vm.uiState.value.saved)
            coVerify { repo.deleteUpi() }
        }
}
