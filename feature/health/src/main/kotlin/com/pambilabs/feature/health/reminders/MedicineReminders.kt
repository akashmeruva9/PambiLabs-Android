package com.pambilabs.feature.health.reminders

import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.MedicineCourse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * The medicine reminders on this phone. The backend keeps the schedule (so it survives a reinstall); the phone
 * rings it with local alarms, so a reminder rings on time with no network. Every change goes through one lock.
 */
class MedicineReminders(
    private val repository: HealthRepository,
    private val store: ReminderStore,
    private val scheduler: ReminderScheduler,
    private val notifier: ReminderNotifier,
    private val now: () -> ZonedDateTime,
) {
    private val lock = Mutex()

    val showNames: Flow<Boolean> get() = store.showNames

    suspend fun setShowNames(show: Boolean) = store.setShowNames(show)

    /**
     * Reads the courses from the backend and sets the alarms. With no network the phone keeps ringing what it has.
     * When the user has withdrawn the health consent (on any device), every alarm is removed.
     */
    suspend fun sync(): HealthResult<List<MedicineCourse>> {
        val result = repository.medicines()
        when (result) {
            is HealthResult.Success -> replace(result.value)
            is HealthResult.Failure -> if (result.error == HealthError.ConsentNeeded) clear()
        }
        return result
    }

    /** Sets the alarms for exactly these courses. */
    suspend fun replace(courses: List<MedicineCourse>) =
        lock.withLock {
            val cache = store.read()
            val cached = courses.map { it.toReminderCourse() }
            store.write(ReminderCache(cached, scheduler.apply(cached, cache.scheduled, now())))
        }

    /** After a restart, a clock or time zone change or an update: from the phone's own copy, no network. */
    suspend fun rescheduleAll() =
        lock.withLock {
            val cache = store.read()
            store.write(cache.copy(scheduled = scheduler.rescheduleAll(cache.courses, cache.scheduled, now())))
        }

    /** An alarm rang. */
    suspend fun onAlarm(
        key: String,
        dueMillis: Long,
    ) {
        val fired =
            lock.withLock {
                val cache = store.read()
                val result = scheduler.onFired(key, dueMillis, cache.courses, cache.scheduled, now())
                store.write(cache.copy(scheduled = result.scheduled))
                result
            }
        fired.notify?.let { notifier.notify(it, key, store.showNamesNow()) }
    }

    /** Removes every alarm and the phone's copy (consent withdrawn). */
    suspend fun clear() =
        lock.withLock {
            val cache = store.read()
            scheduler.apply(emptyList(), cache.scheduled, now())
            store.write(ReminderCache())
        }

    private companion object {
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }

    private fun MedicineCourse.toReminderCourse() =
        ReminderCourse(
            id = id,
            medicine = medicine,
            strength = strength,
            dose = dose,
            times = times.map { CLOCK.format(it) },
            startDate = startDate?.toString(),
            endDate = endDate?.toString(),
            paused = paused,
        )
}

/** Posts the reminder notification. */
interface ReminderNotifier {
    fun notify(
        course: ReminderCourse,
        key: String,
        showName: Boolean,
    )
}
