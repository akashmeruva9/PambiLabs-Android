package com.pambilabs.feature.bubble

import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.core.i18n.SupportedLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What one capture gave. A picture lives only in memory, and only until the question is answered. */
sealed interface CaptureOutcome {
    class Picture(
        val picture: ScreenPicture,
        val capturedAtMillis: Long,
    ) : CaptureOutcome

    /** The frame came out black: the app on screen hides itself (FLAG_SECURE). Nothing is sent. */
    data object Secure : CaptureOutcome

    /** The capture did not work (refused, or no frame came). */
    data object Failed : CaptureOutcome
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
)

/**
 * Hands state between the bubble's service, the capture service and the capture panel, which run as separate
 * Android components in the same process. Nothing here is written anywhere.
 */
@Singleton
class BubbleBus
    @Inject
    constructor() {
        private val _bubbleHidden = MutableStateFlow(false)

        /** True while the panel or the guide is up, so the bubble is not in the picture or in the way. */
        val bubbleHidden: StateFlow<Boolean> = _bubbleHidden.asStateFlow()

        private val _minimised = MutableStateFlow(false)

        /** True while the user has tucked the bubble into a slim tab on the screen edge. */
        val minimised: StateFlow<Boolean> = _minimised.asStateFlow()

        private val _capture = MutableStateFlow<CaptureOutcome?>(null)
        val capture: StateFlow<CaptureOutcome?> = _capture.asStateFlow()

        private val _guide = MutableStateFlow<GuideRequest?>(null)
        val guide: StateFlow<GuideRequest?> = _guide.asStateFlow()

        private var session: Pair<String, Long>? = null

        /** When the capture panel last came up, so the bubble can tell a launch that never happened (Xiaomi). */
        @Volatile var panelOpenedAtMillis: Long = 0L

        fun hideBubble(hidden: Boolean) {
            _bubbleHidden.value = hidden
        }

        fun minimise(minimised: Boolean) {
            _minimised.value = minimised
        }

        fun clearCapture() {
            _capture.value = null
        }

        fun deliver(outcome: CaptureOutcome) {
            _capture.value = outcome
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
