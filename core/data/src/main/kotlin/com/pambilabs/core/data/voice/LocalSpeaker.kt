package com.pambilabs.core.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the app's own words aloud on the phone (an approval card, a family suggestion, who wants to link), in the
 * app's language. Used where there is no spoken reply from the backend: the text is built here from string resources
 * and structured values, never from model or page text.
 */
interface LocalSpeaker {
    val speaking: StateFlow<Boolean>

    /** Replaces anything this speaker is saying. Does nothing when the phone has no voice for [locale]. */
    fun speak(
        text: String,
        locale: Locale,
    )

    fun stop()
}

/**
 * Android's text-to-speech engine, started on first use. It prefers a voice that works without the network, so the
 * words stay on the phone where the engine allows it.
 */
@Singleton
internal class AndroidLocalSpeaker
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LocalSpeaker {
        private val speakingNow = MutableStateFlow(false)
        override val speaking: StateFlow<Boolean> = speakingNow.asStateFlow()

        private var engine: TextToSpeech? = null
        private var ready = false
        private var pending: Pair<String, Locale>? = null

        @Synchronized
        override fun speak(
            text: String,
            locale: Locale,
        ) {
            if (text.isBlank()) return
            val tts = engine ?: create()
            if (!ready) {
                pending = text to locale
                return
            }
            say(tts, text, locale)
        }

        @Synchronized
        override fun stop() {
            pending = null
            engine?.stop()
            speakingNow.value = false
        }

        private fun create(): TextToSpeech {
            val tts =
                TextToSpeech(context) { status ->
                    synchronized(this) {
                        ready = status == TextToSpeech.SUCCESS
                        val next = pending
                        pending = null
                        if (ready && next != null) engine?.let { say(it, next.first, next.second) }
                    }
                }
            tts.setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        speakingNow.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        speakingNow.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        speakingNow.value = false
                    }

                    override fun onStop(
                        utteranceId: String?,
                        interrupted: Boolean,
                    ) {
                        speakingNow.value = false
                    }
                },
            )
            engine = tts
            return tts
        }

        private fun say(
            tts: TextToSpeech,
            text: String,
            locale: Locale,
        ) {
            val available = tts.isLanguageAvailable(locale)
            if (available < TextToSpeech.LANG_AVAILABLE) return
            val offline =
                runCatching { tts.voices }
                    .getOrNull()
                    ?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                    ?.minByOrNull { it.latency }
            if (offline != null) tts.voice = offline else tts.language = locale
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }
