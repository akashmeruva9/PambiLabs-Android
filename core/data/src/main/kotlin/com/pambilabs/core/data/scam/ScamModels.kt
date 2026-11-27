package com.pambilabs.core.data.scam

/** How sure Pambi is that a message is a scam. There is deliberately no "safe". */
enum class ScamVerdict { LikelyScam, Suspicious, NoSigns }

/** What the user can do next. Only kinds this app knows are kept; the backend picks them from a fixed list. */
enum class ScamActionKind { Call, OpenUrl, Guide, Advice }

data class ScamReason(
    val code: String,
    val text: String,
)

/** [target] is a `tel:` number or an https link for [ScamActionKind.Call] and [ScamActionKind.OpenUrl]. */
data class ScamAction(
    val id: String,
    val kind: ScamActionKind,
    val label: String,
    val target: String?,
)

/** The answer to one check, as the backend gave it (texts already in the user's language). */
data class ScamCheck(
    val checkId: String,
    val verdict: ScamVerdict,
    val scamType: String,
    val reasons: List<ScamReason>,
    val actions: List<ScamAction>,
    val spokenSummary: String,
    val language: String,
    val foundLinks: List<String>,
    val foundNumbers: List<String>,
    val foundUpiIds: List<String>,
    /** The full check could not run (the model was unavailable); the verdict then is never [ScamVerdict.NoSigns]. */
    val degraded: Boolean,
    val disclaimer: String,
    /** The spoken summary, to fetch with [ScamRepository.audio]; null when none was made. */
    val audioId: String?,
)

/** Where the check came from, for the backend's metrics only. */
enum class ScamSource(
    val wire: String,
) {
    ShareSheet("share_sheet"),
    Manual("manual"),
}

/** A screenshot, already downscaled and re-encoded (no EXIF). */
class ScamImage(
    val mimeType: String,
    val bytes: ByteArray,
)

enum class ScamError {
    /** No connection or no answer; safe to try again. */
    Network,
    SignedOut,

    /** Checked many messages recently; try later. */
    TooMany,

    /** The text or picture is too big. */
    TooLarge,

    /** The picture is not a JPEG, PNG or WebP, or could not be read. */
    BadImage,
    Server,
}

sealed interface ScamResult<out T> {
    data class Success<T>(
        val value: T,
    ) : ScamResult<T>

    data class Failure(
        val error: ScamError,
    ) : ScamResult<Nothing>
}

/** The spoken summary: the audio and its type. */
class ScamAudio(
    val bytes: ByteArray,
    val mimeType: String,
)
