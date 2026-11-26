package com.pambilabs.feature.explore

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

class ScheduleFormatterTest {
    private val words =
        ScheduleWords(
            manual = "Tap to run",
            daily = "Daily · %1\$s",
            weekdays = "Weekdays · %1\$s",
            weekly = "Every %1\$s · %2\$s",
            monthly = "Monthly on day %1\$d · %2\$s",
            once = "Once · %1\$s, %2\$s",
            custom = "Custom schedule",
            listPair = "%1\$s & %2\$s",
            listSeparator = ", ",
            next = "Next: %1\$s",
            nextToday = "Next: today, %1\$s",
            nextTomorrow = "Next: tomorrow, %1\$s",
            paused = "Paused",
        )
    private val kolkata = ZoneId.of("Asia/Kolkata")

    private fun english(
        timePattern: String = "h:mm a",
        locale: Locale = Locale.US,
    ) = ScheduleFormatter(words, locale, kolkata, timePattern, "EEE d MMM")

    private val eight = LocalTime.of(8, 0)
    private val nineThirtyPm = LocalTime.of(21, 30)

    @Test
    fun `every kind is described in words`() {
        val f = english()

        assertEquals("Tap to run", f.schedule(RoutineSchedule.Manual))
        assertEquals("Daily · 9:30 PM", f.schedule(RoutineSchedule.Daily(nineThirtyPm)))
        assertEquals("Weekdays · 8:00 AM", f.schedule(RoutineSchedule.Weekdays(eight)))
        assertEquals("Every Mon & Thu · 8:00 AM", f.schedule(RoutineSchedule.Weekly(setOf(THURSDAY, MONDAY), eight)))
        assertEquals("Monthly on day 5 · 8:00 AM", f.schedule(RoutineSchedule.Monthly(5, eight)))
        assertEquals(
            "Once · Fri 4 Dec, 7:00 PM",
            f.schedule(RoutineSchedule.Once(LocalDate.of(2026, 12, 4), LocalTime.of(19, 0))),
        )
        assertEquals("Custom schedule", f.schedule(RoutineSchedule.Custom("every_full_moon")))
    }

    @Test
    fun `weekly days read Monday first, and whole weeks or working weeks use their own words`() {
        val f = english()

        assertEquals("Every Fri · 8:00 AM", f.schedule(RoutineSchedule.Weekly(setOf(FRIDAY), eight)))
        assertEquals(
            "Every Mon, Wed & Fri · 8:00 AM",
            f.schedule(RoutineSchedule.Weekly(setOf(FRIDAY, WEDNESDAY, MONDAY), eight)),
        )
        assertEquals("Daily · 8:00 AM", f.schedule(RoutineSchedule.Weekly(DayOfWeek.entries.toSet(), eight)))
        assertEquals(
            "Weekdays · 8:00 AM",
            f.schedule(RoutineSchedule.Weekly(DayOfWeek.entries.take(5).toSet(), eight)),
        )
    }

    @Test
    fun `a 24-hour phone shows 24-hour times`() {
        assertEquals("Daily · 21:30", english(timePattern = "HH:mm").schedule(RoutineSchedule.Daily(nineThirtyPm)))
    }

    @Test
    fun `day and month names follow the user's language`() {
        val hindi = ScheduleFormatter(words, Locale.forLanguageTag("hi-IN"), kolkata, "HH:mm", "EEE d MMM")
        val german = ScheduleFormatter(words, Locale.GERMANY, kolkata, "HH:mm", "EEE d. MMM")

        assertEquals(
            "Every सोम & गुरु · 08:00",
            hindi.schedule(RoutineSchedule.Weekly(setOf(MONDAY, THURSDAY), eight)),
        )
        assertEquals(
            "Once · Fr. 4. Dez., 19:00",
            german.schedule(RoutineSchedule.Once(LocalDate.of(2026, 12, 4), LocalTime.of(19, 0))),
        )
    }

    @Test
    fun `the next run says today, tomorrow or the date, in the user's time zone`() {
        val f = english()
        // 27 Nov 2026, 10:00 in Kolkata.
        val now = Instant.parse("2026-11-27T04:30:00Z")

        fun next(at: String) = routine(nextRunAt = Instant.parse(at))

        assertEquals("Next: today, 8:00 PM", f.nextRun(next("2026-11-27T14:30:00Z"), now))
        // 02:30 UTC on the 28th is 08:00 on the 28th in Kolkata.
        assertEquals("Next: tomorrow, 8:00 AM", f.nextRun(next("2026-11-28T02:30:00Z"), now))
        assertEquals("Next: Tue 1 Dec", f.nextRun(next("2026-12-01T02:30:00Z"), now))
    }

    @Test
    fun `a paused routine says so, and one run only by tapping has no next run`() {
        val f = english()
        val now = Instant.parse("2026-11-27T04:30:00Z")

        assertEquals("Paused", f.nextRun(routine(enabled = false, nextRunAt = null), now))
        assertNull(f.nextRun(routine(nextRunAt = null), now))
    }

    private fun routine(
        enabled: Boolean = true,
        nextRunAt: Instant?,
    ) = Routine("r", "Milk", "Order milk", RoutineSchedule.Manual, enabled, "c", nextRunAt, null, null)
}
