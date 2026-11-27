package com.pambilabs.feature.health.reminders

import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.MedicineCourse
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

internal class MemoryReminderStore : ReminderStore {
    var cache = ReminderCache()
    private val names = MutableStateFlow(false)

    override suspend fun read() = cache

    override suspend fun write(cache: ReminderCache) {
        this.cache = cache
    }

    override val showNames = names

    override suspend fun showNamesNow() = names.first()

    override suspend fun setShowNames(show: Boolean) {
        names.value = show
    }
}

class MedicineRemindersTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private var now = ZonedDateTime.of(LocalDateTime.parse("2026-11-27T10:00"), ist)
    private val repository = mockk<HealthRepository>()
    private val store = MemoryReminderStore()
    private val alarms = FakeAlarms()
    private val notified = mutableListOf<Pair<String, Boolean>>()
    private val notifier =
        object : ReminderNotifier {
            override fun notify(
                course: ReminderCourse,
                key: String,
                showName: Boolean,
            ) {
                notified += key to showName
            }
        }
    private val reminders = MedicineReminders(repository, store, ReminderScheduler(alarms), notifier) { now }

    private val course =
        MedicineCourse(
            id = "med-1",
            prescriptionId = "rx-1",
            line = 1,
            medicine = "Pantocid",
            strength = "40 mg",
            dose = "1 tablet",
            timing = null,
            times = listOf(LocalTime.of(7, 30), LocalTime.of(21, 0)),
            startDate = LocalDate.of(2026, 11, 27),
            endDate = LocalDate.of(2026, 12, 6),
            paused = false,
        )

    @Test
    fun `a sync keeps the courses on the phone and sets their alarms`() =
        runBlocking {
            coEvery { repository.medicines() } returns HealthResult.Success(listOf(course))

            reminders.sync()

            assertEquals(
                listOf("07:30", "21:00"),
                store.cache.courses
                    .single()
                    .times,
            )
            assertEquals(setOf("med-1@07:30", "med-1@21:00"), store.cache.scheduled.keys)
        }

    @Test
    fun `offline, the phone keeps ringing what it has`() =
        runBlocking {
            coEvery { repository.medicines() } returns HealthResult.Success(listOf(course))
            reminders.sync()
            val before = store.cache
            coEvery { repository.medicines() } returns HealthResult.Failure(HealthError.Network)

            reminders.sync()

            assertEquals(before, store.cache)
            assertTrue(alarms.cancelled.isEmpty())
        }

    @Test
    fun `when the consent was withdrawn every alarm and the phone's copy go`() =
        runBlocking {
            coEvery { repository.medicines() } returns HealthResult.Success(listOf(course))
            reminders.sync()
            coEvery { repository.medicines() } returns HealthResult.Failure(HealthError.ConsentNeeded)

            reminders.sync()

            assertEquals(ReminderCache(), store.cache)
            assertEquals(setOf("med-1@07:30", "med-1@21:00"), alarms.cancelled.toSet())
        }

    @Test
    fun `a reminder rings without names by default, with them once the user asked`() =
        runBlocking {
            coEvery { repository.medicines() } returns HealthResult.Success(listOf(course))
            reminders.sync()
            val due = store.cache.scheduled.getValue("med-1@21:00")
            now = ZonedDateTime.of(LocalDateTime.parse("2026-11-27T21:00"), ist)

            reminders.onAlarm("med-1@21:00", due)
            reminders.setShowNames(true)
            reminders.onAlarm("med-1@21:00", due)

            assertEquals(listOf("med-1@21:00" to false, "med-1@21:00" to true), notified)
        }

    @Test
    fun `after a restart the alarms come back from the phone's copy alone`() =
        runBlocking {
            coEvery { repository.medicines() } returns HealthResult.Success(listOf(course))
            reminders.sync()
            alarms.set.clear()
            coEvery { repository.medicines() } returns HealthResult.Failure(HealthError.Network)

            reminders.rescheduleAll()

            assertEquals(setOf("med-1@07:30", "med-1@21:00"), alarms.set.map { it.key }.toSet())
        }
}
