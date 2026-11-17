package com.pambilabs.feature.task

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.task.TaskDetail
import com.pambilabs.core.data.task.TaskRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class TaskViewModelTest {
    private val task =
        MutableStateFlow<TaskDetail?>(TaskDetail("t1", "Order food", TaskStatus.Working, emptyList(), null))
    private val tasks =
        mockk<TaskRepository> {
            every { task("t1") } returns task
        }

    private fun viewModel() = TaskViewModel(SavedStateHandle(mapOf("taskId" to "t1")), tasks)

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `shows the live task`() =
        runTest {
            viewModel().uiState.test {
                val state = expectMostRecentItem()
                assertEquals("Order food", state.task?.title)
                assertTrue(state.isLoaded)
            }
        }

    @Test
    fun `choosing an option is sent once to the repository`() =
        runTest {
            coEvery { tasks.chooseOption("t1", "o2") } returns SendResult.Delivered
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.onChoose("o2")
                assertFalse(expectMostRecentItem().isActing)
            }
            coVerify(exactly = 1) { tasks.chooseOption("t1", "o2") }
        }

    @Test
    fun `a failed action shows a problem the user can act on`() =
        runTest {
            coEvery { tasks.cancel("t1") } returns SendResult.Retryable
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.onCancel()
                assertEquals(TaskProblem.CouldNotSend, expectMostRecentItem().problem)
                vm.onProblemDismissed()
                assertNull(expectMostRecentItem().problem)
            }
        }

    @Test
    fun `an unsafe payment link is refused and reported`() =
        runTest {
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                assertFalse(vm.isPaymentLinkSafe("https://evil.example"))
                assertEquals(TaskProblem.BadPaymentLink, expectMostRecentItem().problem)
            }
        }

    @Test
    fun `a safe payment link passes`() {
        assertTrue(viewModel().isPaymentLinkSafe("upi://pay?pa=a%40b&am=1.00"))
    }

    @Test
    fun `no UPI app is reported`() =
        runTest {
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.onNoUpiApp()
                assertEquals(TaskProblem.NoUpiApp, expectMostRecentItem().problem)
            }
        }
}
