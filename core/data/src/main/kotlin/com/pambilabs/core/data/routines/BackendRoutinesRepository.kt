package com.pambilabs.core.data.routines

import com.pambilabs.core.data.connections.BackendConnectionsRepository
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.NewRoutineBody
import com.pambilabs.core.data.network.RoutineChangesBody
import com.pambilabs.core.data.network.RoutineDto
import com.pambilabs.core.data.network.RoutineSuggestionDto
import com.pambilabs.core.data.network.RoutinesApi
import com.pambilabs.core.data.network.ScheduleDto
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject

internal class BackendRoutinesRepository
    @Inject
    constructor(
        private val api: RoutinesApi,
    ) : RoutinesRepository {
        override suspend fun routines(): RoutinesResult<List<Routine>> =
            api.routines().toResult(Call.Read) { list -> list.map { it.toRoutine() } }

        override suspend fun create(
            idempotencyKey: String,
            title: String,
            prompt: String,
            schedule: RoutineSchedule,
            enabled: Boolean,
        ): RoutinesResult<Routine> {
            val dto = scheduleDto(schedule) ?: return RoutinesResult.Failure(RoutinesError.Invalid)
            return api
                .createRoutine(idempotencyKey, NewRoutineBody(title.trim(), prompt.trim(), dto, enabled))
                .toResult(Call.Create) { it.toRoutine() }
        }

        override suspend fun update(
            id: String,
            changes: RoutineChanges,
        ): RoutinesResult<Routine> {
            val schedule =
                changes.schedule?.let { scheduleDto(it) ?: return RoutinesResult.Failure(RoutinesError.Invalid) }
            val body =
                RoutineChangesBody(
                    title = changes.title?.trim(),
                    prompt = changes.prompt?.trim(),
                    schedule = schedule,
                    enabled = changes.enabled,
                )
            return api.updateRoutine(id, body).toResult(Call.Change) { it.toRoutine() }
        }

        override suspend fun delete(id: String): RoutinesResult<Unit> = api.deleteRoutine(id).toResult(Call.Change) { }

        override suspend fun run(
            idempotencyKey: String,
            id: String,
        ): RoutinesResult<RoutineRun> =
            api.runRoutine(idempotencyKey, id).toResult(Call.Run) {
                // Only "skipped" means nothing started; "running" or a status this app does not know yet counts as
                // started, so the user is sent to the chat rather than told wrongly that nothing happened.
                RoutineRun(chatId = it.chatId.orEmpty(), started = it.status != "skipped")
            }

        override suspend fun suggestions(): RoutinesResult<List<RoutineSuggestion>> =
            api.routineSuggestions().toResult(Call.Read) { list -> list.mapNotNull { it.toSuggestion() } }

        private enum class Call { Read, Create, Change, Run }

        private fun <T, R> ApiResult<T>.toResult(
            call: Call,
            transform: (T) -> R,
        ): RoutinesResult<R> =
            when (this) {
                is ApiResult.Ok -> RoutinesResult.Success(transform(value))
                is ApiResult.Failure -> RoutinesResult.Failure(errorFor(status, call))
                ApiResult.Offline -> RoutinesResult.Failure(RoutinesError.Network)
                ApiResult.SignedOut -> RoutinesResult.Failure(RoutinesError.SignedOut)
            }

        @Suppress("MagicNumber")
        private fun errorFor(
            status: Int,
            call: Call,
        ): RoutinesError =
            when (status) {
                400, 422 -> RoutinesError.Invalid
                404 -> RoutinesError.NotFound
                409 -> if (call == Call.Run) RoutinesError.Busy else RoutinesError.Full
                else -> RoutinesError.Unknown
            }

        internal companion object {
            private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

            /** The app's schedule as the backend's object; null for a [RoutineSchedule.Custom], which is never sent. */
            fun scheduleDto(schedule: RoutineSchedule): ScheduleDto? =
                when (schedule) {
                    RoutineSchedule.Manual -> {
                        ScheduleDto(kind = "none")
                    }

                    is RoutineSchedule.Once -> {
                        ScheduleDto(kind = "once", time = TIME.format(schedule.time), date = schedule.date.toString())
                    }

                    is RoutineSchedule.Daily -> {
                        ScheduleDto(kind = "daily", time = TIME.format(schedule.time))
                    }

                    is RoutineSchedule.Weekdays -> {
                        ScheduleDto(kind = "weekdays", time = TIME.format(schedule.time))
                    }

                    is RoutineSchedule.Weekly -> {
                        if (schedule.days.isEmpty()) {
                            null
                        } else {
                            ScheduleDto(
                                kind = "weekly",
                                time = TIME.format(schedule.time),
                                days = schedule.days.map { it.value }.sorted(),
                            )
                        }
                    }

                    is RoutineSchedule.Monthly -> {
                        ScheduleDto(
                            kind = "monthly",
                            time = TIME.format(schedule.time),
                            dayOfMonth = schedule.dayOfMonth,
                        )
                    }

                    is RoutineSchedule.Custom -> {
                        null
                    }
                }

            /**
             * The backend's schedule object as the app's. A kind the app does not know, or a known kind with missing
             * or unreadable fields, becomes [RoutineSchedule.Custom], so it is shown but never edited.
             */
            fun scheduleOf(dto: ScheduleDto?): RoutineSchedule {
                val kind = dto?.kind ?: return RoutineSchedule.Manual
                if (kind == "none") return RoutineSchedule.Manual
                val time = parseClock(dto.time) ?: return RoutineSchedule.Custom(kind)
                return when (kind) {
                    "once" -> {
                        parseDate(dto.date)?.let { RoutineSchedule.Once(it, time) }
                    }

                    "daily" -> {
                        RoutineSchedule.Daily(time)
                    }

                    "weekdays" -> {
                        RoutineSchedule.Weekdays(time)
                    }

                    "weekly" -> {
                        val days =
                            dto.days
                                .orEmpty()
                                .filter { it in 1..7 }
                                .map { DayOfWeek.of(it) }
                                .toSet()
                        if (days.isEmpty()) null else RoutineSchedule.Weekly(days, time)
                    }

                    "monthly" -> {
                        dto.dayOfMonth
                            ?.takeIf { it in 1..RoutineLimits.MAX_DAY_OF_MONTH }
                            ?.let { RoutineSchedule.Monthly(it, time) }
                    }

                    else -> {
                        null
                    }
                } ?: RoutineSchedule.Custom(kind)
            }

            fun statusOf(value: String?): RoutineStatus? =
                when (value) {
                    null -> null
                    "running" -> RoutineStatus.Running
                    "needs_you" -> RoutineStatus.NeedsYou
                    "done" -> RoutineStatus.Done
                    "failed" -> RoutineStatus.Failed
                    "skipped" -> RoutineStatus.Skipped
                    else -> RoutineStatus.Unknown
                }

            private fun parseClock(text: String?): LocalTime? =
                try {
                    text?.let { LocalTime.parse(it) }
                } catch (_: DateTimeParseException) {
                    null
                }

            private fun parseDate(text: String?): LocalDate? =
                try {
                    text?.let { LocalDate.parse(it) }
                } catch (_: DateTimeParseException) {
                    null
                }
        }
    }

private fun RoutineDto.toRoutine(): Routine =
    Routine(
        id = id,
        title = title.orEmpty(),
        prompt = prompt.orEmpty(),
        schedule = BackendRoutinesRepository.scheduleOf(schedule),
        enabled = enabled ?: true,
        chatId = chatId.orEmpty(),
        nextRunAt = BackendConnectionsRepository.parseTime(nextRunAt),
        lastRunAt = BackendConnectionsRepository.parseTime(lastRunAt),
        lastStatus = BackendRoutinesRepository.statusOf(lastStatus),
    )

/** A suggestion with no request text is of no use and is left out. */
private fun RoutineSuggestionDto.toSuggestion(): RoutineSuggestion? {
    val text = prompt?.trim().orEmpty()
    if (text.isEmpty()) return null
    return RoutineSuggestion(
        prompt = text,
        times = times ?: 0,
        lastAt = BackendConnectionsRepository.parseTime(lastAt),
        scheduleHint =
            scheduleHint
                ?.let { BackendRoutinesRepository.scheduleOf(it) }
                ?.takeUnless { it is RoutineSchedule.Custom },
    )
}
