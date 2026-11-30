package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.review.HandBack
import com.pambilabs.core.data.review.Prefill
import com.pambilabs.core.data.review.ReviewOpen
import com.pambilabs.core.data.review.ReviewPass
import com.pambilabs.core.data.review.ReviewRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {
    private val repo = mockk<ReviewRepository>()
    private val pass = ReviewPass("https://blinkit.com/checkout", "blinkit.com", emptyList(), emptyMap())

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = ReviewViewModel(SavedStateHandle(mapOf("taskId" to "t1")), repo)

    @Test
    fun `the page opens, and closing it tells the backend`() =
        runTest {
            coEvery { repo.open("t1") } returns ReviewOpen.Ready(pass)
            coEvery { repo.close("t1") } returns true
            val vm = vm()
            assertEquals(ReviewUiState.Ready(pass), vm.uiState.value)
            vm.onClose()
            coVerify(exactly = 1) { repo.close("t1") }
            assertEquals(ReviewUiState.Finished, vm.uiState.value)
        }

    @Test
    fun `a closed review says so, and a failed close can be retried`() =
        runTest {
            coEvery { repo.open("t1") } returns ReviewOpen.Closed
            assertEquals(ReviewUiState.Closed, vm().uiState.value)

            coEvery { repo.open("t1") } returns ReviewOpen.Ready(pass)
            coEvery { repo.close("t1") } returns false
            val vm = vm()
            vm.onClose()
            assertTrue((vm.uiState.value as ReviewUiState.Ready).failed)
        }

    @Test
    fun `the number the page showed goes with the close`() =
        runTest {
            coEvery { repo.open("t1") } returns ReviewOpen.Ready(pass)
            coEvery { repo.close("t1", "DARPG/E/2026/0004567") } returns true
            val vm = vm()
            vm.onClose("DARPG/E/2026/0004567")
            coVerify(exactly = 1) { repo.close("t1", "DARPG/E/2026/0004567") }
            assertEquals(ReviewUiState.Finished, vm.uiState.value)
        }

    private val takeoverPass =
        ReviewPass(
            "https://www.bills.example/pay",
            "www.bills.example",
            emptyList(),
            emptyMap(),
            instruction = "Solve the sum, then tap Done.",
            prefill = listOf(Prefill("#ltscno", "30621645")),
        )

    private fun takeoverVm() = ReviewViewModel(SavedStateHandle(mapOf("taskId" to "t1", "takeover" to true)), repo)

    private val back = HandBack("https://www.bills.example/bill", listOf("sid" to "s1"), emptyMap())

    @Test
    fun `a take-over opens its own pass, and Done hands the page back`() =
        runTest {
            coEvery { repo.openTakeover("t1") } returns ReviewOpen.Ready(takeoverPass)
            coEvery { repo.handBack("t1", back, any()) } returns true
            val vm = takeoverVm()
            assertTrue(vm.takeover)
            assertEquals(ReviewUiState.Ready(takeoverPass), vm.uiState.value)
            coVerify(exactly = 0) { repo.open(any()) }

            vm.onDone(back)
            coVerify(exactly = 1) { repo.handBack("t1", back, any()) }
            coVerify(exactly = 0) { repo.close(any(), any()) }
            assertEquals(ReviewUiState.Finished, vm.uiState.value)
        }

    @Test
    fun `a failed Done can be tried again with the same key`() =
        runTest {
            val keys = mutableListOf<String>()
            val key = slot<String>()
            coEvery { repo.openTakeover("t1") } returns ReviewOpen.Ready(takeoverPass)
            coEvery { repo.handBack("t1", back, capture(key)) } answers {
                keys += key.captured
                false
            }
            val vm = takeoverVm()
            vm.onDone(back)
            val failed = vm.uiState.value as ReviewUiState.Ready
            assertTrue(failed.failed)
            assertFalse(failed.sending)

            coEvery { repo.handBack("t1", back, capture(key)) } answers {
                keys += key.captured
                true
            }
            vm.onDone(back)
            assertEquals(ReviewUiState.Finished, vm.uiState.value)
            assertEquals(2, keys.size)
            assertEquals(keys[0], keys[1])
        }

    @Test
    fun `a take-over that is no longer waiting says so`() =
        runTest {
            coEvery { repo.openTakeover("t1") } returns ReviewOpen.Closed
            assertEquals(ReviewUiState.Closed, takeoverVm().uiState.value)
            coEvery { repo.openTakeover("t1") } returns ReviewOpen.Offline
            assertEquals(ReviewUiState.Offline, takeoverVm().uiState.value)
        }
}
