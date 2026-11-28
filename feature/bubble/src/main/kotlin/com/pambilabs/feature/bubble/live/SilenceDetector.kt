package com.pambilabs.feature.bubble.live

import com.pambilabs.core.data.voice.VoiceRecorder

/**
 * Tells when the user has finished speaking, from the microphone's loudness polled about every 100 ms. Plain logic,
 * so it can be tested without a microphone.
 *
 * The first moments set the room's noise floor; speech is anything clearly louder (at least [minSpeech]). Once
 * speech was heard, [silenceMillis] of quiet ends the question. If nothing is said within [noSpeechMillis], Pambi
 * stops listening without sending anything.
 */
class SilenceDetector(
    private val noSpeechMillis: Long,
    private val silenceMillis: Long = SILENCE_MILLIS,
    private val maxMillis: Long = VoiceRecorder.MAX_MILLIS,
    private val minSpeech: Int = MIN_SPEECH,
) {
    enum class Verdict {
        /** Keep listening. */
        Continue,

        /** The user spoke and has stopped: send it. */
        Done,

        /** Nothing was said: stop and send nothing. */
        NothingSaid,
    }

    private var floor = Int.MAX_VALUE
    private var loudRun = 0
    private var heardAt = -1L
    private var lastLoudAt = -1L

    /** True once the user has started speaking. */
    val heard: Boolean get() = heardAt >= 0

    /** [level] 0..32767 since the last poll; [atMillis] since listening started. */
    fun feed(
        level: Int,
        atMillis: Long,
    ): Verdict {
        if (atMillis < CALIBRATE_MILLIS && level > 0) floor = minOf(floor, level)
        val noise = if (floor == Int.MAX_VALUE) 0 else floor
        val threshold = (noise * NOISE_FACTOR).coerceIn(minSpeech, MAX_THRESHOLD)
        if (level >= threshold) {
            loudRun++
            // Two loud polls in a row: a word, not a tap on the phone.
            if (loudRun >= LOUD_RUN && heardAt < 0) heardAt = atMillis
            lastLoudAt = atMillis
        } else {
            loudRun = 0
        }
        return when {
            atMillis >= maxMillis -> if (heard) Verdict.Done else Verdict.NothingSaid
            heard && atMillis - lastLoudAt >= silenceMillis -> Verdict.Done
            !heard && atMillis >= noSpeechMillis -> Verdict.NothingSaid
            else -> Verdict.Continue
        }
    }

    companion object {
        const val SILENCE_MILLIS = 1_200L
        const val MIN_SPEECH = 1_800
        private const val MAX_THRESHOLD = 6_000
        private const val NOISE_FACTOR = 3
        private const val LOUD_RUN = 2
        private const val CALIBRATE_MILLIS = 300L
    }
}
