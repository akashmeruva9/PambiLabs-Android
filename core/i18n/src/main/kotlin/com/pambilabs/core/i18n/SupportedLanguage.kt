package com.pambilabs.core.i18n

/**
 * Launch languages. [nativeName] is always written in the language's own script so that a user
 * who cannot read the current UI language can still find theirs (never translated).
 */
enum class SupportedLanguage(
    val tag: String,
    val nativeName: String,
) {
    HINDI("hi", "हिन्दी"),
    ENGLISH("en", "English"),
    TAMIL("ta", "தமிழ்"),
    TELUGU("te", "తెలుగు"),
    KANNADA("kn", "ಕನ್ನಡ"),
    MARATHI("mr", "मराठी"),
    BENGALI("bn", "বাংলা"),
    GUJARATI("gu", "ગુજરાતી"),
    MALAYALAM("ml", "മലയാളം"),
    PUNJABI("pa", "ਪੰਜਾਬੀ"),
    ODIA("or", "ଓଡ଼ିଆ"),
    ;

    companion object {
        fun fromTag(tag: String?): SupportedLanguage? {
            val primary = tag?.substringBefore('-')?.lowercase()
            return entries.firstOrNull { it.tag == primary }
        }
    }
}
