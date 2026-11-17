package com.pambilabs.feature.approval

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.account.DeviceRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.task.ApprovalItem
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.data.task.TaskDetail
import com.pambilabs.core.data.task.TaskPrompt
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import com.pambilabs.core.security.DeviceKeyInfo
import com.pambilabs.core.security.DeviceKeyInvalidatedException
import com.pambilabs.core.security.DeviceKeyManager
import com.pambilabs.core.security.SignResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.security.Signature

@OptIn(ExperimentalCoroutinesApi::class)
class ApprovalViewModelTest {
    private val request =
        ApprovalRequest(
            approvalId = "a1",
            taskId = "t1",
            merchant = "Swiggy",
            items = listOf(ApprovalItem("Biryani", 1, 34_900)),
            totalMinor = 34_900,
            address = "Home",
            etaMinutes = 30,
            cancellationNote = null,
        )
    private val task = MutableStateFlow<TaskDetail?>(detail(TaskPrompt.Approval(request)))
    private val tasks = mockk<TaskRepository> { every { task("t1") } returns task }
    private val signature = mockk<Signature>()
    private val deviceKey =
        mockk<DeviceKeyManager>(relaxed = true) {
            every { ensureKey() } returns DeviceKeyInfo("pub", isHardwareBacked = true, isStrongBox = false)
            every { newSigningSignature() } returns signature
        }
    private val devices =
        mockk<DeviceRepository> {
            coEvery { registerDevice(any(), any()) } returns
                AuthResult.Success(Unit)
        }
    private val authenticator = mockk<BiometricAuthenticator>()
    private val activity = mockk<FragmentActivity>()

    private fun detail(prompt: TaskPrompt?) = TaskDetail("t1", "Order food", TaskStatus.NeedsYou, emptyList(), prompt)

    private fun viewModel() =
        ApprovalViewModel(SavedStateHandle(mapOf("taskId" to "t1")), tasks, deviceKey, devices, authenticator)

    private fun signs(result: SignResult) {
        coEvery { authenticator.sign(activity, any(), any(), signature, any()) } returns result
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `approving signs exactly the request on screen and sends the signature`() =
        runTest {
            signs(SignResult.Signed("c2lnbmVk"))
            coEvery { tasks.approve("t1", "a1", "c2lnbmVk") } returns SendResult.Delivered
            val vm = viewModel()
            vm.uiState.test {
                assertTrue(expectMostRecentItem().canApprove)

                vm.approve(activity, "t", "s")

                assertEquals(ApprovalPhase.Approved, expectMostRecentItem().phase)
            }
            coVerify {
                authenticator.sign(
                    activity,
                    any(),
                    any(),
                    signature,
                    match {
                        assertArrayEquals(request.signingPayload(), it)
                        true
                    },
                )
            }
            coVerify(exactly = 1) { tasks.approve("t1", "a1", "c2lnbmVk") }
        }

    @Test
    fun `cancelling the prompt sends nothing and shows no error`() =
        runTest {
            signs(SignResult.NotSigned(BiometricResult.Canceled))
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                val state = expectMostRecentItem()
                assertEquals(ApprovalPhase.Review, state.phase)
                assertNull(state.problem)
            }
            coVerify(exactly = 0) { tasks.approve(any(), any(), any()) }
        }

    @Test
    fun `a phone without a screen lock cannot approve`() =
        runTest {
            signs(SignResult.NotSigned(BiometricResult.Unavailable))
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                assertEquals(ApprovalProblem.NoScreenLock, expectMostRecentItem().problem)
            }
            coVerify(exactly = 0) { tasks.approve(any(), any(), any()) }
        }

    @Test
    fun `a network failure keeps the approval open to retry`() =
        runTest {
            signs(SignResult.Signed("sig"))
            coEvery { tasks.approve(any(), any(), any()) } returns SendResult.Retryable
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                val state = expectMostRecentItem()
                assertEquals(ApprovalProblem.CouldNotSend, state.problem)
                assertTrue(state.canApprove)
            }
        }

    @Test
    fun `a rejected approval says nothing was charged`() =
        runTest {
            signs(SignResult.Signed("sig"))
            coEvery { tasks.approve(any(), any(), any()) } returns SendResult.Rejected
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                assertEquals(ApprovalProblem.NoLongerValid, expectMostRecentItem().problem)
            }
        }

    @Test
    fun `changed fingerprints renew and register the device key`() =
        runTest {
            every { deviceKey.newSigningSignature() } throws DeviceKeyInvalidatedException(RuntimeException())
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                assertEquals(ApprovalProblem.KeyRenewed, expectMostRecentItem().problem)
            }
            verify { deviceKey.deleteKey() }
            coVerify { devices.registerDevice("pub", true) }
            coVerify(exactly = 0) { tasks.approve(any(), any(), any()) }
        }

    @Test
    fun `an approval cannot be sent twice`() =
        runTest {
            signs(SignResult.Signed("sig"))
            coEvery { tasks.approve(any(), any(), any()) } returns SendResult.Delivered
            val vm = viewModel()
            vm.uiState.test {
                expectMostRecentItem()
                vm.approve(activity, "t", "s")
                vm.approve(activity, "t", "s")
                expectMostRecentItem()
            }
            coVerify(exactly = 1) { tasks.approve(any(), any(), any()) }
        }

    @Test
    fun `when the task stops waiting for approval the user cannot approve a stale one`() =
        runTest {
            val vm = viewModel()
            vm.uiState.test {
                assertTrue(expectMostRecentItem().canApprove)

                task.value = detail(null)

                val state = expectMostRecentItem()
                assertFalse(state.canApprove)
                assertEquals(ApprovalProblem.NoLongerValid, state.problem)
            }
        }
}
