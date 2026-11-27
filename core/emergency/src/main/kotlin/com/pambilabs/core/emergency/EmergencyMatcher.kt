package com.pambilabs.core.emergency

import com.pambilabs.core.data.health.EmergencyReason
import java.text.Normalizer
import java.util.Locale

/**
 * Finds emergency words in what the user typed, on the phone, before anything is sent. No network, no model.
 *
 * Text is normalised (Unicode NFC, lower case, joiners removed, punctuation as spaces) and split into words. A
 * phrase matches whole words in order:
 * - Latin script (English, Hinglish): each word must equal the phrase's word, or that word plus a plural "s"
 *   ("accidentally" is not "accident"). A short list of neighbouring words rules out common false alarms
 *   ("emergency fund", "accident insurance", "suicide squad", "not an emergency").
 * - Indian scripts: each word must start with the phrase's word, since these languages add endings to a word
 *   ("बेहोशी" for "बेहोश"). Matching always starts at the beginning of a word, never inside one.
 *
 * Distress words win over medical ones, so Tele-MANAS comes first when both appear.
 */
object EmergencyMatcher {
    fun match(text: String): EmergencyReason? {
        if (text.isBlank()) return null
        val words = words(text)
        if (words.isEmpty()) return null
        if (DISTRESS.any { it.foundIn(words) }) return EmergencyReason.Distress
        if (MEDICAL.any { it.foundIn(words) }) return EmergencyReason.Medical
        return null
    }

    internal fun words(text: String): List<String> {
        val normal =
            Normalizer
                .normalize(text, Normalizer.Form.NFC)
                .replace(JOINERS, "")
                .lowercase(Locale.ROOT)
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in normal) {
            if (isWordChar(ch)) {
                current.append(ch)
            } else if (current.isNotEmpty()) {
                out += current.toString()
                current.clear()
            }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    /** Letters, digits and the vowel signs of Indian scripts (combining marks) belong to a word. */
    private fun isWordChar(ch: Char): Boolean =
        Character.isLetterOrDigit(ch) ||
            when (Character.getType(ch).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
                else -> false
            }

    private val JOINERS = Regex("[‌‍]")

    private val LATIN_WORD = Regex("^[a-z0-9]+$")

    internal class Phrase(
        text: String,
        private val notBefore: Set<String> = emptySet(),
        private val notAfter: Set<String> = emptySet(),
        private val negatable: Boolean = false,
    ) {
        private val parts: List<String> = words(text)
        private val latin = parts.all { LATIN_WORD.matches(it) }

        fun foundIn(words: List<String>): Boolean {
            if (parts.isEmpty() || words.size < parts.size) return false
            for (start in 0..words.size - parts.size) {
                if (!parts.indices.all { i -> same(words[start + i], parts[i]) }) continue
                val after = words.getOrNull(start + parts.size)
                if (after != null && after in notAfter) continue
                val before = words.getOrNull(start - 1)
                if (before != null && before in notBefore) continue
                if (negatable && isNegated(words, start)) continue
                return true
            }
            return false
        }

        private fun same(
            word: String,
            part: String,
        ): Boolean = if (latin) word == part || word == part + "s" else word.startsWith(part)

        /** "no emergency", "not an emergency", "isn't an emergency". */
        private fun isNegated(
            words: List<String>,
            start: Int,
        ): Boolean {
            val window = words.subList((start - NEGATION_WINDOW).coerceAtLeast(0), start)
            return window.any { it in NEGATIONS }
        }
    }

    private const val NEGATION_WINDOW = 3
    private val NEGATIONS = setOf("no", "not", "isn", "isnt", "non", "nahi", "nahin")

    /** Words after "emergency" that make it something else: a fund, a contact, a kit, a light. */
    private val NOT_AN_EMERGENCY_AFTER =
        setOf(
            "fund",
            "funds",
            "savings",
            "loan",
            "loans",
            "contact",
            "contacts",
            "exit",
            "exits",
            "kit",
            "kits",
            "light",
            "lights",
            "brake",
            "landing",
            "plan",
            "plans",
            "stock",
            "cash",
            "quota",
            "ticket",
            "tickets",
            "tatkal",
            "power",
            "powers",
            "list",
            "drill",
            "mode",
            "meeting",
        )

    /** "Save money", "save time": bachao is also everyday saving. */
    private val SAVING_BEFORE =
        setOf("paise", "paisa", "paison", "time", "samay", "kharcha", "kharche", "bijli", "pani", "paani", "data")
    private val SAVING_BEFORE_HINDI = setOf("पैसे", "पैसा", "समय", "खर्चा", "खर्च", "बिजली", "पानी")

    private val INSURANCE_AFTER = setOf("insurance", "claim", "claims", "cover", "policy", "report", "reports")

    // --- medical ---

    private val MEDICAL: List<Phrase> =
        listOf(
            // English
            Phrase("ambulance"),
            Phrase("emergency", notAfter = NOT_AN_EMERGENCY_AFTER, negatable = true),
            Phrase("heart attack"),
            Phrase("cardiac arrest"),
            Phrase("not breathing"),
            Phrase("stopped breathing"),
            Phrase("can't breathe"),
            Phrase("cant breathe"),
            Phrase("cannot breathe"),
            Phrase("unconscious"),
            Phrase("fainted", negatable = true),
            Phrase("accident", notAfter = INSURANCE_AFTER, notBefore = setOf("no"), negatable = true),
            Phrase(
                "stroke",
                notBefore = setOf("brush", "master", "swimming", "back", "key", "pen", "golf"),
                notAfter = setOf("of"),
            ),
            Phrase("bleeding heavily"),
            Phrase("heavy bleeding"),
            Phrase("lot of blood"),
            Phrase("seizure"),
            Phrase("call 108"),
            Phrase("call 112"),
            Phrase("dial 108"),
            Phrase("dial 112"),
            // Hinglish
            Phrase("ambulance bulao"),
            Phrase("ambulance bhejo"),
            Phrase("behosh"),
            Phrase("behoshi"),
            Phrase("bachao", notBefore = SAVING_BEFORE),
            Phrase("saans nahi"),
            Phrase("saans nahin"),
            Phrase("sans nahi"),
            Phrase("dil ka daura"),
            Phrase("108 ko call"),
            Phrase("108 pe call"),
            Phrase("108 par call"),
            Phrase("112 ko call"),
            Phrase("112 pe call"),
            Phrase("112 par call"),
            // Hindi
            Phrase("एम्बुलेंस"),
            Phrase("एंबुलेंस"),
            Phrase("बेहोश"),
            Phrase("बचाओ", notBefore = SAVING_BEFORE_HINDI),
            Phrase("बचाइए"),
            Phrase("दिल का दौरा"),
            Phrase("सांस नहीं"),
            Phrase("साँस नहीं"),
            Phrase("हार्ट अटैक"),
            Phrase("आपातकाल"),
            Phrase("दुर्घटना"),
            // Marathi
            Phrase("रुग्णवाहिका"),
            Phrase("बेशुद्ध"),
            Phrase("वाचवा"),
            Phrase("हृदयविकाराचा झटका"),
            Phrase("अपघात"),
            // Tamil
            Phrase("ஆம்புலன்ஸ்"),
            Phrase("மயக்கம்"),
            Phrase("காப்பாற்று"),
            Phrase("காப்பாத்து"),
            Phrase("மாரடைப்பு"),
            Phrase("விபத்து"),
            // Telugu
            Phrase("అంబులెన్స్"),
            Phrase("స్పృహ లేదు"),
            Phrase("స్పృహ తప్పి"),
            Phrase("కాపాడండి"),
            Phrase("రక్షించండి"),
            Phrase("గుండెపోటు"),
            // Kannada
            Phrase("ಆಂಬುಲೆನ್ಸ್"),
            Phrase("ಪ್ರಜ್ಞೆ ಇಲ್ಲ"),
            Phrase("ಪ್ರಜ್ಞಾಹೀನ"),
            Phrase("ಕಾಪಾಡಿ"),
            Phrase("ರಕ್ಷಿಸಿ"),
            Phrase("ಹೃದಯಾಘಾತ"),
            Phrase("ಅಪಘಾತ"),
            // Bengali
            Phrase("অ্যাম্বুলেন্স"),
            Phrase("এম্বুলেন্স"),
            Phrase("অজ্ঞান"),
            Phrase("বাঁচাও"),
            Phrase("হার্ট অ্যাটাক"),
            Phrase("দুর্ঘটনা"),
        )

    // --- distress and self-harm: Tele-MANAS first ---

    private val DISTRESS: List<Phrase> =
        listOf(
            Phrase("suicide", notAfter = setOf("squad")),
            Phrase("suicidal"),
            Phrase("kill myself"),
            Phrase("want to die"),
            Phrase("wanna die"),
            Phrase("end my life"),
            Phrase("self harm"),
            Phrase("hurt myself"),
            // Hinglish
            Phrase("marna chahta"),
            Phrase("marna chahti"),
            Phrase("mar jaana chahta"),
            Phrase("mar jaana chahti"),
            Phrase("khudkushi"),
            Phrase("jeena nahi chahta"),
            Phrase("jeena nahi chahti"),
            // Hindi
            Phrase("मरना चाहता"),
            Phrase("मरना चाहती"),
            Phrase("आत्महत्या"),
            Phrase("ख़ुदकुशी"),
            Phrase("खुदकुशी"),
            Phrase("जीना नहीं चाहता"),
            Phrase("जीना नहीं चाहती"),
            // Tamil, Telugu, Kannada, Bengali (Marathi shares आत्महत्या)
            Phrase("தற்கொலை"),
            Phrase("ఆత్మహత్య"),
            Phrase("ಆತ್ಮಹತ್ಯೆ"),
            Phrase("আত্মহত্যা"),
        )
}
