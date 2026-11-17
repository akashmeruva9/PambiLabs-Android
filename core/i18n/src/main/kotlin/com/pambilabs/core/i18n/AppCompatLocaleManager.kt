package com.pambilabs.core.i18n

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import javax.inject.Inject
import javax.inject.Singleton

/** Uses the AppCompat per-app locales API (backported below API 33). */
@Singleton
internal class AppCompatLocaleManager
    @Inject
    constructor() : LocaleManager {
        override fun currentLanguage(): SupportedLanguage? {
            val locales = AppCompatDelegate.getApplicationLocales()
            return if (locales.isEmpty) null else SupportedLanguage.fromTag(locales[0]?.toLanguageTag())
        }

        override fun setLanguage(language: SupportedLanguage) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
        }
    }
