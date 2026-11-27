package com.pambilabs.core.data.health

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ConnectionsApi
import com.pambilabs.core.data.network.HealthApi
import com.pambilabs.core.data.network.NewPrescriptionDto
import com.pambilabs.core.data.network.PrescriptionDto
import com.pambilabs.core.data.network.PrescriptionLineDto
import com.pambilabs.core.data.network.SavedFileDto
import com.pambilabs.core.data.network.TimeProposalDto
import com.pambilabs.core.data.network.TimesDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalTime

class BackendHealthRepositoryTest {
    private val api = mockk<HealthApi>()
    private val files = mockk<ConnectionsApi>()
    private val repository = BackendHealthRepository(api, files)

    @Test
    fun `problem codes become plain errors the screens can explain`() {
        assertEquals(HealthError.ConsentNeeded, BackendHealthRepository.errorFor(403, "health_consent_needed"))
        assertEquals(HealthError.ConsentNeeded, BackendHealthRepository.errorFor(403, null))
        assertEquals(HealthError.NotConfirmed, BackendHealthRepository.errorFor(409, "prescription_not_confirmed"))
        assertEquals(HealthError.StillReading, BackendHealthRepository.errorFor(409, "still_reading"))
        assertEquals(HealthError.Full, BackendHealthRepository.errorFor(409, "too_many_courses"))
        assertEquals(HealthError.SpeechOff, BackendHealthRepository.errorFor(503, "speech_off"))
        assertEquals(HealthError.NoSuchFile, BackendHealthRepository.errorFor(404, "no_such_file"))
        assertEquals(HealthError.NotFound, BackendHealthRepository.errorFor(404, null))
        assertEquals(HealthError.Unknown, BackendHealthRepository.errorFor(500, "something_new"))
    }

    @Test
    fun `unknown enum values are tolerated, and an unknown reorder value never allows reordering`() =
        runBlocking {
            coEvery { api.prescription("rx-1") } returns
                ApiResult.Ok(
                    PrescriptionDto(
                        id = "rx-1",
                        status = "thinking",
                        lines =
                            listOf(
                                PrescriptionLineDto(
                                    medicine = "X",
                                    timing = "at_bedtime",
                                    durationDays = JsonPrimitive("7"),
                                    confidence = "high",
                                    unclear = listOf("strength", "colour"),
                                    reorder = "later",
                                ),
                            ),
                    ),
                )

            val rx = (repository.prescription("rx-1") as HealthResult.Success).value

            assertEquals(ReadStatus.Unknown, rx.status)
            val line = rx.lines.single()
            assertEquals(1, line.n)
            assertEquals(null, line.timing)
            assertEquals(7, line.durationDays)
            assertEquals(setOf(LineField.Strength), line.unclear)
            assertEquals(Reorder.Restricted, line.reorder)
            assertTrue(line.needsCheck)
        }

    @Test
    fun `a failed reading says why`() =
        runBlocking {
            coEvery { api.prescription("rx-1") } returns
                ApiResult.Ok(PrescriptionDto("rx-1", status = "failed", reason = "not_a_prescription"))

            val rx = (repository.prescription("rx-1") as HealthResult.Success).value

            assertEquals(ReadFailure.NotAPrescription, rx.failure)
        }

    @Test
    fun `adding a prescription uploads the file with its label and then asks Pambi to read it`() =
        runBlocking {
            coEvery { files.uploadFile("k-up", "p.jpg", "Prescription 2026-11-27", "image/jpeg", any()) } returns
                ApiResult.Ok(SavedFileDto("file-1"))
            coEvery { api.addPrescription("k-read", "file-1") } returns
                ApiResult.Ok(NewPrescriptionDto("rx-1", "reading"))

            val r =
                repository.addPrescription(
                    "k-up",
                    "k-read",
                    byteArrayOf(1),
                    "image/jpeg",
                    "p.jpg",
                    "Prescription 2026-11-27",
                )

            assertEquals(HealthResult.Success("rx-1"), r)
        }

    @Test
    fun `an upload refused for size stops before a prescription is made`() =
        runBlocking {
            coEvery { files.uploadFile(any(), any(), any(), any(), any()) } returns ApiResult.Failure(413, null)

            val r = repository.addPrescription("a", "b", byteArrayOf(1), "image/jpeg", "p.jpg", "Prescription")

            assertEquals(HealthResult.Failure(HealthError.TooLarge), r)
            coVerify(exactly = 0) { api.addPrescription(any(), any()) }
        }

    @Test
    fun `a line without a medicine name is never sent`() =
        runBlocking {
            val r = repository.save("rx-1", listOf(LineEdit(medicine = "  ")), confirm = true)

            assertEquals(HealthResult.Failure(HealthError.Invalid), r)
        }

    @Test
    fun `proposals keep valid times, sorted, and skip a proposal without a start date`() =
        runBlocking {
            coEvery { api.reminderProposals("rx-1") } returns
                ApiResult.Ok(
                    TimesDto(
                        proposals =
                            listOf(
                                TimeProposalDto(
                                    line = 1,
                                    medicine = "A",
                                    times = listOf("21:00", "nope", "08:00"),
                                    startDate = "2026-11-27",
                                ),
                                TimeProposalDto(line = 2, medicine = "B", times = listOf("08:00")),
                            ),
                    ),
                )

            val plan = (repository.reminderPlan("rx-1") as HealthResult.Success).value

            assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(21, 0)), plan.proposals.single().times)
        }
}
