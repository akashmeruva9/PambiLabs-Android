package com.pambilabs.core.data.voice

/** A finished recording. It lives in memory only and is never written anywhere the user can find. */
class Recording(
    val bytes: ByteArray,
    /** The audio type, as the backend takes it in the Content-Type header. */
    val mimeType: String,
    val durationMillis: Long,
)

/** Records the user speaking. Needs the microphone permission, which the screen asks for before [start]. */
interface VoiceRecorder {
    /** Starts recording. False when the microphone cannot be used right now. */
    fun start(): Boolean

    /** Stops and returns what was recorded, or null if nothing usable came out. */
    fun stop(): Recording?

    /** Stops and throws the recording away. */
    fun cancel()

    /**
     * How loud the microphone was since the last call, 0 to 32767 (0 when not recording or not known). Polled about
     * every 100 ms to tell when the user has stopped speaking.
     */
    fun level(): Int = 0

    companion object {
        /** The speech service takes at most 30 seconds. */
        const val MAX_MILLIS = 29_000L

        /** Anything shorter is a stray tap, not a request. */
        const val MIN_MILLIS = 700L
    }
}
