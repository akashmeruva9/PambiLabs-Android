package com.pambilabs.core.data.health

import java.time.LocalDate
import java.time.LocalTime

/** Prescriptions, medicine courses and the health consent (docs/app-api.md, "Health"). */
interface HealthRepository {
    /** Works without consent. */
    suspend fun status(): HealthResult<HealthStatus>

    suspend fun giveConsent(): HealthResult<Unit>

    /** Withdraws the consent; the backend deletes every reading and course. */
    suspend fun withdrawConsent(): HealthResult<Unit>

    suspend fun prescriptions(): HealthResult<List<PrescriptionSummary>>

    suspend fun prescription(id: String): HealthResult<Prescription>

    /**
     * Uploads the photo or PDF to Files (labelled [label]) and asks Pambi to read it. The two keys stay the same
     * when the same attempt is retried, so a retry never makes a second file or prescription. Returns its id.
     */
    suspend fun addPrescription(
        uploadKey: String,
        readKey: String,
        bytes: ByteArray,
        mimeType: String,
        fileName: String,
        label: String,
    ): HealthResult<String>

    /** Saves the user's lines; [confirm] marks them checked. Any change voids an earlier confirmation. */
    suspend fun save(
        id: String,
        lines: List<LineEdit>,
        confirm: Boolean,
    ): HealthResult<Prescription>

    suspend fun delete(id: String): HealthResult<Unit>

    /** [lang] is "hi-IN" and the like. */
    suspend fun speech(
        id: String,
        lang: String,
    ): HealthResult<List<SpeechPart>>

    suspend fun speechAudio(
        id: String,
        n: Int,
        lang: String,
    ): HealthResult<HealthAudio>

    suspend fun reminderPlan(id: String): HealthResult<ReminderPlan>

    suspend fun medicines(): HealthResult<List<MedicineCourse>>

    suspend fun addMedicine(
        idempotencyKey: String,
        prescriptionId: String,
        line: Int,
        times: List<LocalTime>,
        startDate: LocalDate,
        endDate: LocalDate?,
    ): HealthResult<MedicineCourse>

    suspend fun setPaused(
        id: String,
        paused: Boolean,
    ): HealthResult<MedicineCourse>

    suspend fun deleteMedicine(id: String): HealthResult<Unit>
}
