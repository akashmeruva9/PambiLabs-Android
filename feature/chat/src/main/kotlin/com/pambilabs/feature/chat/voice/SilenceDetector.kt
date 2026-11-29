package com.pambilabs.feature.chat.voice

import com.pambilabs.core.data.voice.VoiceRecorder

/**
 * A copy of feature/bubble's SilenceDetector (feature modules do not depend on each other), with the same
 * values, so voice mode and the bubble decide "finished speaking" the same way. Move both to core/data when the
 * bubble work settles.
 *
 * Tells when the user has finished speaking, from the microphone's loudness polled about every 100 ms. Plain logic,
 * so it can be tested without a microphone.
 *
 * The first moments set the room's noise floor; speech is anything clearly louder (at least [minSpeech]). Once
 * speech was heard, [silenceMillis] of quiet ends the question. If nothing is said within [noSpeechMillis], Pambi
 * stops listening without sending anything.
 *
 * Noise is not a question: a short sound (a cough, a clap, a door) is under [minSpokenMillis] of loudness in all,
 * and a steady sound (a TV, a fan, traffic) never dips the way words do. Either way nothing is sent.
 */
internal class SilenceDetector(
    private val noSpeechMillis: Long,
    private val silenceMillis: Long = SILENCE_MILLIS,
    private val maxMillis: Long = VoiceRecorder.MAX_MILLIS,
    private val minSpeech: Int = MIN_SPEECH,
    private val minSpokenMillis: Long = MIN_SPOKEN_MILLIS,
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
    private var loudMillis = 0L
    private var dips = 0
    private var lastAt = 0L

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
        val step = (atMillis - lastAt).coerceAtLeast(0L)
        lastAt = atMillis
        if (level >= threshold) {
            loudMillis += step
            loudRun++
            // Two loud polls in a row: a word, not a tap on the phone.
            if (loudRun >= LOUD_RUN && heardAt < 0) heardAt = atMillis
            lastLoudAt = atMillis
        } else {
            if (loudRun > 0 && heard) dips++
            loudRun = 0
        }
        val words = loudMillis >= minSpokenMillis && dips >= MIN_DIPS
        return when {
            atMillis >= maxMillis -> if (heard && words) Verdict.Done else Verdict.NothingSaid
            heard && atMillis - lastLoudAt >= silenceMillis -> if (words) Verdict.Done else Verdict.NothingSaid
            !heard && atMillis >= noSpeechMillis -> Verdict.NothingSaid
            else -> Verdict.Continue
        }
    }

    companion object {
        /**
         * Quiet this long after speech ends the question. Long enough for a breath or a pause to think mid-sentence
         * (people asking in Hindi often pause between "yeh" and the rest); short enough that the answer still feels
         * quick.
         */
        const val SILENCE_MILLIS = 1_800L

        /** Less loudness than this in all is a sound, not a question. */
        const val MIN_SPOKEN_MILLIS = 450L

        /** Words rise and fall; a sound with no dip at all is steady noise. */
        private const val MIN_DIPS = 1
        const val MIN_SPEECH = 1_800
        private const val MAX_THRESHOLD = 6_000
        private const val NOISE_FACTOR = 3
        private const val LOUD_RUN = 2
        private const val CALIBRATE_MILLIS = 300L
    }
}
