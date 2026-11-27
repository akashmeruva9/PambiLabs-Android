package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * INTERIM hand-written client for the "Health: prescriptions, medicine reminders, emergency" part of
 * docs/app-api.md. Every call but [health] answers 403 `health_consent_needed` until the user has given the
 * `health_features` consent. Nothing here ever carries a "used for", diagnosis or condition field.
 */
internal interface HealthApi {
    suspend fun health(): ApiResult<HealthDto>

    suspend fun giveHealthConsent(version: String): ApiResult<Unit>

    suspend fun withdrawHealthConsent(): ApiResult<Unit>

    suspend fun prescriptions(): ApiResult<List<PrescriptionSummaryDto>>

    suspend fun addPrescription(
        idempotencyKey: String,
        fileId: String,
    ): ApiResult<NewPrescriptionDto>

    suspend fun prescription(id: String): ApiResult<PrescriptionDto>

    suspend fun savePrescription(
        id: String,
        body: PrescriptionLinesBody,
    ): ApiResult<PrescriptionDto>

    suspend fun deletePrescription(id: String): ApiResult<Unit>

    suspend fun prescriptionSpeech(
        id: String,
        lang: String,
    ): ApiResult<SpeechDto>

    /** Part [n] spoken, as audio bytes (audio/wav). */
    suspend fun prescriptionSpeechAudio(
        id: String,
        n: Int,
        lang: String,
    ): ApiResult<SpokenAudio>

    suspend fun reminderProposals(id: String): ApiResult<TimesDto>

    suspend fun medicines(): ApiResult<List<MedicineCourseDto>>

    suspend fun addMedicine(
        idempotencyKey: String,
        body: NewMedicineBody,
    ): ApiResult<MedicineCourseDto>

    suspend fun updateMedicine(
        id: String,
        body: MedicineChangesBody,
    ): ApiResult<MedicineCourseDto>

    suspend fun deleteMedicine(id: String): ApiResult<Unit>
}

// Every field but an id is optional and nullable, so a newer or partial answer never fails to parse, and the
// enum-like values (status, reason, form, timing, confidence, reorder) stay strings: the mapping to the app's types
// handles unknown ones. Numbers the backend may send as strings (duration_days) are taken as any JSON value.

@Serializable
internal data class HealthDto(
    val consent: HealthConsentDto? = null,
    val reader: String? = null,
)

@Serializable
internal data class HealthConsentDto(
    val given: Boolean? = null,
    val version: String? = null,
    @SerialName("given_at") val givenAt: String? = null,
)

@Serializable
internal data class PrescriptionsDto(
    val prescriptions: List<PrescriptionSummaryDto> = emptyList(),
)

@Serializable
internal data class PrescriptionSummaryDto(
    val id: String,
    val status: String? = null,
    val date: String? = null,
    @SerialName("line_count") val lineCount: Int? = null,
    val confirmed: Boolean? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class NewPrescriptionBody(
    @SerialName("file_id") val fileId: String,
)

@Serializable
internal data class NewPrescriptionDto(
    val id: String,
    val status: String? = null,
)

@Serializable
internal data class PrescriptionDto(
    val id: String,
    @SerialName("file_id") val fileId: String? = null,
    val status: String? = null,
    val reason: String? = null,
    val date: String? = null,
    @SerialName("doctor_name_present") val doctorNamePresent: Boolean? = null,
    @SerialName("patient_name_present") val patientNamePresent: Boolean? = null,
    val lines: List<PrescriptionLineDto> = emptyList(),
    @SerialName("confirmed_at") val confirmedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class PrescriptionLineDto(
    val n: Int? = null,
    @SerialName("as_written") val asWritten: String? = null,
    val medicine: String? = null,
    val strength: String? = null,
    val form: String? = null,
    val dose: String? = null,
    val frequency: String? = null,
    val timing: String? = null,
    @SerialName("duration_days") val durationDays: JsonElement? = null,
    val confidence: String? = null,
    val unclear: List<String>? = null,
    val reorder: String? = null,
)

/** The user's corrected list. Null fields are left out of the request. */
@Serializable
internal data class PrescriptionLinesBody(
    val lines: List<LineBody>,
    val confirm: Boolean,
)

@Serializable
internal data class LineBody(
    @SerialName("as_written") val asWritten: String? = null,
    val medicine: String,
    val strength: String? = null,
    val form: String? = null,
    val dose: String? = null,
    val frequency: String? = null,
    val timing: String? = null,
    @SerialName("duration_days") val durationDays: Int? = null,
)

@Serializable
internal data class SpeechDto(
    val lang: String? = null,
    val parts: List<SpeechPartDto> = emptyList(),
)

@Serializable
internal data class SpeechPartDto(
    val n: Int? = null,
    val text: String? = null,
)

@Serializable
internal data class TimesDto(
    val proposals: List<TimeProposalDto> = emptyList(),
    val skipped: List<SkippedLineDto> = emptyList(),
)

@Serializable
internal data class TimeProposalDto(
    val line: Int? = null,
    val medicine: String? = null,
    val strength: String? = null,
    val dose: String? = null,
    val timing: String? = null,
    val times: List<String> = emptyList(),
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
)

@Serializable
internal data class SkippedLineDto(
    val line: Int? = null,
    val why: String? = null,
)

@Serializable
internal data class MedicineCoursesDto(
    val courses: List<MedicineCourseDto> = emptyList(),
)

@Serializable
internal data class MedicineCourseDto(
    val id: String,
    @SerialName("prescription_id") val prescriptionId: String? = null,
    val line: Int? = null,
    val medicine: String? = null,
    val strength: String? = null,
    val dose: String? = null,
    val timing: String? = null,
    val times: List<String> = emptyList(),
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val paused: Boolean? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class NewMedicineBody(
    @SerialName("prescription_id") val prescriptionId: String,
    val line: Int,
    val times: List<String>,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String? = null,
)

/** Only the fields that are not null are sent. */
@Serializable
internal data class MedicineChangesBody(
    val times: List<String>? = null,
    val paused: Boolean? = null,
    @SerialName("end_date") val endDate: String? = null,
)

/** The `emergency` field of a stream `message` event: a trigger only, never the source of the numbers. */
@Serializable
internal data class StreamEmergencyDto(
    val reason: String? = null,
)

/** The stream's `prescription` event: a photo has been read. */
@Serializable
internal data class StreamPrescriptionDto(
    val id: String? = null,
    val status: String? = null,
)
