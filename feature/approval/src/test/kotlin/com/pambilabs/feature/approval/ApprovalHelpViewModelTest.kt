package com.pambilabs.feature.approval

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.OtherPerson
import com.pambilabs.core.data.family.WaitingTasksRepository
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.data.voice.LocalSpeaker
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
class ApprovalHelpViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val tasks = mockk<TaskRepository>()
    private val waiting = mockk<WaitingTasksRepository> { coEvery { backendTaskId("m1") } returns "task-1" }
    private val speaker = mockk<LocalSpeaker>(relaxed = true)
    private val riya =
        FamilyLink(
            "fam-1",
            LinkRole.Owner,
            LinkState.Active,
            "qr",
            OtherPerson("Riya", null, null),
            "",
            setOf("alerts.help"),
            null,
            null,
            null,
            null,
            null,
            null,
            emptySet(),
        )
    private val family =
        mockk<FamilyRepository> {
            coEvery { links() } returns FamilyResult.Success(listOf(riya))
        }

    private fun vm() = ApprovalHelpViewModel(SavedStateHandle(mapOf("taskId" to "m1")), tasks, waiting, family, speaker)

    @Test
    fun `ask names the helper and asks about this task by its backend id`() {
        coEvery { family.askForHelp(null, "task-1", null) } returns FamilyResult.Success(1)
        val vm = vm()
        assertEquals("Riya", vm.uiState.value.helper)
        vm.onAskFamily()
        assertEquals(ApprovalHelpNotice.Asked(1), vm.uiState.value.notice)
    }

    @Test
    fun `with no helper it says so, and nothing is paid`() {
        coEvery { family.askForHelp(any(), any(), any()) } returns FamilyResult.Failure(FamilyError.NoHelpers)
        val vm = vm()
        vm.onAskFamily()
        assertEquals(ApprovalHelpNotice.NoHelpers, vm.uiState.value.notice)
        coVerify(exactly = 0) { tasks.approve(any(), any(), any()) }
    }

    @Test
    fun `don't pay stops the task and never approves`() {
        coEvery { tasks.cancel("m1") } returns SendResult.Delivered
        val vm = vm()
        vm.onDecline()
        assertTrue(vm.uiState.value.declined)
        coVerify(exactly = 0) { tasks.approve(any(), any(), any()) }
    }

    @Test
    fun `don't pay offline stays and says so`() {
        coEvery { tasks.cancel("m1") } returns SendResult.Retryable
        val vm = vm()
        vm.onDecline()
        assertFalse(vm.uiState.value.declined)
        assertEquals(ApprovalHelpNotice.Offline, vm.uiState.value.notice)
    }
}
