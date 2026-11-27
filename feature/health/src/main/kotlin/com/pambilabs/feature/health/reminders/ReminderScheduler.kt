package com.pambilabs.feature.health.reminders

import java.time.ZonedDateTime

/** The phone's alarm service, as the scheduler sees it. */
interface AlarmPort {
    fun set(alarm: Alarm)

    fun cancel(key: String)
}

/** What to do when an alarm rang. */
data class Fired(
    /** The course to remind about now, or null when it should stay quiet (paused, ended, removed, or long late). */
    val notify: ReminderCourse?,
    /** The alarms set after this one, to keep. */
    val scheduled: Map<String, Long>,
)

/**
 * Keeps the phone's alarms in step with the courses. Pure apart from [port]: the time is passed in, so every
 * path (sync, reboot, a reminder ringing) is unit-tested.
 */
class ReminderScheduler(
    private val port: AlarmPort,
) {
    /**
     * Sets what is new or moved and cancels what is gone. [scheduled] is what was set before, by key and time.
     * Returns what is set now.
     */
    fun apply(
        courses: List<ReminderCourse>,
        scheduled: Map<String, Long>,
        now: ZonedDateTime,
    ): Map<String, Long> {
        val wanted = ReminderPlanner.plan(courses, now)
        (scheduled.keys - wanted.keys).forEach(port::cancel)
        wanted.values.filter { scheduled[it.key] != it.atMillis }.forEach(port::set)
        return wanted.mapValues { it.value.atMillis }
    }

    /**
     * After a restart, a clock or time zone change, or an app update: the phone may have dropped every alarm, or
     * kept ones at the wrong time. Cancel what was there and set everything again.
     */
    fun rescheduleAll(
        courses: List<ReminderCourse>,
        scheduled: Map<String, Long>,
        now: ZonedDateTime,
    ): Map<String, Long> {
        val wanted = ReminderPlanner.plan(courses, now)
        (scheduled.keys - wanted.keys).forEach(port::cancel)
        wanted.values.forEach(port::set)
        return wanted.mapValues { it.value.atMillis }
    }

    /**
     * The alarm [key], due at [dueMillis], rang at [now]. Reminds when the course still rings that day and the alarm
     * is not hours late (a phone that was off does not ring a pile of old reminders), then sets the next one.
     */
    fun onFired(
        key: String,
        dueMillis: Long,
        courses: List<ReminderCourse>,
        scheduled: Map<String, Long>,
        now: ZonedDateTime,
    ): Fired {
        val (courseId, time) =
            ReminderPlanner.parseKey(key) ?: return Fired(null, scheduled)
        val course = courses.firstOrNull { it.id == courseId && time in it.clockTimes }
        val due =
            java.time.Instant
                .ofEpochMilli(dueMillis)
                .atZone(now.zone)
        val late = now.toInstant().toEpochMilli() - dueMillis
        val notify = course?.takeIf { it.ringsOn(due.toLocalDate()) && late in -EARLY_MILLIS..MAX_LATE_MILLIS }
        val next = course?.let { ReminderPlanner.nextTrigger(it, time, if (now.isAfter(due)) now else due) }
        val updated =
            if (next == null) {
                port.cancel(key)
                scheduled - key
            } else {
                val at = next.toInstant().toEpochMilli()
                port.set(Alarm(key, courseId, time, at))
                scheduled + (key to at)
            }
        return Fired(notify, updated)
    }

    companion object {
        /** An alarm more than two hours late is not rung: the dose time has long passed. */
        const val MAX_LATE_MILLIS: Long = 2 * 60 * 60 * 1000L

        /** Alarms are never meant to ring early; a minute of slack covers clock rounding. */
        const val EARLY_MILLIS: Long = 60 * 1000L
    }
}
