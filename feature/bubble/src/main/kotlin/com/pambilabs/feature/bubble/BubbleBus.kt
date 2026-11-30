package com.pambilabs.feature.bubble

import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.core.i18n.SupportedLanguage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What one picture of the screen gave. It lives only in memory, and only until the question is answered. */
sealed interface CaptureOutcome {
    class Picture(
        val picture: ScreenPicture,
        val capturedAtMillis: Long,
        /** The text the phone read on this frame (on-device), sent with the picture. */
        val text: List<com.pambilabs.core.data.screen.OcrLine> = emptyList(),
    ) : CaptureOutcome

    /** The frame came out black: the app on screen hides itself (FLAG_SECURE). Nothing is sent. */
    data object Secure : CaptureOutcome

    /** No frame came. */
    data object Failed : CaptureOutcome
}

/** Takes a fresh picture of the screen from the live share. */
fun interface FrameGrabber {
    suspend fun grab(): CaptureOutcome
}

/** The steps to show over the user's own app, after the panel closes. */
data class GuideRequest(
    val sessionId: String,
    val steps: List<GuideStep>,
    val index: Int,
    val captured: ScreenGeometry,
    val capturedAtMillis: Long,
    val moreSteps: Boolean,
    /** The answer's language ("hi-IN"), for speaking each step on the phone. */
    val language: String?,
    /** The spoken answer already says the first step: the guide shows it without saying it again. */
    val quietFirst: Boolean = false,
)

/**
 * Hands state between the bubble's service, the live share service and the share prompt, which run as separate
 * Android components in the same process. Nothing here is written anywhere.
 */
@Singleton
class BubbleBus
    @Inject
    constructor() {
        private val _bubbleHidden = MutableStateFlow(false)

        /** True while Android's share dialog is up, so the bubble is not in the way. */
        val bubbleHidden: StateFlow<Boolean> = _bubbleHidden.asStateFlow()

        private val _minimised = MutableStateFlow(false)

        /** True while the user has tucked the bubble into a slim tab on the screen edge. */
        val minimised: StateFlow<Boolean> = _minimised.asStateFlow()

        private val _live = MutableStateFlow(false)

        /** True while the user is sharing their screen with Pambi (from Android's dialog until Stop). */
        val live: StateFlow<Boolean> = _live.asStateFlow()

        private val _capturing = MutableStateFlow(false)

        /** True for the moment a picture is taken: Pambi's own windows go see-through so they are not in it. */
        val capturing: StateFlow<Boolean> = _capturing.asStateFlow()

        private val _lastAsked = MutableStateFlow(0L)

        /** When the user last asked something while sharing; the share stops by itself 10 minutes after. */
        val lastAsked: StateFlow<Long> = _lastAsked.asStateFlow()

        private val stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Asks the live share to stop (Stop on the card, turning the bubble off). */
        val stopSharingRequests: SharedFlow<Unit> = stopRequests.asSharedFlow()

        /** True while the guide watches the screen for the user's change (only then are signatures made). */
        @Volatile var watchScreen: Boolean = false

        /** The newest tiny grey picture of the screen from the live share, while [watchScreen]. */
        @Volatile var signature: com.pambilabs.feature.bubble.capture.FrameSignature? = null

        /** The live share's picture taker while it runs; null otherwise. */
        @Volatile var grabber: FrameGrabber? = null

        private val _guide = MutableStateFlow<GuideRequest?>(null)
        val guide: StateFlow<GuideRequest?> = _guide.asStateFlow()

        private var session: Pair<String, Long>? = null

        /**
         * The language the user last spoke with Pambi in through the bubble ("te-IN"), from the backend's answer. The
         * bubble's own lines are said in it when nothing more specific is known. In memory only.
         */
        @Volatile var lastLanguage: String? = null
            private set

        fun heardIn(language: String?) {
            language?.trim()?.takeIf { it.isNotEmpty() }?.let { lastLanguage = it }
        }

        /** When the share prompt last came up, so the bubble can tell a launch that never happened (Xiaomi). */
        @Volatile var panelOpenedAtMillis: Long = 0L

        fun hideBubble(hidden: Boolean) {
            _bubbleHidden.value = hidden
        }

        fun minimise(minimised: Boolean) {
            _minimised.value = minimised
        }

        fun setLive(live: Boolean) {
            _live.value = live
        }

        fun setCapturing(capturing: Boolean) {
            _capturing.value = capturing
        }

        fun asked(nowMillis: Long) {
            _lastAsked.value = nowMillis
        }

        fun stopSharing() {
            stopRequests.tryEmit(Unit)
        }

        fun showGuide(request: GuideRequest?) {
            _guide.value = request
        }

        /** The session the next question continues, while it is fresh (the server forgets it after 10 minutes). */
        fun liveSession(nowMillis: Long): String? = session?.takeIf { nowMillis - it.second < SESSION_MILLIS }?.first

        fun rememberSession(
            id: String,
            nowMillis: Long,
        ) {
            session = id to nowMillis
        }

        fun forgetSession() {
            session = null
        }

        private companion object {
            const val SESSION_MILLIS = 9 * 60_000L
        }
    }

/** The backend's language code for an app language: "hi" is "hi-IN"; Odia is "od-IN" in Sarvam's list. */
fun SupportedLanguage.backendCode(): String = if (this == SupportedLanguage.ODIA) "od-IN" else "$tag-IN"
