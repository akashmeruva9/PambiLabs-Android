package com.pambilabs.feature.bubble.live

import com.pambilabs.feature.bubble.live.SilenceDetector.Verdict
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SilenceDetectorTest {
    /** Feeds one level per 100 ms and returns the first verdict that is not Continue, with its time. */
    private fun run(
        detector: SilenceDetector,
        until: Long = 40_000,
        levels: (Long) -> Int,
    ): Pair<Verdict, Long> {
        var t = 0L
        while (t < until) {
            t += 100
            val v = detector.feed(levels(t), t)
            if (v != Verdict.Continue) return v to t
        }
        return Verdict.Continue to t
    }

    @Test
    fun `a question ends after a short quiet`() {
        val (v, at) = run(SilenceDetector(noSpeechMillis = 8_000)) { t -> if (t in 400..2_000) 9_000 else 300 }
        assertEquals(Verdict.Done, v)
        assertEquals(2_000 + SilenceDetector.SILENCE_MILLIS, at)
    }

    @Test
    fun `short pauses between words do not end it`() {
        val speech = { t: Long -> if (t <= 3_000 && (t / 100) % 8 != 0L) 9_000 else 300 }
        val (v, at) = run(SilenceDetector(noSpeechMillis = 8_000), levels = speech)
        assertEquals(Verdict.Done, v)
        assertEquals(3_000 + SilenceDetector.SILENCE_MILLIS, at)
    }

    @Test
    fun `a pause to think mid-sentence does not end the question`() {
        // "yeh kya hai…" (1.2 s pause) "…aur isko kaise bhejun": one question, sent after the second part.
        val speech = { t: Long -> if (t in 400..1_500 || t in 2_800..4_000) 9_000 else 300 }
        val (v, at) = run(SilenceDetector(noSpeechMillis = 8_000), levels = speech)
        assertEquals(Verdict.Done, v)
        assertEquals(4_000 + SilenceDetector.SILENCE_MILLIS, at)
    }

    @Test
    fun `it waits about two seconds of quiet, not less`() {
        val detector = SilenceDetector(noSpeechMillis = 8_000)
        val (v, at) = run(detector) { t -> if (t in 400..2_000) 9_000 else 300 }
        assertEquals(Verdict.Done, v)
        assertTrue(at - 2_000 >= 1_500, "ended ${at - 2_000} ms after the last word")
    }

    @Test
    fun `nothing said gives up without sending`() {
        val (v, at) = run(SilenceDetector(noSpeechMillis = 6_000)) { 300 }
        assertEquals(Verdict.NothingSaid, v)
        assertEquals(6_000, at)
    }

    @Test
    fun `one bump on the phone is not speech`() {
        val (v, _) = run(SilenceDetector(noSpeechMillis = 6_000)) { t -> if (t == 1_000L) 20_000 else 300 }
        assertEquals(Verdict.NothingSaid, v)
    }

    @Test
    fun `a noisy room needs a louder voice`() {
        // Traffic at 2,500: below the floor × 3, so it is not speech; the voice at 9,000 is.
        val noisy = SilenceDetector(noSpeechMillis = 6_000)
        assertEquals(Verdict.NothingSaid, run(noisy) { 2_500 }.first)
        val talking = SilenceDetector(noSpeechMillis = 6_000)
        assertEquals(Verdict.Done, run(talking) { t -> if (t in 500..1_500) 9_000 else 2_500 }.first)
    }

    @Test
    fun `it never listens past the limit`() {
        val talking = { t: Long -> if ((t / 100) % 6 != 0L) 9_000 else 300 }
        val (v, at) = run(SilenceDetector(noSpeechMillis = 6_000, maxMillis = 29_000), levels = talking)
        assertEquals(Verdict.Done, v)
        assertEquals(29_000, at)
    }

    @Test
    fun `a steady loud sound like a TV is not a question`() {
        val (v, _) = run(SilenceDetector(noSpeechMillis = 6_000, maxMillis = 29_000)) { 9_000 }
        assertEquals(Verdict.NothingSaid, v)
    }

    @Test
    fun `a cough is too short to be a question`() {
        val (v, _) = run(SilenceDetector(noSpeechMillis = 6_000)) { t -> if (t in 1_000..1_300) 15_000 else 300 }
        assertEquals(Verdict.NothingSaid, v)
    }
}
