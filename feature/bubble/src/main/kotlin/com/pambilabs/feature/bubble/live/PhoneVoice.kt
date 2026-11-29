package com.pambilabs.feature.bubble.live

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.pambilabs.feature.bubble.capture.Screens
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

    /** Says what went wrong and what to do, in the app's language. False when it could not be said. */
    suspend fun sayProblem(
        problem: LiveProblem,
        language: String?,
    ): Boolean

    /** Says one of the bubble's own lines (a string resource), in the app's language. */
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
            // No language given: the one picked inside Pambi, else the phone's.
            val appLocale =
                androidx.appcompat.app.AppCompatDelegate
                    .getApplicationLocales()
                    .get(0)
            val locale = language?.let { Locale.forLanguageTag(it) } ?: appLocale ?: Locale.getDefault()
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
        ): Boolean = say(Screens.localized(context).getString(line), language)

        override fun stop() {
            runCatching { tts?.stop() }
        }

        private companion object {
            const val INIT_MILLIS = 2_000L
        }
    }
