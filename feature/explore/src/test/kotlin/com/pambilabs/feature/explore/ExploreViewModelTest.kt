package com.pambilabs.feature.explore

import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineChanges
import com.pambilabs.core.data.routines.RoutineRun
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutineSuggestion
import com.pambilabs.core.data.routines.RoutinesError
import com.pambilabs.core.data.routines.RoutinesRepository
import com.pambilabs.core.data.routines.RoutinesResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest {
    // Friday 27 Nov 2026, 10:00 in Kolkata.
    private val clock = Clock.fixed(Instant.parse("2026-11-27T04:30:00Z"), ZoneId.of("Asia/Kolkata"))
    private val milk =
        Routine(
            id = "r1",
            title = "Weekly milk",
            prompt = "Order 2 litres of milk",
            schedule = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), LocalTime.of(8, 0)),
            enabled = true,
            chatId = "c1",
            nextRunAt = Instant.parse("2026-11-30T02:30:00Z"),
            lastRunAt = null,
            lastStatus = null,
        )
    private val suggestion =
        RoutineSuggestion("Check PNR 1234567890", 3, null, RoutineSchedule.Daily(LocalTime.of(9, 0)))
    private val online = MutableStateFlow(true)
    private val network =
        object : NetworkMonitor {
            override val isOnline = online
        }
    private val repository =
        mockk<RoutinesRepository>(relaxed = true) {
            coEvery { routines() } returns RoutinesResult.Success(listOf(milk))
            coEvery { suggestions() } returns RoutinesResult.Success(listOf(suggestion))
            coEvery { run(any(), any()) } returns RoutinesResult.Success(RoutineRun("c1", started = true))
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun loaded() = ExploreViewModel(repository, network, clock).also { it.refresh() }

    @Test
    fun `refreshing reads the routines and suggestions`() {
        val state = loaded().uiState.value

        assertTrue(state.loaded)
        assertFalse(state.isLoading)
        assertEquals(listOf(milk), state.routines)
        assertEquals(listOf(suggestion), state.suggestions)
        assertEquals(LocalDate.of(2026, 11, 27), state.today)
    }

    @Test
    fun `a failed first read shows the error, and coming back online reads again`() {
        coEvery { repository.routines() } returns RoutinesResult.Failure(RoutinesError.Network)
        online.value = false
        val vm = loaded()
        assertEquals(RoutinesError.Network, vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.isOffline)
        assertFalse(vm.uiState.value.loaded)

        coEvery { repository.routines() } returns RoutinesResult.Success(listOf(milk))
        online.value = true

        assertNull(vm.uiState.value.loadError)
        assertEquals(listOf(milk), vm.uiState.value.routines)
        assertFalse(vm.uiState.value.isOffline)
    }

    @Test
    fun `running marks the routine running and offers its chat`() {
        val vm = loaded()

        vm.onRun(milk)

        val state = vm.uiState.value
        assertEquals(RoutineStatus.Running, state.routines.single().lastStatus)
        assertEquals(ExploreMessage.Started("Weekly milk", "c1"), state.message)
        assertTrue(state.starting.isEmpty())
    }

    @Test
    fun `a run skipped for today's limit is a plain message and does not mark it running`() {
        coEvery { repository.run(any(), any()) } returns RoutinesResult.Success(RoutineRun("c1", started = false))
        val vm = loaded()

        vm.onRun(milk)

        assertNull(
            vm.uiState.value.routines
                .single()
                .lastStatus,
        )
        assertEquals(ExploreMessage.LimitReached("Weekly milk"), vm.uiState.value.message)
    }

    @Test
    fun `a busy routine points to its chat instead of failing`() {
        coEvery { repository.run(any(), any()) } returns RoutinesResult.Failure(RoutinesError.Busy)
        val vm = loaded()

        vm.onRun(milk)

        assertEquals(ExploreMessage.Busy("Weekly milk", "c1"), vm.uiState.value.message)
    }

    @Test
    fun `a run retried after no answer reuses its key, and a new run after an answer does not`() {
        val keys = mutableListOf<String>()
        coEvery { repository.run(capture(keys), any()) } returns RoutinesResult.Failure(RoutinesError.Network)
        val vm = loaded()

        vm.onRun(milk)
        vm.onRun(milk)
        coEvery { repository.run(capture(keys), any()) } returns RoutinesResult.Success(RoutineRun("c1", true))
        vm.onRun(milk)
        vm.onRun(milk)

        assertEquals(keys[0], keys[1])
        assertEquals(keys[1], keys[2])
        assertNotEquals(keys[2], keys[3])
        assertEquals(ExploreMessage.Started("Weekly milk", "c1"), vm.uiState.value.message)
    }

    @Test
    fun `opening a routine fills the sheet with its schedule`() {
        val vm = loaded()

        vm.onRoutineOpened(milk)

        val editor = vm.uiState.value.editor!!
        assertEquals("r1", editor.id)
        assertEquals(ScheduleKind.Weekly, editor.kind)
        assertEquals(setOf(DayOfWeek.MONDAY), editor.days)
        assertEquals(milk.schedule, editor.schedule)
        assertTrue(editor.canSave)
    }

    @Test
    fun `a routine with an unknown schedule kind keeps it and never sends a schedule`() {
        val custom = milk.copy(schedule = RoutineSchedule.Custom("lunar"))
        val changes = slot<RoutineChanges>()
        coEvery { repository.update("r1", capture(changes)) } returns RoutinesResult.Success(custom)
        val vm = loaded()

        vm.onRoutineOpened(custom)
        vm.onTitleChanged("Milk")
        vm.onSave()

        assertNull(changes.captured.schedule)
        assertEquals("Milk", changes.captured.title)
    }

    @Test
    fun `a new routine is created with the chosen schedule, and the list is read again`() {
        val created = milk.copy(id = "r2", title = "Recharge")
        coEvery { repository.create(any(), any(), any(), any(), any()) } returns RoutinesResult.Success(created)
        val vm = loaded()

        vm.onNewRoutine()
        vm.onTitleChanged("Recharge")
        vm.onPromptChanged("Recharge my Jio number")
        vm.onKindChanged(ScheduleKind.Monthly)
        vm.onDayOfMonthChanged(31)
        vm.onTimeChanged(LocalTime.of(9, 30))
        vm.onSave()

        coVerify {
            repository.create(
                any(),
                "Recharge",
                "Recharge my Jio number",
                RoutineSchedule.Monthly(28, LocalTime.of(9, 30)),
                true,
            )
        }
        assertNull(vm.uiState.value.editor)
        assertEquals(ExploreMessage.Saved("Recharge"), vm.uiState.value.message)
        coVerify(exactly = 2) { repository.routines() }
    }

    @Test
    fun `a new routine starts on sensible defaults for today`() {
        val vm = loaded()

        vm.onNewRoutine()

        val editor = vm.uiState.value.editor!!
        assertEquals(ScheduleKind.Manual, editor.kind)
        assertEquals(setOf(DayOfWeek.FRIDAY), editor.days)
        assertEquals(27, editor.dayOfMonth)
        assertEquals(LocalDate.of(2026, 11, 28), editor.date)
        assertFalse(editor.canSave)
    }

    @Test
    fun `weekly with no day, or a request too short, cannot be saved`() {
        val vm = loaded()
        vm.onNewRoutine("Milk", "Order milk", RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), LocalTime.of(8, 0)))
        assertTrue(
            vm.uiState.value.editor!!
                .canSave,
        )

        vm.onDayToggled(DayOfWeek.MONDAY)
        assertFalse(
            vm.uiState.value.editor!!
                .canSave,
        )

        vm.onDayToggled(DayOfWeek.TUESDAY)
        vm.onPromptChanged("ok")
        assertFalse(
            vm.uiState.value.editor!!
                .canSave,
        )
    }

    @Test
    fun `a save that gets no answer keeps its attempt key, and one refused gets a new one`() {
        coEvery { repository.create(any(), any(), any(), any(), any()) } returns
            RoutinesResult.Failure(RoutinesError.Network)
        val vm = loaded()
        vm.onNewRoutine("Milk", "Order milk")
        val first =
            vm.uiState.value.editor!!
                .attemptKey

        vm.onSave()
        assertEquals(
            first,
            vm.uiState.value.editor!!
                .attemptKey,
        )
        assertEquals(
            RoutinesError.Network,
            vm.uiState.value.editor!!
                .error,
        )

        coEvery { repository.create(any(), any(), any(), any(), any()) } returns
            RoutinesResult.Failure(RoutinesError.Full)
        vm.onSave()
        assertNotEquals(
            first,
            vm.uiState.value.editor!!
                .attemptKey,
        )
        assertEquals(
            RoutinesError.Full,
            vm.uiState.value.editor!!
                .error,
        )
    }

    @Test
    fun `pausing is saved with the other changes`() {
        val changes = slot<RoutineChanges>()
        coEvery { repository.update("r1", capture(changes)) } returns
            RoutinesResult.Success(milk.copy(enabled = false))
        val vm = loaded()

        vm.onRoutineOpened(milk)
        vm.onEnabledChanged(false)
        vm.onSave()

        assertEquals(false, changes.captured.enabled)
        assertEquals(ExploreMessage.Saved("Weekly milk"), vm.uiState.value.message)
    }

    @Test
    fun `deleting asks first, then removes it from the list`() {
        coEvery { repository.delete("r1") } returns RoutinesResult.Success(Unit)
        val vm = loaded()
        vm.onRoutineOpened(milk)

        vm.onDeleteClicked()
        assertTrue(
            vm.uiState.value.editor!!
                .confirmingDelete,
        )
        coVerify(exactly = 0) { repository.delete(any()) }

        vm.onDeleteConfirmed()
        coVerify { repository.delete("r1") }
        assertTrue(
            vm.uiState.value.routines
                .isEmpty(),
        )
        assertNull(vm.uiState.value.editor)
        assertEquals(ExploreMessage.Deleted("Weekly milk"), vm.uiState.value.message)
    }

    @Test
    fun `a suggestion becomes a prefilled routine, and a dismissed one stays hidden after a refresh`() {
        val vm = loaded()

        vm.onSuggestionAccepted(suggestion)
        val editor = vm.uiState.value.editor!!
        assertEquals("Check PNR 1234567890", editor.prompt)
        assertEquals("Check PNR 1234567890", editor.title)
        assertEquals(ScheduleKind.Daily, editor.kind)
        assertEquals(LocalTime.of(9, 0), editor.time)

        vm.onEditorDismissed()
        vm.onSuggestionDismissed(suggestion)
        vm.refresh()
        assertTrue(
            vm.uiState.value.suggestions
                .isEmpty(),
        )
    }

    @Test
    fun `a long request makes a short title cut at a word`() {
        assertEquals(
            "Order 2 litres of Amul Taaza toned milk…",
            ExploreViewModel.titleFrom("Order 2 litres of Amul Taaza toned milk and a dozen eggs every week"),
        )
        assertEquals("Order milk", ExploreViewModel.titleFrom("  Order   milk "))
    }

    @Test
    fun `the tab is Routines while loading or when there are routines, else Discover, until the user picks one`() {
        val vm = ExploreViewModel(repository, network, clock)
        assertEquals(ExploreTab.Routines, vm.uiState.value.selectedTab)

        vm.refresh()
        assertEquals(ExploreTab.Routines, vm.uiState.value.selectedTab)

        coEvery { repository.routines() } returns RoutinesResult.Success(emptyList())
        vm.refresh()
        assertEquals(ExploreTab.Discover, vm.uiState.value.selectedTab)

        vm.onTabSelected(ExploreTab.Routines)
        assertEquals(ExploreTab.Routines, vm.uiState.value.selectedTab)
        coEvery { repository.routines() } returns RoutinesResult.Success(listOf(milk))
        vm.onTabSelected(ExploreTab.Discover)
        vm.refresh()
        assertEquals(ExploreTab.Discover, vm.uiState.value.selectedTab)
    }

    @Test
    fun `filters, searches and the category are kept across refreshes`() {
        val vm = loaded()
        vm.onRoutineFilter(RoutineFilter.Scheduled)
        vm.onRoutineQuery("milk")
        vm.onCategory(WorkflowCategory.Travel)
        vm.onCatalogueQuery("bus")
        vm.refresh()

        val state = vm.uiState.value
        assertEquals(RoutineFilter.Scheduled, state.routineFilter)
        assertEquals("milk", state.routineQuery)
        assertEquals(WorkflowCategory.Travel, state.category)
        assertEquals("bus", state.catalogueQuery)
    }

    @Test
    fun `a very long search is cut short`() {
        val vm = loaded()
        vm.onCatalogueQuery("x".repeat(500))
        assertEquals(100, vm.uiState.value.catalogueQuery.length)
    }
}
