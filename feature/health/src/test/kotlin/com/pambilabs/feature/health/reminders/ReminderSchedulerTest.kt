package com.pambilabs.feature.health.reminders

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The phone's alarms, recorded. */
internal class FakeAlarms : AlarmPort {
    val set = mutableListOf<Alarm>()
    val cancelled = mutableListOf<String>()

    override fun set(alarm: Alarm) {
        set += alarm
    }

    override fun cancel(key: String) {
        cancelled += key
    }
}

class ReminderSchedulerTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val alarms = FakeAlarms()
    private val scheduler = ReminderScheduler(alarms)

    private fun at(text: String): ZonedDateTime = ZonedDateTime.of(LocalDateTime.parse(text), ist)

    private fun millis(text: String) = at(text).toInstant().toEpochMilli()

    private val pantocid =
        ReminderCourse(
            "med-1",
            "Pantocid",
            times = listOf("08:00", "21:00"),
            startDate = "2026-11-27",
            endDate = "2026-12-06",
        )
    private val syrup = ReminderCourse("med-2", "Syrup", times = listOf("14:00"), startDate = "2026-11-27")

    @Test
    fun `the first sync sets every alarm`() {
        val scheduled = scheduler.apply(listOf(pantocid, syrup), emptyMap(), at("2026-11-27T10:00"))

        assertEquals(setOf("med-1@08:00", "med-1@21:00", "med-2@14:00"), scheduled.keys)
        assertEquals(3, alarms.set.size)
        assertTrue(alarms.cancelled.isEmpty())
    }

    @Test
    fun `a sync with nothing changed touches no alarm`() {
        val now = at("2026-11-27T10:00")
        val first = scheduler.apply(listOf(pantocid), emptyMap(), now)
        alarms.set.clear()

        val second = scheduler.apply(listOf(pantocid), first, now)

        assertEquals(first, second)
        assertTrue(alarms.set.isEmpty())
        assertTrue(alarms.cancelled.isEmpty())
    }

    @Test
    fun `a removed course and a removed time are cancelled, a moved time is set again`() {
        val now = at("2026-11-27T10:00")
        val first = scheduler.apply(listOf(pantocid, syrup), emptyMap(), now)
        alarms.set.clear()

        val moved = pantocid.copy(times = listOf("07:30"))
        val second = scheduler.apply(listOf(moved), first, now)

        assertEquals(setOf("med-1@08:00", "med-1@21:00", "med-2@14:00"), alarms.cancelled.toSet())
        assertEquals(listOf("med-1@07:30"), alarms.set.map { it.key })
        assertEquals(setOf("med-1@07:30"), second.keys)
    }

    @Test
    fun `pausing cancels, and resuming sets again`() {
        val now = at("2026-11-27T10:00")
        val first = scheduler.apply(listOf(pantocid), emptyMap(), now)
        val paused = scheduler.apply(listOf(pantocid.copy(paused = true)), first, now)

        assertTrue(paused.isEmpty())
        assertEquals(setOf("med-1@08:00", "med-1@21:00"), alarms.cancelled.toSet())

        alarms.set.clear()
        scheduler.apply(listOf(pantocid), paused, now)
        assertEquals(2, alarms.set.size)
    }

    @Test
    fun `after a restart every alarm is set again from the phone's copy, with no network`() {
        val before = scheduler.apply(listOf(pantocid), emptyMap(), at("2026-11-27T10:00"))
        alarms.set.clear()

        // The phone was off overnight: the 21:00 reminder was missed, and the next ones are tomorrow.
        val after = scheduler.rescheduleAll(listOf(pantocid), before, at("2026-11-28T07:00"))

        assertEquals(setOf("med-1@08:00", "med-1@21:00"), alarms.set.map { it.key }.toSet())
        assertEquals(millis("2026-11-28T08:00"), after["med-1@08:00"])
        assertEquals(millis("2026-11-28T21:00"), after["med-1@21:00"])
    }

    @Test
    fun `after a restart past the end date nothing is set and old alarms are cancelled`() {
        val before = scheduler.apply(listOf(pantocid), emptyMap(), at("2026-12-06T10:00"))
        val after = scheduler.rescheduleAll(listOf(pantocid), before, at("2026-12-07T09:00"))

        assertTrue(after.isEmpty())
        assertTrue(alarms.cancelled.containsAll(before.keys))
    }

    @Test
    fun `a reminder that rings on time notifies and sets the next day`() {
        val due = millis("2026-11-27T21:00")
        val fired =
            scheduler.onFired(
                "med-1@21:00",
                due,
                listOf(pantocid),
                mapOf("med-1@21:00" to due),
                at("2026-11-27T21:00:05"),
            )

        assertEquals(pantocid, fired.notify)
        assertEquals(millis("2026-11-28T21:00"), fired.scheduled["med-1@21:00"])
        assertEquals(millis("2026-11-28T21:00"), alarms.set.single().atMillis)
    }

    @Test
    fun `the last reminder of a course notifies and sets nothing after it`() {
        val due = millis("2026-12-06T21:00")
        val fired =
            scheduler.onFired(
                "med-1@21:00",
                due,
                listOf(pantocid),
                mapOf("med-1@21:00" to due),
                at("2026-12-06T21:00"),
            )

        assertEquals(pantocid, fired.notify)
        assertNull(fired.scheduled["med-1@21:00"])
        assertEquals(listOf("med-1@21:00"), alarms.cancelled)
    }

    @Test
    fun `a reminder for a paused or removed course stays quiet`() {
        val due = millis("2026-11-27T21:00")
        val paused =
            scheduler.onFired(
                "med-1@21:00",
                due,
                listOf(pantocid.copy(paused = true)),
                emptyMap(),
                at("2026-11-27T21:00"),
            )
        val removed = scheduler.onFired("med-1@21:00", due, emptyList(), emptyMap(), at("2026-11-27T21:00"))

        assertNull(paused.notify)
        assertNull(removed.notify)
    }

    @Test
    fun `a reminder hours late stays quiet but the next one is still set`() {
        val due = millis("2026-11-27T08:00")
        val fired = scheduler.onFired("med-1@08:00", due, listOf(pantocid), emptyMap(), at("2026-11-27T11:00"))

        assertNull(fired.notify)
        assertEquals(millis("2026-11-28T08:00"), fired.scheduled["med-1@08:00"])
    }

    @Test
    fun `a few minutes late, as an inexact alarm can be, still notifies`() {
        val due = millis("2026-11-27T08:00")
        val fired = scheduler.onFired("med-1@08:00", due, listOf(pantocid), emptyMap(), at("2026-11-27T08:09"))

        assertEquals(pantocid, fired.notify)
    }
}
