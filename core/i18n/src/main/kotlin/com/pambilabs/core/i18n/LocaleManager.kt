package com.pambilabs.core.i18n

/** Per-app language selection. The user can change it at any time. */
interface LocaleManager {
    /** The language explicitly chosen in the app, or null if none (system default applies). */
    fun currentLanguage(): SupportedLanguage?

    fun setLanguage(language: SupportedLanguage)
}
