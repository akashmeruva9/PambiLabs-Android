package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * INTERIM hand-written client for the "Routines: repeated tasks, on a schedule or with one tap" part of
 * docs/app-api.md. A routine never pays or submits on its own: a run stops at the review step like any chat task.
 */
internal interface RoutinesApi {
    suspend fun routines(): ApiResult<List<RoutineDto>>

    suspend fun createRoutine(
        idempotencyKey: String,
        body: NewRoutineBody,
    ): ApiResult<RoutineDto>

    /** Only the fields that are not null are sent; the others stay as they are. */
    suspend fun updateRoutine(
        id: String,
        body: RoutineChangesBody,
    ): ApiResult<RoutineDto>

    suspend fun deleteRoutine(id: String): ApiResult<Unit>

    /** 202 with the run's chat; 409 while the previous run is still going or waiting for the user. */
    suspend fun runRoutine(
        idempotencyKey: String,
        id: String,
    ): ApiResult<RoutineRunDto>

    suspend fun routineSuggestions(): ApiResult<List<RoutineSuggestionDto>>
}

// Every field but an id is optional and nullable, so a newer or partial answer never fails to parse, and the
// enum-like values (schedule kind, last_status) stay strings: the mapping to the app's types handles unknown ones.

@Serializable
internal data class RoutinesDto(
    val routines: List<RoutineDto> = emptyList(),
)

@Serializable
internal data class RoutineDto(
    val id: String,
    val title: String? = null,
    val prompt: String? = null,
    val schedule: ScheduleDto? = null,
    val enabled: Boolean? = null,
    @SerialName("chat_id") val chatId: String? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Also the body sent for a schedule. Null fields are left out of the request. */
@Serializable
internal data class ScheduleDto(
    val kind: String? = null,
    val time: String? = null,
    val days: List<Int>? = null,
    @SerialName("day_of_month") val dayOfMonth: Int? = null,
    val date: String? = null,
)

@Serializable
internal data class NewRoutineBody(
    val title: String,
    val prompt: String,
    val schedule: ScheduleDto,
    val enabled: Boolean,
)

@Serializable
internal data class RoutineChangesBody(
    val title: String? = null,
    val prompt: String? = null,
    val schedule: ScheduleDto? = null,
    val enabled: Boolean? = null,
)

@Serializable
internal data class RoutineRunDto(
    @SerialName("chat_id") val chatId: String? = null,
    val status: String? = null,
)

@Serializable
internal data class RoutineSuggestionsDto(
    val suggestions: List<RoutineSuggestionDto> = emptyList(),
)

@Serializable
internal data class RoutineSuggestionDto(
    val prompt: String? = null,
    val times: Int? = null,
    @SerialName("last_at") val lastAt: String? = null,
    @SerialName("schedule_hint") val scheduleHint: ScheduleDto? = null,
)
