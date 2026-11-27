package com.pambilabs.feature.health

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.core.data.health.ReminderPlan
import com.pambilabs.core.data.health.ReminderProposal
import com.pambilabs.core.data.health.SkipReason
import com.pambilabs.core.data.health.SkippedLine
import com.pambilabs.core.data.health.Timing
import com.pambilabs.feature.health.reminders.MedicineReminders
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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleViewModelTest {
    private val repository = mockk<HealthRepository>(relaxed = true)
    private val reminders = mockk<MedicineReminders>(relaxed = true)
    private val start = LocalDate.of(2026, 11, 27)

    private fun proposal(
        line: Int,
        vararg times: String,
    ) = ReminderProposal(
        line,
        "Med $line",
        "10 mg",
        "1 tablet",
        Timing.AfterFood,
        times.map(LocalTime::parse),
        start,
        start.plusDays(9),
    )

    private fun course(
        id: String,
        line: Int,
        paused: Boolean = false,
    ) = MedicineCourse(id, "rx-1", line, "Med $line", null, null, null, listOf(LocalTime.of(8, 0)), start, null, paused)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { reminders.sync() } returns HealthResult.Success(emptyList())
        coEvery { repository.reminderPlan("rx-1") } returns
            HealthResult.Success(
                ReminderPlan(
                    listOf(proposal(1, "08:00", "21:00"), proposal(2, "14:00")),
                    listOf(SkippedLine(3, SkipReason.AsNeeded)),
                ),
            )
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(id: String? = "rx-1") =
        ScheduleViewModel(SavedStateHandle(mapOf("prescriptionId" to id)), repository, reminders)

    @Test
    fun `the proposed times show, and nothing is scheduled until the user turns them on`() =
        runTest {
            val vm = vm()

            assertEquals(
                listOf(1, 2),
                vm.uiState.value.proposals
                    .map { it.proposal.line },
            )
            assertEquals(
                SkipReason.AsNeeded,
                vm.uiState.value.skipped
                    .single()
                    .why,
            )
            coVerify(exactly = 0) { repository.addMedicine(any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `edited times are sent per line, each with its own key, and the alarms follow`() =
        runTest {
            val keys = mutableListOf<String>()
            coEvery { repository.addMedicine(any(), any(), any(), any(), any(), any()) } answers {
                keys += firstArg<String>()
                HealthResult.Success(course("med-${keys.size}", arg(2)))
            }
            val vm = vm()

            vm.onTimeChanged(1, 0, LocalTime.of(7, 30))
            vm.onTimeAdded(2, LocalTime.of(22, 0))
            vm.onTurnOn()

            coVerify {
                repository.addMedicine(
                    any(),
                    "rx-1",
                    1,
                    listOf(LocalTime.of(7, 30), LocalTime.of(21, 0)),
                    start,
                    start.plusDays(9),
                )
            }
            coVerify {
                repository.addMedicine(
                    any(),
                    "rx-1",
                    2,
                    listOf(LocalTime.of(14, 0), LocalTime.of(22, 0)),
                    start,
                    start.plusDays(9),
                )
            }
            assertEquals(2, keys.toSet().size)
            coVerify(atLeast = 2) { reminders.sync() }
            assertTrue(vm.uiState.value.remindersSet)
            assertTrue(
                vm.uiState.value.proposals
                    .isEmpty(),
            )
        }

    @Test
    fun `a line the user turned off is not sent`() =
        runTest {
            coEvery { repository.addMedicine(any(), any(), any(), any(), any(), any()) } returns
                HealthResult.Success(course("m", 1))
            val vm = vm()

            vm.onIncludeChanged(2, false)
            vm.onTurnOn()

            coVerify(exactly = 1) { repository.addMedicine(any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `a failed line keeps its key for the retry and stays on screen`() =
        runTest {
            val keys = mutableListOf<String>()
            coEvery { repository.addMedicine(any(), any(), 1, any(), any(), any()) } answers {
                keys += firstArg<String>()
                HealthResult.Failure(HealthError.Network)
            }
            coEvery { repository.addMedicine(any(), any(), 2, any(), any(), any()) } returns
                HealthResult.Success(course("m", 2))
            val vm = vm()

            vm.onTurnOn()
            assertEquals(HealthError.Network, vm.uiState.value.message)
            assertEquals(
                listOf(1),
                vm.uiState.value.proposals
                    .map { it.proposal.line },
            )
            assertFalse(vm.uiState.value.remindersSet)

            vm.onTurnOn()
            assertEquals(2, keys.size)
            assertEquals(keys[0], keys[1])
        }

    @Test
    fun `lines that already have reminders are not offered again`() =
        runTest {
            coEvery { reminders.sync() } returns HealthResult.Success(listOf(course("med-1", 1)))

            assertEquals(
                listOf(2),
                vm()
                    .uiState.value.proposals
                    .map { it.proposal.line },
            )
        }

    @Test
    fun `409 prescription_not_confirmed on the proposals says so plainly`() =
        runTest {
            coEvery { repository.reminderPlan("rx-1") } returns HealthResult.Failure(HealthError.NotConfirmed)

            val vm = vm()

            assertEquals(HealthError.NotConfirmed, vm.uiState.value.message)
            assertNotEquals(0, HealthError.NotConfirmed.messageRes())
        }

    @Test
    fun `pausing and deleting go to the server and the alarms follow`() =
        runTest {
            val c = course("med-1", 1)
            coEvery { reminders.sync() } returns HealthResult.Success(listOf(c))
            coEvery { repository.setPaused("med-1", true) } returns HealthResult.Success(c.copy(paused = true))
            coEvery { repository.deleteMedicine("med-1") } returns HealthResult.Success(Unit)
            val vm = vm(null)

            vm.onPausedChanged(c, true)
            coVerify { repository.setPaused("med-1", true) }

            vm.onDeleteClicked(c)
            assertEquals(c, vm.uiState.value.confirmingDelete)
            coVerify(exactly = 0) { repository.deleteMedicine(any()) }
            vm.onDeleteConfirmed()
            coVerify { repository.deleteMedicine("med-1") }
            coVerify(atLeast = 3) { reminders.sync() }
        }
}
