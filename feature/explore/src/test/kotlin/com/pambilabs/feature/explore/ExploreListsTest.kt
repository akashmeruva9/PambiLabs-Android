package com.pambilabs.feature.explore

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

class ExploreListsTest {
    private fun routine(
        id: String,
        title: String,
        schedule: RoutineSchedule = RoutineSchedule.Daily(LocalTime.of(9, 0)),
        enabled: Boolean = true,
        status: RoutineStatus? = null,
        prompt: String = "do it",
    ) = Routine(id, title, prompt, schedule, enabled, "c$id", null, null, status)

    private val needsYou = routine("1", "Weekly milk", status = RoutineStatus.NeedsYou)
    private val pausedNeedsYou = routine("2", "PAN status", enabled = false, status = RoutineStatus.NeedsYou)
    private val scheduled = routine("3", "Train check", status = RoutineStatus.Done)
    private val manual = routine("4", "Detergent", RoutineSchedule.Manual, prompt = "Order Surf Excel")
    private val paused = routine("5", "Gym slot", enabled = false)
    private val state =
        ExploreUiState(loaded = true, routines = listOf(paused, manual, scheduled, pausedNeedsYou, needsYou))

    @Test
    fun `routines are grouped needs you first, then scheduled, tap to run and paused`() {
        val groups = state.visibleRoutines()

        assertEquals(
            listOf(RoutineGroup.NeedsYou, RoutineGroup.Scheduled, RoutineGroup.Manual, RoutineGroup.Paused),
            groups.map { it.first },
        )
        // Waiting for the user beats being paused; the backend's order is kept within a group.
        assertEquals(listOf(pausedNeedsYou, needsYou), groups[0].second)
    }

    @Test
    fun `the counts match the filter pills, and a filter shows one group`() {
        val counts = state.routineCounts()
        assertEquals(5, counts[RoutineFilter.All])
        assertEquals(2, counts[RoutineFilter.NeedsYou])
        assertEquals(1, counts[RoutineFilter.Scheduled])
        assertEquals(1, counts[RoutineFilter.Manual])
        assertEquals(1, counts[RoutineFilter.Paused])

        val onlyPaused = state.copy(routineFilter = RoutineFilter.Paused).visibleRoutines()
        assertEquals(listOf(RoutineGroup.Paused to listOf(paused)), onlyPaused)
    }

    @Test
    fun `search matches the name or the request in any case, and only while the field is shown`() {
        assertTrue(state.showsRoutineSearch())
        val found = state.copy(routineQuery = " surf ").visibleRoutines()
        assertEquals(listOf(RoutineGroup.Manual to listOf(manual)), found)

        val few = state.copy(routines = listOf(manual, paused), routineQuery = "surf")
        assertFalse(few.showsRoutineSearch())
        assertEquals(2, few.visibleRoutines().sumOf { it.second.size })
    }

    private val today = LocalDate.of(2026, 11, 27)
    private val words = mapOf(R.string.wf_bus_title to "Book a bus", R.string.explore_cat_travel to "Travel")

    private fun text(id: Int) = words[id] ?: "other"

    @Test
    fun `discover starts with what is new, which is not repeated under its category`() {
        val sections = discoverSections(today, null, "", ::text)

        assertEquals(DiscoverSection.New, sections.first().first)
        val fresh = sections.first().second
        assertTrue(fresh.all { it.isNew(today) && it.available })
        val rest = sections.drop(1).flatMap { it.second }
        assertTrue(rest.none { it in fresh })
        assertEquals(CATALOGUE.size, fresh.size + rest.size)
    }

    @Test
    fun `a category shows only that category, with what Pambi can't do yet last`() {
        val sections = discoverSections(today, WorkflowCategory.Travel, "", ::text)

        assertEquals(
            listOf<DiscoverSection>(DiscoverSection.Category(WorkflowCategory.Travel)),
            sections.map { it.first },
        )
        val list = sections.single().second
        assertEquals(list.sortedBy { !it.available }, list)
        assertFalse(list.last().available)
    }

    @Test
    fun `search looks in the translated title and category, in any case`() {
        val bus = discoverSections(today, null, "BUS", ::text).flatMap { it.second }.map { it.id }
        assertEquals(listOf("bus"), bus)

        val travel = discoverSections(today, null, "travel", ::text).flatMap { it.second }
        assertTrue(travel.isNotEmpty() && travel.all { it.category == WorkflowCategory.Travel })

        assertTrue(discoverSections(today, null, "astrologer", ::text).isEmpty())
    }
}
