package com.pambilabs.feature.explore

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The translated templates a schedule is described with (strings.xml), so the formatter itself is plain Kotlin. */
internal data class ScheduleWords(
    /** "Tap to run" */
    val manual: String,
    /** "Daily · %1$s" (time) */
    val daily: String,
    /** "Weekdays · %1$s" (time) */
    val weekdays: String,
    /** "Every %1$s · %2$s" (days, time) */
    val weekly: String,
    /** "Monthly on day %1$d · %2$s" (day of month, time) */
    val monthly: String,
    /** "Once · %1$s, %2$s" (date, time) */
    val once: String,
    /** "Custom schedule" */
    val custom: String,
    /** "%1$s & %2$s" */
    val listPair: String,
    /** ", " */
    val listSeparator: String,
    /** "Next: %1$s" (date) */
    val next: String,
    /** "Next: today, %1$s" (time) */
    val nextToday: String,
    /** "Next: tomorrow, %1$s" (time) */
    val nextTomorrow: String,
    /** "Paused" */
    val paused: String,
)

/**
 * Describes routine schedules in words: "Every Mon & Thu · 8:00 AM", "Daily · 9:30 PM", "Once · Fri 5 Dec, 7:00 PM",
 * "Tap to run". Day and month names come from [locale]; [timePattern] and [datePattern] are the phone's own patterns
 * for that locale and its 12 or 24-hour setting.
 */
internal class ScheduleFormatter(
    private val words: ScheduleWords,
    private val locale: Locale,
    private val zone: ZoneId,
    timePattern: String,
    datePattern: String,
) {
    private val time = DateTimeFormatter.ofPattern(timePattern, locale)
    private val date = DateTimeFormatter.ofPattern(datePattern, locale)

    fun schedule(schedule: RoutineSchedule): String =
        when (schedule) {
            RoutineSchedule.Manual -> {
                words.manual
            }

            is RoutineSchedule.Daily -> {
                format(words.daily, time(schedule.time))
            }

            is RoutineSchedule.Weekdays -> {
                format(words.weekdays, time(schedule.time))
            }

            is RoutineSchedule.Weekly -> {
                when (schedule.days) {
                    ALL_DAYS -> format(words.daily, time(schedule.time))
                    WEEKDAYS -> format(words.weekdays, time(schedule.time))
                    else -> format(words.weekly, days(schedule.days), time(schedule.time))
                }
            }

            is RoutineSchedule.Monthly -> {
                format(words.monthly, schedule.dayOfMonth, time(schedule.time))
            }

            is RoutineSchedule.Once -> {
                format(words.once, date(schedule.date), time(schedule.time))
            }

            is RoutineSchedule.Custom -> {
                words.custom
            }
        }

    /** "Next: Mon 1 Dec", "Next: today, 8:00 AM", "Paused", or null when it runs only by tapping. */
    fun nextRun(
        routine: Routine,
        now: Instant,
    ): String? {
        if (!routine.enabled) return words.paused
        val next = routine.nextRunAt?.atZone(zone) ?: return null
        val today = now.atZone(zone).toLocalDate()
        val day = next.toLocalDate()
        return when (day) {
            today -> format(words.nextToday, time(next.toLocalTime()))
            today.plusDays(1) -> format(words.nextTomorrow, time(next.toLocalTime()))
            else -> format(words.next, date(day))
        }
    }

    fun time(value: LocalTime): String = time.format(value)

    fun date(value: LocalDate): String = date.format(value)

    /** A day's short name in the user's language: "Mon". */
    fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, locale)

    /** "Mon", "Mon & Thu", "Mon, Wed & Fri", Monday first. */
    fun days(days: Set<DayOfWeek>): String {
        val names = days.sortedBy { it.value }.map(::dayName)
        return when (names.size) {
            0 -> ""
            1 -> names[0]
            else -> format(words.listPair, names.dropLast(1).joinToString(words.listSeparator), names.last())
        }
    }

    private fun format(
        template: String,
        vararg args: Any,
    ): String = String.format(locale, template, *args)

    private companion object {
        val ALL_DAYS: Set<DayOfWeek> = DayOfWeek.entries.toSet()
        val WEEKDAYS: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
    }
}
