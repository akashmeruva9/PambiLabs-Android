package com.pambilabs.core.data.health

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** The `health_features` consent text version the app shows (docs/app-api.md, "Consent"). */
const val HEALTH_CONSENT_VERSION: String = "health-2026-11-27"

/** Whether the user has agreed to the health features, and whether the server can read photos. */
data class HealthStatus(
    val consentGiven: Boolean,
    /** False when the server cannot read photos: the user types the lines in instead. */
    val readerOn: Boolean,
)

/** [Unknown] covers a value a newer backend may add; it is treated like reading still going on. */
enum class ReadStatus { Reading, Ready, Failed, Unknown }

/** Why a photo could not be read. A value the app does not know is [Error]. */
enum class ReadFailure { Unreadable, NotAPrescription, ReaderOff, Error }

enum class Timing { BeforeFood, AfterFood, Any }

/** The fields of a line that can be unclear. */
enum class LineField { Medicine, Strength, Dose, Frequency, Timing, DurationDays }

/**
 * Whether Pambi may reorder a line. A value the app does not know is taken as [Restricted]: an unknown answer
 * must never let Pambi reorder something it should not.
 */
enum class Reorder { Ok, Restricted }

data class PrescriptionSummary(
    val id: String,
    val status: ReadStatus,
    val date: LocalDate?,
    val lineCount: Int,
    val confirmed: Boolean,
    val createdAt: Instant?,
)

/** One line as read (or as the user corrected it). There is no "used for" field, and there never will be. */
data class PrescriptionLine(
    val n: Int,
    val asWritten: String?,
    val medicine: String?,
    val strength: String?,
    /** tablet, capsule, syrup ... kept as the backend's word, since new ones may come. */
    val form: String?,
    val dose: String?,
    /** "1-0-1", "0-0-½", "sos", or null when it could not be read. */
    val frequency: String?,
    val timing: Timing?,
    val durationDays: Int?,
    val lowConfidence: Boolean,
    val unclear: Set<LineField>,
    val reorder: Reorder,
) {
    /** The line needs the user's eye: read with low confidence or with a field that could not be read. */
    val needsCheck: Boolean get() = lowConfidence || unclear.isNotEmpty()
}

data class Prescription(
    val id: String,
    val status: ReadStatus,
    val failure: ReadFailure?,
    val date: LocalDate?,
    val lines: List<PrescriptionLine>,
    val confirmedAt: Instant?,
) {
    val confirmed: Boolean get() = confirmedAt != null
}

/** One line as the user corrected it, to save. Blank fields are sent as absent. */
data class LineEdit(
    val medicine: String,
    val asWritten: String? = null,
    val strength: String? = null,
    val form: String? = null,
    val dose: String? = null,
    val frequency: String? = null,
    val timing: Timing? = null,
    val durationDays: Int? = null,
)

/** What Pambi says when it reads a confirmed prescription aloud. Part 0 is the preface. */
data class SpeechPart(
    val n: Int,
    val text: String,
)

/** Spoken audio, kept in memory only. */
class HealthAudio(
    val bytes: ByteArray,
    val mimeType: String,
)

/** Proposed reminder times for one confirmed line. Nothing is scheduled until the user confirms them. */
data class ReminderProposal(
    val line: Int,
    val medicine: String,
    val strength: String?,
    val dose: String?,
    val timing: Timing?,
    val times: List<LocalTime>,
    val startDate: LocalDate,
    val endDate: LocalDate?,
)

enum class SkipReason { AsNeeded, Unclear, Other }

data class SkippedLine(
    val line: Int,
    val why: SkipReason,
)

data class ReminderPlan(
    val proposals: List<ReminderProposal>,
    val skipped: List<SkippedLine>,
)

/** A medicine course: the reminders for one line. The phone rings only on active days. */
data class MedicineCourse(
    val id: String,
    val prescriptionId: String,
    val line: Int,
    val medicine: String,
    val strength: String?,
    val dose: String?,
    val timing: Timing?,
    val times: List<LocalTime>,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val paused: Boolean,
)

/** Why a call failed. The screens map each one to a plain-language message with a next step. */
enum class HealthError {
    Network,
    SignedOut,

    /** 403 health_consent_needed: the user has not agreed (or withdrew on another device). */
    ConsentNeeded,

    /** 409 prescription_not_confirmed: the lines must be checked and confirmed first. */
    NotConfirmed,

    /** 409 still_reading. */
    StillReading,
    NotFound,

    /** 404 no_such_file: the uploaded photo is gone. */
    NoSuchFile,
    Invalid,

    /** A limit is reached: files, prescriptions or courses. */
    Full,

    /** 503 speech_off: the server cannot speak right now. */
    SpeechOff,
    TooLarge,
    UnsupportedType,

    /** The photo or document could not be read on the phone. */
    Unreadable,
    Unknown,
}

sealed interface HealthResult<out T> {
    data class Success<T>(
        val value: T,
    ) : HealthResult<T>

    data class Failure(
        val error: HealthError,
    ) : HealthResult<Nothing>
}

/** The backend's limits (docs/app-api.md), checked on the phone first so the user hears sooner. */
object HealthLimits {
    const val MAX_LINES = 20
    const val MAX_MEDICINE = 80
    const val MAX_TIMES = 6
    const val MAX_FILE_BYTES = 10L * 1024 * 1024
}
