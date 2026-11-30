package com.pambilabs.feature.bubble.live

import java.util.Locale

/**
 * Which language the bubble speaks in: the one the user is doing the task in. In order, the answer's own language
 * (from the backend), the conversation's last language, the language picked inside Pambi, then the phone's. Codes
 * are the backend's ("hi-IN"; Odia is "od-IN" there and "or" on Android).
 */
internal object SpeechLanguage {
    /** The first of [candidates] that names a language, as a backend code ("hi" becomes "hi-IN"); null if none. */
    fun pick(vararg candidates: String?): String? = candidates.firstNotNullOfOrNull { normalize(it) }

    fun normalize(tag: String?): String? {
        val t = tag?.trim()?.replace('_', '-')?.takeIf { it.isNotEmpty() } ?: return null
        val primary = t.substringBefore('-').lowercase()
        if (primary.length !in 2..3 || !primary.all { it in 'a'..'z' }) return null
        val lang = if (primary == "or") "od" else primary
        // The country, if one is named ("en-US"; a script such as "Latn" is skipped); India otherwise.
        val region =
            t
                .split('-')
                .drop(1)
                .firstOrNull { part -> part.length == 2 && part.all { it.isLetter() && it.code < 128 } }
                ?.uppercase() ?: "IN"
        return "$lang-$region"
    }

    /** The Android locale for a backend code: TTS voices and string resources know Odia as "or". */
    fun locale(code: String): Locale {
        val n = normalize(code) ?: return Locale.getDefault()
        val lang = n.substringBefore('-').let { if (it == "od") "or" else it }
        return Locale
            .Builder()
            .setLanguage(lang)
            .setRegion(n.substringAfter('-'))
            .build()
    }

    /**
     * The language a task's own words are in, told by their script ("बस बुक करो" is Hindi). Latin script (English or
     * Hinglish) says nothing, so the caller falls back. Devanagari is Hindi unless [devanagariAs] says Marathi.
     */
    fun ofText(
        text: String?,
        devanagariAs: String? = null,
    ): String? {
        if (text.isNullOrBlank()) return null
        val counts = HashMap<String, Int>()
        for (ch in text) {
            val lang = scriptLanguage(ch) ?: continue
            counts[lang] = (counts[lang] ?: 0) + 1
        }
        val top = counts.maxByOrNull { it.value }?.key ?: return null
        if (top == DEVANAGARI) {
            val hint = normalize(devanagariAs)
            return if (hint == "mr-IN") hint else "hi-IN"
        }
        return top
    }

    /**
     * Whether [localized] words can be said in [code]'s voice. When the phone has no strings for that language (a
     * language Pambi has not translated yet, or a bundle part never downloaded), Android gives the English ones;
     * those are said in English, never English words in a Telugu voice.
     */
    fun voiceFor(
        code: String,
        localized: String,
        english: String,
    ): String = if (localized == english && !code.startsWith("en")) ENGLISH else code

    const val ENGLISH = "en-IN"
    private const val DEVANAGARI = "deva"

    private fun scriptLanguage(ch: Char): String? =
        when (ch.code) {
            in 0x0900..0x097F -> DEVANAGARI
            in 0x0980..0x09FF -> "bn-IN"
            in 0x0A00..0x0A7F -> "pa-IN"
            in 0x0A80..0x0AFF -> "gu-IN"
            in 0x0B00..0x0B7F -> "od-IN"
            in 0x0B80..0x0BFF -> "ta-IN"
            in 0x0C00..0x0C7F -> "te-IN"
            in 0x0C80..0x0CFF -> "kn-IN"
            in 0x0D00..0x0D7F -> "ml-IN"
            else -> null
        }
}
