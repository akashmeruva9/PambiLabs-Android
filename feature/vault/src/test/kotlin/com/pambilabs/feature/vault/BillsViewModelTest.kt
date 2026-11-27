package com.pambilabs.feature.vault

import com.pambilabs.core.data.bills.Bill
import com.pambilabs.core.data.bills.BillSource
import com.pambilabs.core.data.bills.BillStatus
import com.pambilabs.core.data.bills.BillsRepository
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsResult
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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class BillsViewModelTest {
    private fun bill(
        id: String,
        biller: String,
        due: LocalDate?,
    ) = Bill(id, biller, "••1234", 124_000, "₹1,240", due, "Nov 2026", BillSource.Gmail, BillStatus.Open, null)

    private val power = bill("b1", "BESCOM", LocalDate.of(2026, 12, 1))
    private val phone = bill("b2", "Airtel", LocalDate.of(2026, 12, 5))
    private val water = bill("b3", "BWSSB", null)

    private val repository =
        mockk<BillsRepository> {
            coEvery { bills(any()) } returns ConnectionsResult.Success(listOf(power, phone, water))
            coEvery { setStatus(any(), any(), any()) } answers {
                ConnectionsResult.Success(power.copy(id = secondArg(), status = thirdArg()))
            }
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun loaded() = BillsViewModel(repository).also { it.refresh() }

    @Test
    fun `nothing is read until the screen is shown, then the open bills in the backend's order`() {
        val vm = BillsViewModel(repository)
        assertFalse(vm.uiState.value.bills.loaded)

        vm.refresh()

        assertEquals(listOf(power, phone, water), vm.uiState.value.bills.items)
        assertTrue(vm.uiState.value.bills.loaded)
    }

    @Test
    fun `bills already closed elsewhere are not shown`() {
        coEvery { repository.bills(any()) } returns
            ConnectionsResult.Success(listOf(power, phone.copy(status = BillStatus.Paid)))

        assertEquals(
            listOf(power),
            loaded()
                .uiState.value.bills.items,
        )
    }

    @Test
    fun `a list that cannot be read says why and can be tried again`() {
        coEvery { repository.bills(any()) } returns ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()
        assertEquals(ConnectionsError.Network, vm.uiState.value.bills.error)

        coEvery { repository.bills(any()) } returns ConnectionsResult.Success(listOf(power))
        vm.refresh()

        assertNull(vm.uiState.value.bills.error)
        assertEquals(listOf(power), vm.uiState.value.bills.items)
    }

    @Test
    fun `marking a bill paid takes it off the list and offers Undo`() {
        val vm = loaded()

        vm.onMarkPaid(power)

        assertEquals(listOf(phone, water), vm.uiState.value.bills.items)
        assertEquals(BillUndo(power, BillStatus.Paid), vm.uiState.value.undo)
        coVerify { repository.setStatus(any(), "b1", BillStatus.Paid) }
    }

    @Test
    fun `dismissing a bill takes it off the list and offers Undo`() {
        val vm = loaded()

        vm.onDismiss(phone)

        assertEquals(listOf(power, water), vm.uiState.value.bills.items)
        assertEquals(BillUndo(phone, BillStatus.Dismissed), vm.uiState.value.undo)
        coVerify { repository.setStatus(any(), "b2", BillStatus.Dismissed) }
    }

    @Test
    fun `undo reopens the bill in due-date order`() {
        coEvery { repository.setStatus(any(), "b2", BillStatus.Open) } returns
            ConnectionsResult.Success(phone)
        val vm = loaded()
        vm.onMarkPaid(phone)

        vm.onUndo()

        assertEquals(listOf(power, phone, water), vm.uiState.value.bills.items)
        assertNull(vm.uiState.value.undo)
        coVerify { repository.setStatus(any(), "b2", BillStatus.Open) }
    }

    @Test
    fun `a refused change puts the bill back and says why`() {
        coEvery { repository.setStatus(any(), "b1", BillStatus.Paid) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = loaded()

        vm.onMarkPaid(power)

        assertEquals(listOf(power, phone, water), vm.uiState.value.bills.items)
        assertEquals(ConnectionsError.Network, vm.uiState.value.message)
        assertNull(vm.uiState.value.undo)
        assertTrue(
            vm.uiState.value.busyIds
                .isEmpty(),
        )
        vm.onMessageShown()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `a retry after no answer reuses its key, and a later change gets a new one`() {
        val keys = mutableListOf<String>()
        coEvery { repository.setStatus(capture(keys), "b1", BillStatus.Paid) } returnsMany
            listOf(
                ConnectionsResult.Failure(ConnectionsError.Network),
                ConnectionsResult.Success(power.copy(status = BillStatus.Paid)),
                ConnectionsResult.Success(power.copy(status = BillStatus.Paid)),
            )
        val vm = loaded()

        vm.onMarkPaid(power)
        vm.onMarkPaid(power)
        vm.onMarkPaid(power)

        assertEquals(keys[0], keys[1])
        assertNotEquals(keys[1], keys[2])
    }

    @Test
    fun `a bill gone elsewhere is not an error, the list is read again`() {
        coEvery { repository.setStatus(any(), "b1", BillStatus.Paid) } returns
            ConnectionsResult.Failure(ConnectionsError.NotFound)
        val vm = loaded()

        vm.onMarkPaid(power)

        assertNull(vm.uiState.value.message)
        coVerify(exactly = 2) { repository.bills(any()) }
    }
}
