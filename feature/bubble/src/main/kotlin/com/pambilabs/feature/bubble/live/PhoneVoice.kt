package com.pambilabs.feature.bubble.live

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * The phone's own voice, for the few things the bubble has to say that have no voice of Pambi's: a problem ("No
 * connection, tap me to try again") and an answer whose audio could not be fetched. The bubble is voice first, so
 * these are spoken, not shown; words show only when this also fails (no voice for the language on the phone).
 */
interface PhoneVoice {
    /** Says [text]; returns once it has been said. False when it could not be said. */
    suspend fun say(
        text: String,
        language: String?,
    ): Boolean

    /** Says what went wrong and what to do, in [language] (else the app's). False when it could not be said. */
    suspend fun sayProblem(
        problem: LiveProblem,
        language: String?,
    ): Boolean

    /**
     * Says one of the bubble's own lines (a string resource) in [language], the task's: the line comes from that
     * language's strings and the phone's voice is set to it. With no [language], the app's, else the phone's.
     */
    suspend fun sayLine(
        line: Int,
        language: String?,
    ): Boolean

    fun stop()
}

@Singleton
internal class AndroidPhoneVoice
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : PhoneVoice {
        private var tts: TextToSpeech? = null
        private var ready: CompletableDeferred<Boolean>? = null

        private suspend fun engine(): TextToSpeech? {
            val wait =
                ready ?: CompletableDeferred<Boolean>().also { d ->
                    ready = d
                    tts = TextToSpeech(context) { status -> d.complete(status == TextToSpeech.SUCCESS) }
                }
            val ok = withTimeoutOrNull(INIT_MILLIS) { wait.await() } ?: false
            return if (ok) tts else null
        }

        override suspend fun say(
            text: String,
            language: String?,
        ): Boolean {
            if (text.isBlank()) return false
            val engine = engine() ?: return false
            // The task's language; with none, the one picked inside Pambi, else the phone's.
            val locale = SpeechLanguage.locale(speakingIn(language))
            val set = engine.setLanguage(locale)
            if (set == TextToSpeech.LANG_MISSING_DATA || set == TextToSpeech.LANG_NOT_SUPPORTED) return false
            val id = UUID.randomUUID().toString()
            return suspendCancellableCoroutine { cont ->
                engine.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == id && cont.isActive) cont.resume(true)
                        }

                        override fun onStop(
                            utteranceId: String?,
                            interrupted: Boolean,
                        ) {
                            if (utteranceId == id && cont.isActive) cont.resume(true)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId == id && cont.isActive) cont.resume(false)
                        }

                        override fun onError(
                            utteranceId: String?,
                            errorCode: Int,
                        ) {
                            if (utteranceId == id && cont.isActive) cont.resume(false)
                        }
                    },
                )
                cont.invokeOnCancellation { runCatching { engine.stop() } }
                if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS && cont.isActive) {
                    cont.resume(false)
                }
            }
        }

        override suspend fun sayProblem(
            problem: LiveProblem,
            language: String?,
        ): Boolean = sayLine(problemWords(problem), language)

        override suspend fun sayLine(
            line: Int,
            language: String?,
        ): Boolean {
            // The words come from that language's strings, not the app's: a Telugu task hears Telugu.
            val code = speakingIn(language)
            val words = inLanguage(code).getString(line)
            val english = inLanguage(SpeechLanguage.ENGLISH).getString(line)
            return say(words, SpeechLanguage.voiceFor(code, words, english))
        }

        /** [language] if given, else the language picked inside Pambi, else the phone's. */
        private fun speakingIn(language: String?): String {
            val app =
                androidx.appcompat.app.AppCompatDelegate
                    .getApplicationLocales()
                    .get(0)
                    ?.toLanguageTag()
            return SpeechLanguage.pick(language, app, Locale.getDefault().toLanguageTag()) ?: SpeechLanguage.ENGLISH
        }

        @android.annotation.SuppressLint("AppBundleLocaleChanges")
        private fun inLanguage(code: String): android.content.res.Resources {
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(SpeechLanguage.locale(code))
            return context.createConfigurationContext(config).resources
        }

        override fun stop() {
            runCatching { tts?.stop() }
        }

        private companion object {
            const val INIT_MILLIS = 2_000L
        }
    }
