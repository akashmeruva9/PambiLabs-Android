package com.pambilabs.feature.onboarding

import androidx.lifecycle.ViewModel
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@HiltViewModel
class LanguageViewModel
    @Inject
    constructor(
        private val localeManager: LocaleManager,
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                LanguageUiState(
                    languages = SupportedLanguage.entries,
                    selected = localeManager.currentLanguage(),
                ),
            )
        val uiState: StateFlow<LanguageUiState> = _uiState.asStateFlow()

        /** Applies the language immediately so the rest of onboarding is already in it. */
        fun onLanguageSelected(language: SupportedLanguage) {
            _uiState.update { it.copy(selected = language) }
            localeManager.setLanguage(language)
        }
    }
