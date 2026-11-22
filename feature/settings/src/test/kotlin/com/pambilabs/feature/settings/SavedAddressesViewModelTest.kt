package com.pambilabs.feature.settings

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.SavedPlace
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.location.AddressGuess
import com.pambilabs.core.data.location.AddressLookup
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
class SavedAddressesViewModelTest {
    private val home = SavedPlace("Home", "12 MG Road", "Pune", "411001", id = "p1", pinned = true)
    private val account =
        mockk<AccountRepository>(relaxed = true) {
            coEvery { places() } returns AuthResult.Success(listOf(home))
        }

    private val lookup = mockk<AddressLookup>()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun fill(vm: SavedAddressesViewModel) {
        vm.onAddClicked("Home")
        vm.onLineChanged("14 Brigade Road, Shivajinagar")
        vm.onCityChanged("Bengaluru")
        vm.onPincodeChanged("560001")
    }

    @Test
    fun `the saved addresses are listed when the screen opens`() {
        val vm = SavedAddressesViewModel(account, lookup)

        assertEquals(listOf(home), vm.uiState.value.places)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `a list that cannot be read says so and can be tried again`() {
        coEvery { account.places() } returns AuthResult.Failure(AuthError.Network)
        val vm = SavedAddressesViewModel(account, lookup)
        assertEquals(AuthError.Network, vm.uiState.value.loadError)

        coEvery { account.places() } returns AuthResult.Success(listOf(home))
        vm.load()

        assertNull(vm.uiState.value.loadError)
        assertEquals(1, vm.uiState.value.places.size)
    }

    @Test
    fun `saving needs a real address and a six digit pin code`() {
        val vm = SavedAddressesViewModel(account, lookup)
        fill(vm)
        assertTrue(
            vm.uiState.value.form!!
                .canSave,
        )

        vm.onPincodeChanged("56000")
        assertFalse(
            vm.uiState.value.form!!
                .canSave,
        )
        vm.onPincodeChanged("060001")
        assertFalse(
            vm.uiState.value.form!!
                .canSave,
            "a PIN code never starts with 0",
        )
        vm.onPincodeChanged("56a0001")
        assertEquals(
            "560001",
            vm.uiState.value.form!!
                .pincode,
            "only digits are kept",
        )
        vm.onLineChanged("x")
        assertFalse(
            vm.uiState.value.form!!
                .canSave,
        )
    }

    @Test
    fun `a new address is saved with the choice to pin it here, then the list is read again`() {
        coEvery { account.savePlace(any(), any()) } returns AuthResult.Success(Unit)
        val vm = SavedAddressesViewModel(account, lookup)
        fill(vm)
        assertTrue(
            vm.uiState.value.form!!
                .pinHere,
            "pinning is offered by default",
        )

        vm.onSave()

        coVerify {
            account.savePlace(SavedPlace("Home", "14 Brigade Road, Shivajinagar", "Bengaluru", "560001"), true)
        }
        assertNull(vm.uiState.value.form)
        coVerify(exactly = 2) { account.places() }
    }

    @Test
    fun `pinning can be switched off, and a failed save keeps the form`() {
        coEvery { account.savePlace(any(), any()) } returns AuthResult.Failure(AuthError.Network)
        val vm = SavedAddressesViewModel(account, lookup)
        fill(vm)
        vm.onPinHereChanged(false)

        vm.onSave()

        coVerify { account.savePlace(any(), false) }
        assertEquals(
            AuthError.Network,
            vm.uiState.value.form!!
                .error,
        )
        assertFalse(
            vm.uiState.value.form!!
                .isSaving,
        )
    }

    @Test
    fun `removing asks first, then deletes and reloads`() {
        coEvery { account.deletePlace(any()) } returns AuthResult.Success(Unit)
        val vm = SavedAddressesViewModel(account, lookup)
        vm.onRemoveClicked(home)
        assertEquals(home, vm.uiState.value.removing)
        vm.onRemoveDismissed()
        coVerify(exactly = 0) { account.deletePlace(any()) }

        vm.onRemoveClicked(home)
        vm.onRemoveConfirmed()

        coVerify { account.deletePlace("p1") }
        assertNull(vm.uiState.value.removing)
        coVerify(exactly = 2) { account.places() }
    }

    @Test
    fun `the empty fields are filled from where the phone is, and what was typed stays`() {
        coEvery { lookup.here() } returns AddressGuess("12, MG Road, Indiranagar", "Bengaluru", "560038")
        val vm = SavedAddressesViewModel(account, lookup)
        vm.onAddClicked("Home")
        vm.onCityChanged("Mysuru")

        vm.prefillFromLocation()

        val form = vm.uiState.value.form!!
        assertEquals("12, MG Road, Indiranagar", form.line)
        assertEquals("Mysuru", form.city, "the user's own city is not overwritten")
        assertEquals("560038", form.pincode)
        assertEquals(Prefill.Filled, form.prefill)
        assertFalse(form.isPrefilling)
        assertTrue(form.canSave)
    }

    @Test
    fun `when nothing is found the form says so and stays empty to type in`() {
        coEvery { lookup.here() } returns null
        val vm = SavedAddressesViewModel(account, lookup)
        vm.onAddClicked("Home")

        vm.prefillFromLocation()

        val form = vm.uiState.value.form!!
        assertEquals(Prefill.NotFound, form.prefill)
        assertEquals("", form.line)
        assertFalse(form.canSave)
    }

    @Test
    fun `there is nothing to fill when the form is not open`() {
        val vm = SavedAddressesViewModel(account, lookup)

        vm.prefillFromLocation()

        coVerify(exactly = 0) { lookup.here() }
    }
}
