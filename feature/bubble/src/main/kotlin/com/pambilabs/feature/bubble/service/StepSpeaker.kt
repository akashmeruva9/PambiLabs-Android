package com.pambilabs.feature.bubble.service

import android.content.Context
import android.speech.tts.TextToSpeech
import com.pambilabs.feature.bubble.live.SpeechLanguage
import java.util.Locale

/**
 * The phone's own text-to-speech, used for a guide step only when Pambi's voice for it (made by the server with the
 * answer, in the session's language) cannot be had, and for the "look again" line. When the phone has no voice for
 * the language, the step is still shown and announced to TalkBack; it is just not spoken.
 */
internal class StepSpeaker(
    context: Context,
) {
    private var ready = false
    private var pending: Pair<String, String?>? = null
    private val tts: TextToSpeech =
        TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            pending?.let { (text, lang) -> speak(text, lang) }
            pending = null
        }

    fun speak(
        text: String,
        language: String?,
    ) {
        if (!ready) {
            pending = text to language
            return
        }
        // The answer's language; with none, the one picked inside Pambi, else the phone's.
        val app =
            androidx.appcompat.app.AppCompatDelegate
                .getApplicationLocales()
                .get(0)
                ?.toLanguageTag()
        val code = SpeechLanguage.pick(language, app, Locale.getDefault().toLanguageTag())
        val locale = code?.let { SpeechLanguage.locale(it) } ?: Locale.getDefault()
        val ok = tts.setLanguage(locale)
        if (ok == TextToSpeech.LANG_MISSING_DATA || ok == TextToSpeech.LANG_NOT_SUPPORTED) return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE)
    }

    fun stop() {
        runCatching { tts.stop() }
    }

    fun shutdown() {
        runCatching {
            tts.stop()
            tts.shutdown()
        }
    }

    private companion object {
        const val UTTERANCE = "pambi-guide-step"
    }
}
