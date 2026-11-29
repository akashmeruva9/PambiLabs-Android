package com.pambilabs.core.data.scam

/** Scam Shield: is this message, link or screenshot a known scam? Nothing is stored on the device. */
interface ScamRepository {
    /**
     * Checks [text] and/or [image]. [idempotencyKey] stays the same when the same attempt is retried after no
     * answer. [language] is the app's chosen language, or null for the user's saved one. With [speak], the answer
     * carries a spoken summary to fetch with [audio].
     */
    suspend fun check(
        idempotencyKey: String,
        text: String?,
        image: ScamImage?,
        source: ScamSource,
        language: String?,
        speak: Boolean,
    ): ScamResult<ScamCheck>

    /** The spoken summary, or null when it is gone (it is held for a few minutes) or could not be fetched. */
    suspend fun audio(audioId: String): ScamAudio?

    /**
     * One of the user's own checks from the last day, as it was answered: the bubble's "Report scam" opens a
     * screen-help verdict here so the report sheet is filled from it. [ScamError.Server] when it is gone.
     */
    suspend fun recent(checkId: String): ScamResult<ScamCheck> = ScamResult.Failure(ScamError.Server)

    /**
     * Report it with Pambi: starts a task that fills the official form for the check [checkId] and stops before
     * Submit. [screenshot], when given, is first saved to the user's Pambi files so the task can attach it.
     * [idempotencyKey] stays the same when the same attempt is retried after no answer.
     */
    suspend fun report(
        idempotencyKey: String,
        checkId: String,
        request: ScamReportRequest,
        screenshot: ScamImage?,
    ): ScamReportResult
}
