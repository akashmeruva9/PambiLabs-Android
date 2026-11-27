package com.pambilabs.feature.health.reminders

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * A medicine course as the phone keeps it, so reminders ring offline and after a restart. Dates and times are the
 * user's own (the phone's time zone). The name is kept only to show it when the user asked for names in reminders.
 */
@Serializable
data class ReminderCourse(
    val id: String,
    val medicine: String,
    val strength: String? = null,
    val dose: String? = null,
    /** "HH:mm", 24-hour. */
    val times: List<String>,
    /** "yyyy-MM-dd"; null means from the day it was set. */
    val startDate: String? = null,
    /** Inclusive; null means no end. */
    val endDate: String? = null,
    val paused: Boolean = false,
) {
    val clockTimes: List<LocalTime> get() = times.mapNotNull { parseClock(it) }.distinct().sorted()
    val start: LocalDate? get() = startDate?.let { parseDate(it) }
    val end: LocalDate? get() = endDate?.let { parseDate(it) }

    /** Rings on [date]: not paused, and between the start and end dates. */
    fun ringsOn(date: LocalDate): Boolean {
        if (paused) return false
        val first = start
        val last = end
        return (first == null || !date.isBefore(first)) && (last == null || !date.isAfter(last))
    }
}

/** One alarm: a course at one time of day. */
data class Alarm(
    val key: String,
    val courseId: String,
    val time: LocalTime,
    val atMillis: Long,
)

/** When each reminder rings next. Pure: the time comes in, nothing is read from the phone. */
object ReminderPlanner {
    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun key(
        courseId: String,
        time: LocalTime,
    ): String = "$courseId@${CLOCK.format(time)}"

    /** The course id and time a key was made from; null for a key this app did not make. */
    fun parseKey(key: String): Pair<String, LocalTime>? {
        val at = key.lastIndexOf('@')
        if (at <= 0) return null
        val time = parseClock(key.substring(at + 1)) ?: return null
        return key.substring(0, at) to time
    }

    /**
     * The next time [course] rings at [time] strictly after [now], or null when it never will (paused, or past its
     * end date). A time already gone today moves to tomorrow; a course that starts later waits for its first day.
     */
    fun nextTrigger(
        course: ReminderCourse,
        time: LocalTime,
        now: ZonedDateTime,
    ): ZonedDateTime? {
        if (course.paused) return null
        var date = now.toLocalDate()
        course.start?.let { if (date.isBefore(it)) date = it }
        if (!ZonedDateTime.of(date, time, now.zone).isAfter(now)) date = date.plusDays(1)
        course.end?.let { if (date.isAfter(it)) return null }
        return ZonedDateTime.of(date, time, now.zone)
    }

    /** Every alarm that should be set now, by key. */
    fun plan(
        courses: List<ReminderCourse>,
        now: ZonedDateTime,
    ): Map<String, Alarm> =
        courses
            .flatMap { course ->
                course.clockTimes.mapNotNull { time ->
                    nextTrigger(course, time, now)?.let {
                        Alarm(key(course.id, time), course.id, time, it.toInstant().toEpochMilli())
                    }
                }
            }.associateBy { it.key }
}

internal fun parseClock(text: String): LocalTime? =
    try {
        LocalTime.parse(text)
    } catch (_: java.time.format.DateTimeParseException) {
        null
    }

internal fun parseDate(text: String): LocalDate? =
    try {
        LocalDate.parse(text)
    } catch (_: java.time.format.DateTimeParseException) {
        null
    }
