package com.pambilabs.core.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Plays from memory, so the audio is never written to a file. A reply is ducking-friendly speech: other audio
 * lowers while it plays and comes back after.
 */
@Singleton
internal class MediaPlayerAudioPlayer
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : AudioPlayer {
        private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        private var player: MediaPlayer? = null
        private var focus: AudioFocusRequest? = null
        private var finish: (() -> Unit)? = null

        override suspend fun play(
            audio: ByteArray,
            mimeType: String,
        ) {
            stop()
            suspendCancellableCoroutine { cont ->
                val attributes =
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                val request =
                    AudioFocusRequest
                        .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attributes)
                        .build()
                audioManager.requestAudioFocus(request)
                val mp = MediaPlayer()
                val done = {
                    release()
                    if (cont.isActive) cont.resume(Unit)
                }
                synchronized(this) {
                    player = mp
                    focus = request
                    finish = done
                }
                cont.invokeOnCancellation { release() }
                runCatching {
                    mp.setAudioAttributes(attributes)
                    mp.setDataSource(BytesDataSource(audio))
                    mp.setOnCompletionListener { done() }
                    mp.setOnErrorListener { _, _, _ ->
                        done()
                        true
                    }
                    mp.setOnPreparedListener { it.start() }
                    mp.prepareAsync()
                }.onFailure { done() }
            }
        }

        override fun stop() {
            val pending = synchronized(this) { finish }
            if (pending != null) pending() else release()
        }

        @Synchronized
        private fun release() {
            player?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            focus?.let { audioManager.abandonAudioFocusRequest(it) }
            player = null
            focus = null
            finish = null
        }

        private class BytesDataSource(
            private val bytes: ByteArray,
        ) : MediaDataSource() {
            override fun readAt(
                position: Long,
                buffer: ByteArray,
                offset: Int,
                size: Int,
            ): Int {
                if (position >= bytes.size) return -1
                val n = minOf(size, bytes.size - position.toInt())
                System.arraycopy(bytes, position.toInt(), buffer, offset, n)
                return n
            }

            override fun getSize(): Long = bytes.size.toLong()

            override fun close() = Unit
        }
    }
