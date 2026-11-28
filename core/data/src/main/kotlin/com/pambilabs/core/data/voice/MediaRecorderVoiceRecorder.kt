package com.pambilabs.core.data.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Records AAC in an MP4 file, which the speech service reads. The file sits in the app's private cache only while
 * recording and is deleted as soon as its bytes are read.
 */
@Singleton
internal class MediaRecorderVoiceRecorder
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : VoiceRecorder {
        private var recorder: MediaRecorder? = null
        private var file: File? = null
        private var startedAt = 0L

        @Synchronized
        override fun start(): Boolean {
            cancel()
            val target = File.createTempFile("voice", ".m4a", context.cacheDir)
            val made =
                runCatching {
                    newRecorder().apply {
                        setAudioSource(MediaRecorder.AudioSource.MIC)
                        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        setAudioChannels(1)
                        setAudioSamplingRate(SAMPLE_RATE)
                        setAudioEncodingBitRate(BIT_RATE)
                        setMaxDuration(VoiceRecorder.MAX_MILLIS.toInt() + GRACE_MILLIS)
                        setOutputFile(target.absolutePath)
                        prepare()
                        start()
                    }
                }.getOrNull()
            if (made == null) {
                target.delete()
                return false
            }
            recorder = made
            file = target
            startedAt = SystemClock.elapsedRealtime()
            return true
        }

        @Synchronized
        override fun stop(): Recording? {
            val active = recorder ?: return null
            val target = file
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            recorder = null
            file = null
            // stop() throws when no audio was captured yet; that is "nothing usable", not a crash.
            val stopped = runCatching { active.stop() }.isSuccess
            runCatching { active.release() }
            val bytes = if (stopped) runCatching { target?.readBytes() }.getOrNull() else null
            target?.delete()
            return if (bytes == null || bytes.isEmpty()) null else Recording(bytes, MIME_TYPE, elapsed)
        }

        @Synchronized
        override fun cancel() {
            recorder?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            file?.delete()
            recorder = null
            file = null
        }

        @Synchronized
        override fun level(): Int = recorder?.let { runCatching { it.maxAmplitude }.getOrNull() } ?: 0

        @Suppress("DEPRECATION")
        private fun newRecorder(): MediaRecorder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()

        private companion object {
            const val MIME_TYPE = "audio/mp4"
            const val SAMPLE_RATE = 16_000
            const val BIT_RATE = 32_000
            const val GRACE_MILLIS = 500
        }
    }
