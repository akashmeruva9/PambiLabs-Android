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

/**
 * Where "Report it with Pambi" files the report (docs/scam-report.md in the backend). Pambi fills [Chakshu] and
 * [NcrpSuspect] and stops before Submit; for [NcrpComplaint] (money lost) it only writes the complaint text, after
 * the user has called 1930.
 */
enum class ScamReportPortal(
    val wire: String,
    /** Longest description the portal takes. */
    val maxDescription: Int,
    /** Shortest description the portal takes. */
    val minDescription: Int,
    /** Largest screenshot the portal takes, in bytes. */
    val maxScreenshot: Int,
) {
    Chakshu("chakshu", 500, 30, 2 * 1024 * 1024),
    NcrpSuspect("ncrp_suspect", 500, 100, 5 * 1024 * 1024),
    NcrpComplaint("ncrp_complaint", 1500, 200, 5 * 1024 * 1024),
}

/** How the scam reached the user. */
enum class ScamMedium(
    val wire: String,
) {
    Call("call"),
    Sms("sms"),
    WhatsApp("whatsapp"),
    Other("other"),
}

/**
 * What the user confirmed or typed on the confirm sheet. [sender] and [link] are the full values: the check only
 * showed them masked. [amount] and [transactionId] are sent only with [moneyLost], and only if the user typed them.
 */
data class ScamReportRequest(
    val portal: ScamReportPortal,
    val medium: ScamMedium,
    val sender: String,
    val link: String,
    /** The date it came, as YYYY-MM-DD. */
    val receivedOn: String,
    val description: String,
    val moneyLost: Boolean,
    val amount: String = "",
    val transactionId: String = "",
)

/** The report's task started in its own chat; open [chatId] to follow it. */
data class ScamReportStarted(
    val chatId: String,
    val assisted: Boolean,
    val call1930First: Boolean,
)

enum class ScamReportError {
    /** No connection or no answer; safe to try again with the same key. */
    Network,
    SignedOut,

    /** The check is older than a day or the server restarted: check the message again. */
    CheckExpired,

    /** Money was lost: call 1930 first; only the complaint text can be written. */
    MoneyLost,

    /** Chakshu takes the last 30 days only. */
    TooOld,

    /** A field the portal would not take (the sender, the link, the description's length). */
    Invalid,

    /** Five reports today, or the daily task limit. */
    TooMany,
    Server,
}

sealed interface ScamReportResult {
    data class Started(
        val value: ScamReportStarted,
    ) : ScamReportResult

    data class Failed(
        val error: ScamReportError,
    ) : ScamReportResult
}
