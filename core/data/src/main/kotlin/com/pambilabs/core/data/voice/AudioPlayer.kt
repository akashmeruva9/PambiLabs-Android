package com.pambilabs.core.data.voice

/** Plays a spoken reply out loud. */
interface AudioPlayer {
    /** Plays the audio now, replacing anything still playing. Returns when it has finished or been stopped. */
    suspend fun play(
        audio: ByteArray,
        mimeType: String,
    )

    /** Stops at once, for example when the user starts to speak. */
    fun stop()
}

/** Whether Pambi speaks its replies when the user spoke to it. On unless the user turned it off in Settings. */
interface SpeakReplies {
    suspend fun isEnabled(): Boolean

    val enabled: kotlinx.coroutines.flow.Flow<Boolean>

    suspend fun setEnabled(value: Boolean)
}
