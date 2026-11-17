package com.pambilabs.feature.onboarding

import com.pambilabs.core.i18n.SupportedLanguage

data class LanguageUiState(
    val languages: List<SupportedLanguage>,
    val selected: SupportedLanguage?,
) {
    val canContinue: Boolean get() = selected != null
}
