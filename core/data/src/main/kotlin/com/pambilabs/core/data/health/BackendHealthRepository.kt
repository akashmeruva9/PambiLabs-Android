package com.pambilabs.core.data.health

import com.pambilabs.core.data.connections.BackendConnectionsRepository
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ConnectionsApi
import com.pambilabs.core.data.network.HealthApi
import com.pambilabs.core.data.network.LineBody
import com.pambilabs.core.data.network.MedicineChangesBody
import com.pambilabs.core.data.network.MedicineCourseDto
import com.pambilabs.core.data.network.NewMedicineBody
import com.pambilabs.core.data.network.PrescriptionDto
import com.pambilabs.core.data.network.PrescriptionLineDto
import com.pambilabs.core.data.network.PrescriptionLinesBody
import com.pambilabs.core.data.network.PrescriptionSummaryDto
import com.pambilabs.core.data.network.TimeProposalDto
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject

internal class BackendHealthRepository
    @Inject
    constructor(
        private val api: HealthApi,
        private val files: ConnectionsApi,
    ) : HealthRepository {
        override suspend fun status(): HealthResult<HealthStatus> =
            api.health().toResult {
                HealthStatus(consentGiven = it.consent?.given == true, readerOn = it.reader != "off")
            }

        override suspend fun giveConsent(): HealthResult<Unit> =
            api.giveHealthConsent(HEALTH_CONSENT_VERSION).toResult { }

        override suspend fun withdrawConsent(): HealthResult<Unit> = api.withdrawHealthConsent().toResult { }

        override suspend fun prescriptions(): HealthResult<List<PrescriptionSummary>> =
            api.prescriptions().toResult { list -> list.map { it.toSummary() } }

        override suspend fun prescription(id: String): HealthResult<Prescription> =
            api.prescription(id).toResult { it.toPrescription() }

        override suspend fun addPrescription(
            uploadKey: String,
            readKey: String,
            bytes: ByteArray,
            mimeType: String,
            fileName: String,
            label: String,
        ): HealthResult<String> {
            if (bytes.isEmpty()) return HealthResult.Failure(HealthError.Unreadable)
            if (bytes.size > HealthLimits.MAX_FILE_BYTES) return HealthResult.Failure(HealthError.TooLarge)
            // The bytes live only for this call; the photo is kept on the server encrypted under the user's key.
            val file =
                when (val uploaded = files.uploadFile(uploadKey, fileName, label, mimeType, bytes)) {
                    is ApiResult.Ok -> uploaded.value
                    is ApiResult.Failure -> return HealthResult.Failure(errorFor(uploaded.status, uploaded.code))
                    ApiResult.Offline -> return HealthResult.Failure(HealthError.Network)
                    ApiResult.SignedOut -> return HealthResult.Failure(HealthError.SignedOut)
                }
            return api.addPrescription(readKey, file.id).toResult { it.id }
        }

        override suspend fun save(
            id: String,
            lines: List<LineEdit>,
            confirm: Boolean,
        ): HealthResult<Prescription> {
            val body =
                PrescriptionLinesBody(
                    lines =
                        lines.map {
                            LineBody(
                                asWritten = it.asWritten.clean(),
                                medicine = it.medicine.trim(),
                                strength = it.strength.clean(),
                                form = it.form.clean(),
                                dose = it.dose.clean(),
                                frequency = it.frequency.clean(),
                                timing = it.timing?.let(::timingValue),
                                durationDays = it.durationDays,
                            )
                        },
                    confirm = confirm,
                )
            if (body.lines.isEmpty() ||
                body.lines.size > HealthLimits.MAX_LINES ||
                body.lines.any { it.medicine.isEmpty() || it.medicine.length > HealthLimits.MAX_MEDICINE }
            ) {
                return HealthResult.Failure(HealthError.Invalid)
            }
            return api.savePrescription(id, body).toResult { it.toPrescription() }
        }

        override suspend fun delete(id: String): HealthResult<Unit> = api.deletePrescription(id).toResult { }

        override suspend fun speech(
            id: String,
            lang: String,
        ): HealthResult<List<SpeechPart>> =
            api.prescriptionSpeech(id, lang).toResult { dto ->
                dto.parts
                    .mapIndexedNotNull { index, part ->
                        part.text?.takeIf { it.isNotBlank() }?.let { SpeechPart(part.n ?: index, it) }
                    }.sortedBy { it.n }
            }

        override suspend fun speechAudio(
            id: String,
            n: Int,
            lang: String,
        ): HealthResult<HealthAudio> =
            api.prescriptionSpeechAudio(id, n, lang).toResult { HealthAudio(it.bytes, it.mimeType) }

        override suspend fun reminderPlan(id: String): HealthResult<ReminderPlan> =
            api.reminderProposals(id).toResult { dto ->
                ReminderPlan(
                    proposals = dto.proposals.mapNotNull { it.toProposal() },
                    skipped =
                        dto.skipped.mapNotNull { s ->
                            s.line?.let {
                                SkippedLine(
                                    it,
                                    when (s.why) {
                                        "as_needed" -> SkipReason.AsNeeded
                                        "unclear" -> SkipReason.Unclear
                                        else -> SkipReason.Other
                                    },
                                )
                            }
                        },
                )
            }

        override suspend fun medicines(): HealthResult<List<MedicineCourse>> =
            api.medicines().toResult { list -> list.mapNotNull { it.toCourse() } }

        override suspend fun addMedicine(
            idempotencyKey: String,
            prescriptionId: String,
            line: Int,
            times: List<LocalTime>,
            startDate: LocalDate,
            endDate: LocalDate?,
        ): HealthResult<MedicineCourse> {
            val clock = times.map { CLOCK.format(it) }.distinct().sorted()
            if (clock.isEmpty() || clock.size > HealthLimits.MAX_TIMES) return HealthResult.Failure(HealthError.Invalid)
            val body = NewMedicineBody(prescriptionId, line, clock, startDate.toString(), endDate?.toString())
            return when (val r = api.addMedicine(idempotencyKey, body)) {
                is ApiResult.Ok -> {
                    r.value.toCourse()?.let { HealthResult.Success(it) }
                        ?: HealthResult.Failure(HealthError.Unknown)
                }

                else -> {
                    r.toResult { error("unreachable") }
                }
            }
        }

        override suspend fun setPaused(
            id: String,
            paused: Boolean,
        ): HealthResult<MedicineCourse> =
            when (val r = api.updateMedicine(id, MedicineChangesBody(paused = paused))) {
                is ApiResult.Ok -> {
                    r.value.toCourse()?.let { HealthResult.Success(it) }
                        ?: HealthResult.Failure(HealthError.Unknown)
                }

                else -> {
                    r.toResult { error("unreachable") }
                }
            }

        override suspend fun deleteMedicine(id: String): HealthResult<Unit> = api.deleteMedicine(id).toResult { }

        private fun <T, R> ApiResult<T>.toResult(transform: (T) -> R): HealthResult<R> =
            when (this) {
                is ApiResult.Ok -> HealthResult.Success(transform(value))
                is ApiResult.Failure -> HealthResult.Failure(errorFor(status, code))
                ApiResult.Offline -> HealthResult.Failure(HealthError.Network)
                ApiResult.SignedOut -> HealthResult.Failure(HealthError.SignedOut)
            }

        internal companion object {
            private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

            /** The stable problem code first, then the status. The detail sentence is never shown or parsed. */
            @Suppress("MagicNumber", "CyclomaticComplexMethod")
            fun errorFor(
                status: Int,
                code: String?,
            ): HealthError =
                when (code) {
                    "health_consent_needed" -> {
                        HealthError.ConsentNeeded
                    }

                    "prescription_not_confirmed" -> {
                        HealthError.NotConfirmed
                    }

                    "still_reading" -> {
                        HealthError.StillReading
                    }

                    "speech_off" -> {
                        HealthError.SpeechOff
                    }

                    "no_such_file" -> {
                        HealthError.NoSuchFile
                    }

                    "too_many_prescriptions", "too_many_courses" -> {
                        HealthError.Full
                    }

                    else -> {
                        when (status) {
                            400, 422 -> HealthError.Invalid
                            403 -> HealthError.ConsentNeeded
                            404 -> HealthError.NotFound
                            409 -> HealthError.Full
                            413 -> HealthError.TooLarge
                            415 -> HealthError.UnsupportedType
                            503 -> HealthError.SpeechOff
                            else -> HealthError.Unknown
                        }
                    }
                }

            fun statusOf(value: String?): ReadStatus =
                when (value) {
                    "reading" -> ReadStatus.Reading
                    "ready" -> ReadStatus.Ready
                    "failed" -> ReadStatus.Failed
                    else -> ReadStatus.Unknown
                }

            fun failureOf(value: String?): ReadFailure =
                when (value) {
                    "unreadable" -> ReadFailure.Unreadable
                    "not_a_prescription" -> ReadFailure.NotAPrescription
                    "reader_off" -> ReadFailure.ReaderOff
                    else -> ReadFailure.Error
                }

            fun timingOf(value: String?): Timing? =
                when (value) {
                    "before_food" -> Timing.BeforeFood
                    "after_food" -> Timing.AfterFood
                    "any" -> Timing.Any
                    else -> null
                }

            fun timingValue(timing: Timing): String =
                when (timing) {
                    Timing.BeforeFood -> "before_food"
                    Timing.AfterFood -> "after_food"
                    Timing.Any -> "any"
                }

            fun fieldOf(value: String): LineField? =
                when (value) {
                    "medicine" -> LineField.Medicine
                    "strength" -> LineField.Strength
                    "dose" -> LineField.Dose
                    "frequency" -> LineField.Frequency
                    "timing" -> LineField.Timing
                    "duration_days" -> LineField.DurationDays
                    else -> null
                }

            fun parseDate(text: String?): LocalDate? =
                try {
                    text?.let { LocalDate.parse(it) }
                } catch (_: DateTimeParseException) {
                    null
                }

            fun parseClock(text: String?): LocalTime? =
                try {
                    text?.let { LocalTime.parse(it) }
                } catch (_: DateTimeParseException) {
                    null
                }
        }
    }

private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun PrescriptionSummaryDto.toSummary() =
    PrescriptionSummary(
        id = id,
        status = BackendHealthRepository.statusOf(status),
        date = BackendHealthRepository.parseDate(date),
        lineCount = lineCount ?: 0,
        confirmed = confirmed == true,
        createdAt = BackendConnectionsRepository.parseTime(createdAt),
    )

private fun PrescriptionDto.toPrescription(): Prescription {
    val readStatus = BackendHealthRepository.statusOf(status)
    return Prescription(
        id = id,
        status = readStatus,
        failure = if (readStatus == ReadStatus.Failed) BackendHealthRepository.failureOf(reason) else null,
        date = BackendHealthRepository.parseDate(date),
        lines = lines.mapIndexed { index, line -> line.toLine(index + 1) },
        confirmedAt = BackendConnectionsRepository.parseTime(confirmedAt),
    )
}

private fun PrescriptionLineDto.toLine(position: Int): PrescriptionLine {
    // A field that could not be read is listed in `unclear`; a field the backend named that the app does not
    // know is ignored, and the line is still marked for checking by its low confidence.
    val unclearFields = unclear.orEmpty().mapNotNull { BackendHealthRepository.fieldOf(it) }.toSet()
    return PrescriptionLine(
        n = n ?: position,
        asWritten = asWritten.clean(),
        medicine = medicine.clean(),
        strength = strength.clean(),
        form = form.clean(),
        dose = dose.clean(),
        frequency = frequency.clean(),
        timing = BackendHealthRepository.timingOf(timing),
        durationDays = (durationDays as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toIntOrNull() },
        lowConfidence = confidence != "high",
        unclear = unclearFields,
        reorder = if (reorder == "ok") Reorder.Ok else Reorder.Restricted,
    )
}

private fun TimeProposalDto.toProposal(): ReminderProposal? {
    val number = line ?: return null
    val start = BackendHealthRepository.parseDate(startDate) ?: return null
    return ReminderProposal(
        line = number,
        medicine = medicine.clean().orEmpty(),
        strength = strength.clean(),
        dose = dose.clean(),
        timing = BackendHealthRepository.timingOf(timing),
        times = times.mapNotNull { BackendHealthRepository.parseClock(it) }.distinct().sorted(),
        startDate = start,
        endDate = BackendHealthRepository.parseDate(endDate),
    )
}

/** A course without a line number or a time to ring at cannot be scheduled, and is left out. */
private fun MedicineCourseDto.toCourse(): MedicineCourse? {
    val clock = times.mapNotNull { BackendHealthRepository.parseClock(it) }.distinct().sorted()
    if (clock.isEmpty()) return null
    return MedicineCourse(
        id = id,
        prescriptionId = prescriptionId.orEmpty(),
        line = line ?: 0,
        medicine = medicine.clean().orEmpty(),
        strength = strength.clean(),
        dose = dose.clean(),
        timing = BackendHealthRepository.timingOf(timing),
        times = clock,
        startDate = BackendHealthRepository.parseDate(startDate),
        endDate = BackendHealthRepository.parseDate(endDate),
        paused = paused == true,
    )
}
