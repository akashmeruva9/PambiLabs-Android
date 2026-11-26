package com.pambilabs.core.data.routines

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.NewRoutineBody
import com.pambilabs.core.data.network.RoutineChangesBody
import com.pambilabs.core.data.network.RoutineDto
import com.pambilabs.core.data.network.RoutineRunDto
import com.pambilabs.core.data.network.RoutineSuggestionDto
import com.pambilabs.core.data.network.RoutinesApi
import com.pambilabs.core.data.network.ScheduleDto
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class BackendRoutinesRepositoryTest {
    private val api = FakeRoutinesApi()
    private val repo = BackendRoutinesRepository(api)

    @Test
    fun `routines map to the app's types, unknown kinds and statuses included`() =
        runTest {
            api.routines =
                ApiResult.Ok(
                    listOf(
                        RoutineDto(
                            id = "r1",
                            title = "Weekly milk",
                            prompt = "Order milk",
                            schedule = ScheduleDto("weekly", "08:00", listOf(1, 4)),
                            enabled = true,
                            chatId = "c1",
                            nextRunAt = "2026-12-01T02:30:00Z",
                            lastStatus = "needs_you",
                        ),
                        RoutineDto(id = "r2", schedule = ScheduleDto("every_full_moon"), lastStatus = "teleported"),
                        RoutineDto(id = "r3", schedule = ScheduleDto("weekly", "08:00", emptyList())),
                        RoutineDto(id = "r4"),
                    ),
                )

            val list = (repo.routines() as RoutinesResult.Success).value

            assertEquals(
                Routine(
                    id = "r1",
                    title = "Weekly milk",
                    prompt = "Order milk",
                    schedule = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), LocalTime.of(8, 0)),
                    enabled = true,
                    chatId = "c1",
                    nextRunAt = Instant.parse("2026-12-01T02:30:00Z"),
                    lastRunAt = null,
                    lastStatus = RoutineStatus.NeedsYou,
                ),
                list[0],
            )
            assertEquals(RoutineSchedule.Custom("every_full_moon"), list[1].schedule)
            assertEquals(RoutineStatus.Unknown, list[1].lastStatus)
            assertEquals(RoutineSchedule.Custom("weekly"), list[2].schedule)
            assertEquals(RoutineSchedule.Manual, list[3].schedule)
            assertNull(list[3].lastStatus)
            assertEquals(true, list[3].enabled)
        }

    @Test
    fun `every known schedule kind is read`() {
        val t = LocalTime.of(21, 30)
        assertEquals(RoutineSchedule.Manual, BackendRoutinesRepository.scheduleOf(ScheduleDto("none")))
        assertEquals(
            RoutineSchedule.Once(LocalDate.of(2026, 12, 5), t),
            BackendRoutinesRepository.scheduleOf(ScheduleDto("once", "21:30", date = "2026-12-05")),
        )
        assertEquals(RoutineSchedule.Daily(t), BackendRoutinesRepository.scheduleOf(ScheduleDto("daily", "21:30")))
        assertEquals(
            RoutineSchedule.Weekdays(t),
            BackendRoutinesRepository.scheduleOf(ScheduleDto("weekdays", "21:30")),
        )
        assertEquals(
            RoutineSchedule.Monthly(5, t),
            BackendRoutinesRepository.scheduleOf(ScheduleDto("monthly", "21:30", dayOfMonth = 5)),
        )
        assertEquals(
            RoutineSchedule.Custom("monthly"),
            BackendRoutinesRepository.scheduleOf(ScheduleDto("monthly", "21:30", dayOfMonth = 31)),
        )
        assertEquals(RoutineSchedule.Custom("daily"), BackendRoutinesRepository.scheduleOf(ScheduleDto("daily", "9pm")))
    }

    @Test
    fun `creating sends the schedule in the backend's shape, trimmed`() =
        runTest {
            repo.create(
                "k1",
                "  Milk ",
                " Order milk ",
                RoutineSchedule.Weekly(setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY), LocalTime.of(8, 5)),
                true,
            )

            assertEquals(
                NewRoutineBody("Milk", "Order milk", ScheduleDto("weekly", "08:05", listOf(1, 4)), true),
                api.created,
            )
            assertEquals("k1", api.createKey)
        }

    @Test
    fun `a custom schedule is never sent`() =
        runTest {
            val result = repo.update("r1", RoutineChanges(schedule = RoutineSchedule.Custom("x")))

            assertEquals(RoutinesResult.Failure(RoutinesError.Invalid), result)
            assertNull(api.changed)
        }

    @Test
    fun `a change carries only what changed`() =
        runTest {
            repo.update("r1", RoutineChanges(enabled = false))

            assertEquals(RoutineChangesBody(enabled = false), api.changed)
        }

    @Test
    fun `a 409 is busy for a run and full for a create`() =
        runTest {
            api.run = ApiResult.Failure(409, null)
            api.create = ApiResult.Failure(409, null)

            assertEquals(RoutinesResult.Failure(RoutinesError.Busy), repo.run("k", "r1"))
            assertEquals(
                RoutinesResult.Failure(RoutinesError.Full),
                repo.create("k", "t", "prompt", RoutineSchedule.Manual, true),
            )
        }

    @Test
    fun `a run returns its chat, and other failures map to plain errors`() =
        runTest {
            assertEquals(RoutinesResult.Success(RoutineRun("c9", started = true)), repo.run("k", "r1"))
            api.run = ApiResult.Offline
            assertEquals(RoutinesResult.Failure(RoutinesError.Network), repo.run("k", "r1"))
            api.run = ApiResult.Failure(404, null)
            assertEquals(RoutinesResult.Failure(RoutinesError.NotFound), repo.run("k", "r1"))
            api.run = ApiResult.SignedOut
            assertEquals(RoutinesResult.Failure(RoutinesError.SignedOut), repo.run("k", "r1"))
        }

    @Test
    fun `a run skipped for today's limit is a success that did not start`() =
        runTest {
            api.run = ApiResult.Ok(RoutineRunDto("c9", "skipped"))

            assertEquals(RoutinesResult.Success(RoutineRun("c9", started = false)), repo.run("k", "r1"))
        }

    @Test
    fun `suggestions drop empty ones and unknown schedule hints`() =
        runTest {
            api.suggestions =
                ApiResult.Ok(
                    listOf(
                        RoutineSuggestionDto("Order milk", 3, null, ScheduleDto("daily", "07:00")),
                        RoutineSuggestionDto("  ", 4),
                        RoutineSuggestionDto("Check PNR", 2, null, ScheduleDto("lunar")),
                    ),
                )

            val list = (repo.suggestions() as RoutinesResult.Success).value

            assertEquals(2, list.size)
            assertEquals(RoutineSchedule.Daily(LocalTime.of(7, 0)), list[0].scheduleHint)
            assertNull(list[1].scheduleHint)
        }
}

private class FakeRoutinesApi : RoutinesApi {
    var routines: ApiResult<List<RoutineDto>> = ApiResult.Ok(emptyList())
    var create: ApiResult<RoutineDto> = ApiResult.Ok(RoutineDto("new"))
    var run: ApiResult<RoutineRunDto> = ApiResult.Ok(RoutineRunDto("c9", "running"))
    var suggestions: ApiResult<List<RoutineSuggestionDto>> = ApiResult.Ok(emptyList())
    var created: NewRoutineBody? = null
    var createKey: String? = null
    var changed: RoutineChangesBody? = null

    override suspend fun routines() = routines

    override suspend fun createRoutine(
        idempotencyKey: String,
        body: NewRoutineBody,
    ): ApiResult<RoutineDto> {
        createKey = idempotencyKey
        created = body
        return create
    }

    override suspend fun updateRoutine(
        id: String,
        body: RoutineChangesBody,
    ): ApiResult<RoutineDto> {
        changed = body
        return ApiResult.Ok(RoutineDto(id))
    }

    override suspend fun deleteRoutine(id: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun runRoutine(
        idempotencyKey: String,
        id: String,
    ): ApiResult<RoutineRunDto> = run

    override suspend fun routineSuggestions() = suggestions
}
