package com.pambilabs.feature.settings

import androidx.lifecycle.ViewModel
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class SettingsUiState(
    val language: SupportedLanguage?,
    val languages: List<SupportedLanguage>,
    val isLanguageDialogOpen: Boolean = false,
    val privacyUrl: String,
    val termsUrl: String,
    val supportMailto: String,
    val versionName: String,
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val localeManager: LocaleManager,
        config: AppConfig,
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                SettingsUiState(
                    language = localeManager.currentLanguage(),
                    languages = SupportedLanguage.entries,
                    privacyUrl = config.privacyUrl,
                    termsUrl = config.termsUrl,
                    supportMailto = "mailto:${config.supportEmail}",
                    versionName = config.versionName,
                ),
            )
        val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

        fun onLanguageRowClicked() = _uiState.update { it.copy(isLanguageDialogOpen = true) }

        fun onLanguageDialogDismissed() = _uiState.update { it.copy(isLanguageDialogOpen = false) }

        fun onLanguageSelected(language: SupportedLanguage) {
            _uiState.update { it.copy(language = language, isLanguageDialogOpen = false) }
            // Applies at once; the app redraws in the new language.
            localeManager.setLanguage(language)
        }
    }
