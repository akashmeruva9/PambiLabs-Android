package com.pambilabs.core.data.screen

/** What the user asked Pambi to do with the picture of their screen. */
enum class ScreenAction(
    internal val wire: String,
) {
    /** A spoken or typed question. */
    Ask("ask"),

    /** "What is this screen?" */
    Explain("explain"),

    /** Read the screen out in the user's language. */
    Translate("translate"),

    /** "Is this a scam?" */
    ScamCheck("scam_check"),

    /** The next step, on a fresh picture, in the same session. */
    Next("next"),
}

/** The screen at the moment of the picture, in real pixels. [rotation] is Surface.ROTATION_* (0 to 3). */
data class ScreenGeometry(
    val widthPx: Int,
    val heightPx: Int,
    val rotation: Int,
)

/** One picture of the screen, as a JPEG in memory. It is never written to disk. */
class ScreenPicture(
    val jpeg: ByteArray,
    /** Picture size over screen size (1.0 when not scaled down). */
    val scale: Double,
    val screen: ScreenGeometry,
)

/** A recorded spoken question, in memory. */
class SpokenQuestion(
    val bytes: ByteArray,
    val mimeType: String,
)

data class ScreenQuestion(
    val action: ScreenAction,
    val picture: ScreenPicture,
    val sessionId: String? = null,
    val text: String? = null,
    val audio: SpokenQuestion? = null,
    /** The app's language as a BCP-47 tag ("hi-IN"); the spoken language wins on the server. */
    val language: String? = null,
    /** For [ScreenAction.Translate]: the language to read the screen out in. */
    val targetLanguage: String? = null,
    /** The text the phone read on the screen itself (on-device), so Pambi points at what is really there. */
    val ocr: List<OcrLine> = emptyList(),
)

/** A line of text the phone read on its screen, and where it is on the picture. */
data class OcrLine(
    val text: String,
    val box: NormBox,
)

/** An app Pambi suggests opening (opening is not acting: anything that sends or pays stays the user's tap). */
data class OpenApp(
    val name: String,
    val packageName: String,
)

/** A rectangle on the picture, each side 0..1 of its width or height, origin top left. */
data class NormBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class GuideTarget(
    val box: NormBox,
    val label: String,
    val confidence: Float,
) {
    /** A ring is drawn only when the model is fairly sure; otherwise the spoken words carry the step. */
    val drawable: Boolean get() = confidence >= MIN_CONFIDENCE

    companion object {
        const val MIN_CONFIDENCE = 0.5f
    }
}

/** What the user does at a step, so the guide draws the right pointer. */
enum class GuideGesture {
    Tap,

    /** Type into the field. */
    Type,

    /** Scroll up, to find something above. */
    ScrollUp,

    /** Scroll down, to find something below. */
    ScrollDown,

    /** Just look at it. */
    Look,
    ;

    companion object {
        /** Unknown or missing values are a tap. */
        fun from(wire: String?): GuideGesture =
            when (wire) {
                "type" -> Type
                "scroll_up" -> ScrollUp
                "scroll_down" -> ScrollDown
                "look" -> Look
                else -> Tap
            }
    }
}

data class GuideStep(
    val n: Int,
    val say: String,
    val target: GuideTarget?,
    /** The target is a final button (Pay, Submit, Send...). The user decides; Pambi never presses it. */
    val finalAction: Boolean,
    val gesture: GuideGesture = GuideGesture.Tap,
    /** The step's line in the session's language and Pambi's voice (the same as the answers). */
    val audio: SpokenAnswerRef? = null,
)

enum class CautionKind { FinalStep, SensitiveInput, ScamSuspected, Unsure, Other }

data class Caution(
    val kind: CautionKind,
    val say: String,
)

/** What sensitive input the screen shows. Unknown future values count as sensitive. */
enum class Sensitivity { None, Otp, Password, Pin, Card, Aadhaar, Other }

data class ScreenInfo(
    val kind: String,
    val readable: Boolean,
    val sensitive: Sensitivity,
)

/** The verdict of the scam check. There is no "safe": the best it says is that it saw no signs. */
enum class ScamVerdict { LikelyScam, Suspicious, NoSigns }

enum class ScamActionKind { Call, OpenUrl, Advice, Other }

data class ScamAction(
    val id: String,
    val kind: ScamActionKind,
    val label: String,
    /** Only set for a target the app may open: tel:1930, tel:112 or an official reporting site. */
    val target: String?,
)

data class ScamReason(
    val code: String,
    val text: String,
)

data class ScamCheck(
    /** False when only the vision model looked (no scam checker): a first look, not a verdict. */
    val available: Boolean,
    val verdict: ScamVerdict,
    val scamType: String?,
    val reasons: List<ScamReason>,
    val actions: List<ScamAction>,
    val degraded: Boolean,
    /** The Scam Shield check behind the verdict, so the app can offer "Report scam"; null for a first look. */
    val checkId: String? = null,
)

data class SpokenAnswerRef(
    val id: String,
    val mimeType: String,
)

data class ScreenAnswer(
    val sessionId: String,
    val turn: Int,
    val heard: String?,
    val language: String?,
    val screen: ScreenInfo,
    val text: String,
    val audio: SpokenAnswerRef?,
    val steps: List<GuideStep>,
    val moreSteps: Boolean,
    val caution: Caution?,
    val suggestedGoal: String?,
    val scam: ScamCheck?,
    /** The spoken answer in pieces, played one after another; the first can start before the rest is ready. */
    val audioParts: List<SpokenAnswerRef> = listOfNotNull(audio),
    /** The app the next step happens in, when the user is not in it yet. */
    val openApp: OpenApp? = null,
)

/** Plain reasons a screen question did not work; the screen picks the words and the next step. */
enum class ScreenError {
    /** No connection or no answer in time. */
    Network,

    SignedOut,

    /** The user has not agreed to screen help (or took it back). */
    ConsentNeeded,

    /** The recording had no speech in it. */
    NotHeard,

    /** The picture or recording is too big. */
    TooLarge,

    /** Too many questions in a short time. */
    RateLimited,

    /** The earlier conversation about this screen has expired. */
    SessionGone,

    /** Pambi could not look right now; try again. */
    Unavailable,

    Unknown,
}

sealed interface ScreenResult<out T> {
    data class Success<T>(
        val value: T,
    ) : ScreenResult<T>

    data class Failure(
        val error: ScreenError,
    ) : ScreenResult<Nothing>
}

/** A spoken answer, ready to play from memory. */
class AnswerAudio(
    val bytes: ByteArray,
    val mimeType: String,
)
