package com.pambilabs.feature.bubble.service

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Says each guide step out loud with the phone's own text-to-speech, so nothing more leaves the phone. When the
 * phone has no voice for the language, the step is still shown and announced to TalkBack; it is just not spoken.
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
        val locale = language?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
        val ok = tts.setLanguage(locale)
        if (ok == TextToSpeech.LANG_MISSING_DATA || ok == TextToSpeech.LANG_NOT_SUPPORTED) return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE)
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
