package com.pambilabs.core.data.routines

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * When a routine runs. Times are in the user's time zone (Asia/Kolkata). A kind the app does not know yet is
 * [Custom]: it is shown as "Custom" and its schedule is not offered for editing.
 */
sealed interface RoutineSchedule {
    /** Runs only when the user taps Run. */
    data object Manual : RoutineSchedule

    data class Once(
        val date: LocalDate,
        val time: LocalTime,
    ) : RoutineSchedule

    data class Daily(
        val time: LocalTime,
    ) : RoutineSchedule

    /** Monday to Friday. */
    data class Weekdays(
        val time: LocalTime,
    ) : RoutineSchedule

    /** On [days] (at least one). */
    data class Weekly(
        val days: Set<DayOfWeek>,
        val time: LocalTime,
    ) : RoutineSchedule

    /** On [dayOfMonth], 1 to 28, so it exists in every month. */
    data class Monthly(
        val dayOfMonth: Int,
        val time: LocalTime,
    ) : RoutineSchedule

    data class Custom(
        val kind: String,
    ) : RoutineSchedule
}

/** How the last run went. A value the app does not know yet is [Unknown] and shows no chip. */
enum class RoutineStatus {
    Running,

    /** Waiting for the user: a review, a code or an answer. */
    NeedsYou,
    Done,
    Failed,

    /** The previous run was still going or waiting, so this one did not start. */
    Skipped,
    Unknown,
}

/** A request the user wants done again and again. Its runs and replies appear in its own chat ([chatId]). */
data class Routine(
    val id: String,
    val title: String,
    val prompt: String,
    val schedule: RoutineSchedule,
    /** False while paused. */
    val enabled: Boolean,
    /** Empty when the backend did not send one. */
    val chatId: String,
    /** Null when paused, run only by tapping, or a "once" that has passed. */
    val nextRunAt: Instant?,
    val lastRunAt: Instant?,
    /** Null before the first run. */
    val lastStatus: RoutineStatus?,
)

/** A request the user made several times that is not a routine yet. */
data class RoutineSuggestion(
    val prompt: String,
    val times: Int,
    val lastAt: Instant?,
    /** A schedule guessed from when the requests were made, or null. */
    val scheduleHint: RoutineSchedule?,
)

/** The answer to "run it now". */
data class RoutineRun(
    /** The chat the run reports in; empty when the backend did not say. */
    val chatId: String,
    /**
     * False when the backend accepted the request but did not start a run because the user has started as many
     * tasks today as allowed ("status": "skipped"). It runs next time; this is not an error.
     */
    val started: Boolean,
)

/** What to send when creating a routine or changing one. Null fields stay as they are on a change. */
data class RoutineChanges(
    val title: String? = null,
    val prompt: String? = null,
    val schedule: RoutineSchedule? = null,
    val enabled: Boolean? = null,
)

/** Why a call failed. The screen maps each to a plain-language message with a next step. */
enum class RoutinesError {
    Network,
    SignedOut,

    /** It is not there any more (removed on another device). */
    NotFound,

    /** The title, request or schedule was refused (HTTP 400). */
    Invalid,

    /** The previous run is still going or waiting for the user (HTTP 409 on run). */
    Busy,

    /** The limit of 30 routines is reached (HTTP 409 on create). */
    Full,
    Unknown,
}

sealed interface RoutinesResult<out T> {
    data class Success<T>(
        val value: T,
    ) : RoutinesResult<T>

    data class Failure(
        val error: RoutinesError,
    ) : RoutinesResult<Nothing>
}

/** The backend's limits (docs/app-api.md), checked on the phone first so the user hears sooner. */
object RoutineLimits {
    const val MAX_TITLE = 60
    const val MIN_PROMPT = 3
    const val MAX_PROMPT = 500
    const val MAX_DAY_OF_MONTH = 28
    const val MAX_ROUTINES = 30
}
