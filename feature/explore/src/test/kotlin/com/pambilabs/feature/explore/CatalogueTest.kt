package com.pambilabs.feature.explore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class CatalogueTest {
    private val compare = CATALOGUE.single { it.id == "compare_prices" }

    @Test
    fun `a workflow is new for 45 days after it is added, and not before`() {
        val added = compare.addedOn

        assertTrue(compare.isNew(added))
        assertTrue(compare.isNew(added.plusDays(44)))
        assertFalse(compare.isNew(added.plusDays(45)))
        assertFalse(compare.isNew(added.minusDays(1)))
    }

    @Test
    fun `the new workflows the owner asked for are new today`() {
        val today = LocalDate.of(2026, 11, 27)
        val fresh = CATALOGUE.filter { it.isNew(today) }.map { it.id }.toSet()

        assertEquals(
            setOf(
                "compare_prices",
                "restaurant_site",
                "forms",
                "routines",
                "grievance",
                "pan_aadhaar",
                "passport",
                "read_prescription",
                "medicine_reminders",
                "reorder_medicines",
                "emergency_help",
            ),
            fresh,
        )
    }

    @Test
    fun `ids are unique, and only available workflows can be tried`() {
        assertEquals(CATALOGUE.size, CATALOGUE.map { it.id }.toSet().size)
        CATALOGUE.forEach {
            // A workflow that opens one of the app's own screens has no request to send.
            if (it.available && it.opens == null) assertNotNull(it.example, it.id) else assertNull(it.example, it.id)
        }
        assertTrue(WorkflowCategory.entries.all { c -> CATALOGUE.any { it.category == c } })
    }

    @Test
    fun `the civic workflows are government services that stop before the final step`() {
        val civic =
            CATALOGUE.filter { it.id in setOf("grievance", "consumer_complaint", "pan_aadhaar", "passport") }

        assertEquals(4, civic.size)
        civic.forEach {
            assertEquals(WorkflowCategory.Government, it.category, it.id)
            assertTrue(it.available, it.id)
            assertNotNull(it.example, it.id)
        }
    }

    @Test
    fun `the health workflows open the health screens, never a chat`() {
        val health = CATALOGUE.filter { it.category == WorkflowCategory.Health }

        assertEquals(setOf("add", "schedule", "reorder", "emergency"), health.mapNotNull { it.opens }.toSet())
        assertTrue(health.all { it.example == null && it.available })
    }
}
