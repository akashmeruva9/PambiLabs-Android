package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.review.ReviewOpen
import com.pambilabs.core.data.review.ReviewPass
import com.pambilabs.core.data.review.ReviewRepository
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
}
