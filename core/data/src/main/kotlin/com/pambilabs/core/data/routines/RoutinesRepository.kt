package com.pambilabs.core.data.routines

/** The user's routines: repeated requests, on a schedule or run with one tap. */
interface RoutinesRepository {
    /** Next to run first, then paused ones, in the backend's order. */
    suspend fun routines(): RoutinesResult<List<Routine>>

    /** [idempotencyKey] stays the same when the same attempt is retried after no answer. */
    suspend fun create(
        idempotencyKey: String,
        title: String,
        prompt: String,
        schedule: RoutineSchedule,
        enabled: Boolean,
    ): RoutinesResult<Routine>

    suspend fun update(
        id: String,
        changes: RoutineChanges,
    ): RoutinesResult<Routine>

    /** The routine's chat and its history stay. */
    suspend fun delete(id: String): RoutinesResult<Unit>

    /** Runs it now, whatever the schedule, unless today's task limit is reached ([RoutineRun.started] false). */
    suspend fun run(
        idempotencyKey: String,
        id: String,
    ): RoutinesResult<RoutineRun>

    /** At most 5, most repeated first. */
    suspend fun suggestions(): RoutinesResult<List<RoutineSuggestion>>
}
