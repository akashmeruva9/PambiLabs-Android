package com.pambilabs.core.data.screen

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Screen help ("Pambi Bubble"): one picture of the screen and a question go to Pambi, and a spoken answer with
 * where to tap comes back. Pambi only guides; it never taps anything.
 */
interface ScreenHelpRepository {
    /** [idempotencyKey] stays the same when the same question is retried after no answer. */
    suspend fun ask(
        idempotencyKey: String,
        question: ScreenQuestion,
    ): ScreenResult<ScreenAnswer>

    /** The spoken answer by its id (held by the server for five minutes). */
    suspend fun audio(ref: SpokenAnswerRef): ScreenResult<AnswerAudio>

    /**
     * The user started speaking: the server opens its connections to the model and the speech service now, so the
     * answer does not wait for them. Sends nothing about the user. Best effort.
     */
    suspend fun warm() {}

    /** Ends the conversation about the screen now, so the server forgets it. Best effort. */
    suspend fun endSession(sessionId: String)

    /** Records the user's "Turn on" on the screen-help notice, with the version of the words they saw. */
    suspend fun grantConsent(): ScreenResult<Unit>

    /** Takes the consent back (turning the bubble off). */
    suspend fun withdrawConsent(): ScreenResult<Unit>

    companion object {
        /** The backend's name for this consent. */
        const val CONSENT = "screen_help"

        /** Names the notice text the user saw. Change it whenever the words of the notice change. */
        const val CONSENT_VERSION = "bubble-2026-11-28"
    }
}

/** The bubble's switches, kept on the phone. Settings reads them; the bubble feature writes them. */
interface BubblePrefs {
    /** True while the user wants the bubble on screen. */
    val enabled: Flow<Boolean>

    /** True once the user agreed to the screen-help notice (and has not taken it back). */
    val consentGiven: Flow<Boolean>

    suspend fun setEnabled(value: Boolean)

    suspend fun setConsentGiven(value: Boolean)

    /** True when the user wants the bubble's answers as words too (Pambi speaks them; off by default). */
    val showWords: Flow<Boolean> get() = flowOf(false)

    suspend fun setShowWords(value: Boolean) {}
}
