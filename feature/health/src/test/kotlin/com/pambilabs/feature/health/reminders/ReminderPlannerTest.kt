package com.pambilabs.feature.health.reminders

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderPlannerTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun at(text: String): ZonedDateTime = ZonedDateTime.of(java.time.LocalDateTime.parse(text), ist)

    private fun course(
        times: List<String> = listOf("08:00", "21:00"),
        start: String? = "2026-11-27",
        end: String? = "2026-12-06",
        paused: Boolean = false,
    ) = ReminderCourse("med-1", "Pantocid", "40 mg", "1 tablet", times, start, end, paused)

    @Test
    fun `a time later today rings today`() {
        val next = ReminderPlanner.nextTrigger(course(), LocalTime.of(21, 0), at("2026-11-27T10:00"))
        assertEquals(at("2026-11-27T21:00"), next)
    }

    @Test
    fun `a time already gone today moves to tomorrow, and the exact minute counts as gone`() {
        assertEquals(
            at("2026-11-28T08:00"),
            ReminderPlanner.nextTrigger(course(), LocalTime.of(8, 0), at("2026-11-27T10:00")),
        )
        assertEquals(
            at("2026-11-28T08:00"),
            ReminderPlanner.nextTrigger(course(), LocalTime.of(8, 0), at("2026-11-27T08:00")),
        )
    }

    @Test
    fun `a course that starts later waits for its first day`() {
        val next = ReminderPlanner.nextTrigger(course(start = "2026-12-01"), LocalTime.of(8, 0), at("2026-11-27T10:00"))
        assertEquals(at("2026-12-01T08:00"), next)
    }

    @Test
    fun `the end date is the last day it rings, and after it nothing does`() {
        val time = LocalTime.of(21, 0)
        assertEquals(at("2026-12-06T21:00"), ReminderPlanner.nextTrigger(course(), time, at("2026-12-06T20:59")))
        assertNull(ReminderPlanner.nextTrigger(course(), time, at("2026-12-06T21:00")))
        assertNull(ReminderPlanner.nextTrigger(course(), time, at("2027-01-01T00:00")))
    }

    @Test
    fun `a course with no end keeps ringing`() {
        val next = ReminderPlanner.nextTrigger(course(end = null), LocalTime.of(8, 0), at("2030-05-05T09:00"))
        assertEquals(at("2030-05-06T08:00"), next)
    }

    @Test
    fun `a paused course never rings`() {
        assertNull(ReminderPlanner.nextTrigger(course(paused = true), LocalTime.of(21, 0), at("2026-11-27T10:00")))
        assertTrue(ReminderPlanner.plan(listOf(course(paused = true)), at("2026-11-27T10:00")).isEmpty())
    }

    @Test
    fun `IST has no daylight saving, so every day is 24 hours`() {
        val first = ReminderPlanner.nextTrigger(course(end = null), LocalTime.of(8, 0), at("2027-03-27T09:00"))!!
        val second = ReminderPlanner.nextTrigger(course(end = null), LocalTime.of(8, 0), first)!!
        assertEquals(24 * 60 * 60 * 1000L, second.toInstant().toEpochMilli() - first.toInstant().toEpochMilli())
    }

    @Test
    fun `the plan has one alarm per course and time, keyed so a key gives back both`() {
        val plan =
            ReminderPlanner.plan(
                listOf(course(times = listOf("21:00", "08:00", "08:00"))),
                at("2026-11-27T10:00"),
            )

        assertEquals(setOf("med-1@08:00", "med-1@21:00"), plan.keys)
        assertEquals(at("2026-11-27T21:00").toInstant().toEpochMilli(), plan.getValue("med-1@21:00").atMillis)
        assertEquals("med-1" to LocalTime.of(8, 0), ReminderPlanner.parseKey("med-1@08:00"))
        assertNull(ReminderPlanner.parseKey("nonsense"))
        assertNull(ReminderPlanner.parseKey("med-1@25:99"))
    }

    @Test
    fun `a course rings only on days between its start and end`() {
        val c = course()
        assertFalse(c.ringsOn(LocalDate.of(2026, 11, 26)))
        assertTrue(c.ringsOn(LocalDate.of(2026, 11, 27)))
        assertTrue(c.ringsOn(LocalDate.of(2026, 12, 6)))
        assertFalse(c.ringsOn(LocalDate.of(2026, 12, 7)))
    }
}
