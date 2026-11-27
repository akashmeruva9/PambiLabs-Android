package com.pambilabs.feature.health

import com.pambilabs.core.data.health.MedicineCourse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NextDoseTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun at(text: String): ZonedDateTime = ZonedDateTime.of(LocalDateTime.parse(text), ist)

    private fun course(
        id: String,
        name: String,
        vararg times: String,
        end: LocalDate? = null,
        paused: Boolean = false,
    ) = MedicineCourse(
        id = id,
        prescriptionId = "rx-1",
        line = 1,
        medicine = name,
        strength = null,
        dose = "1 tablet",
        timing = null,
        times = times.map { LocalTime.parse(it) },
        startDate = LocalDate.of(2026, 11, 20),
        endDate = end,
        paused = paused,
    )

    @Test
    fun `the soonest time across courses is next, and others at the same minute are counted`() {
        val next =
            NextDose.from(
                listOf(course("a", "Pantocid", "08:00", "21:00"), course("b", "Metformin", "21:00")),
                at("2026-11-27T10:00"),
            )

        assertEquals("Pantocid", next?.medicine)
        assertEquals(at("2026-11-27T21:00"), next?.at)
        assertEquals(1, next?.alsoDue)
    }

    @Test
    fun `paused and finished courses never show as next`() {
        val next =
            NextDose.from(
                listOf(
                    course("a", "Pantocid", "11:00", paused = true),
                    course("b", "Alprax", "12:00", end = LocalDate.of(2026, 11, 26)),
                    course("c", "Metformin", "08:00"),
                ),
                at("2026-11-27T10:00"),
            )

        assertEquals("Metformin", next?.medicine)
        assertEquals(at("2026-11-28T08:00"), next?.at)
    }

    @Test
    fun `with nothing to ring there is no next medicine`() {
        assertNull(NextDose.from(emptyList(), at("2026-11-27T10:00")))
    }
}
