package com.pambilabs.feature.health

import androidx.compose.runtime.Immutable
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.feature.health.reminders.ReminderCourse
import com.pambilabs.feature.health.reminders.ReminderPlanner
import java.time.ZonedDateTime

/** The next medicine reminder, shown at the top of the health home. Display only: alarms are set elsewhere. */
@Immutable
data class NextDose(
    val medicine: String,
    val strength: String?,
    val dose: String?,
    val at: ZonedDateTime,
    /** Other medicines due at the same minute. */
    val alsoDue: Int = 0,
) {
    companion object {
        /** The soonest reminder strictly after [now], using the same rule as the alarms; null when none is due. */
        fun from(
            courses: List<MedicineCourse>,
            now: ZonedDateTime,
        ): NextDose? {
            val due =
                courses.flatMap { course ->
                    val planned =
                        ReminderCourse(
                            id = course.id,
                            medicine = course.medicine,
                            times = emptyList(),
                            startDate = course.startDate?.toString(),
                            endDate = course.endDate?.toString(),
                            paused = course.paused,
                        )
                    course.times.distinct().mapNotNull { time ->
                        ReminderPlanner.nextTrigger(planned, time, now)?.let { course to it }
                    }
                }
            val soonest = due.minByOrNull { it.second } ?: return null
            val (course, at) = soonest
            return NextDose(
                medicine = course.medicine,
                strength = course.strength,
                dose = course.dose,
                at = at,
                alsoDue = due.count { it.second == at && it.first.id != course.id },
            )
        }
    }
}
