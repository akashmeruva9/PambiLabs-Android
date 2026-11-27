package com.pambilabs.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    /** The name on the profile; null until it has been read, empty when none is saved. */
    val name: String? = null,
    val isNameDialogOpen: Boolean = false,
    val nameDraft: String = "",
    val isSavingName: Boolean = false,
    val nameError: AuthError? = null,
    /** Whether Pambi speaks its replies when the user spoke to it. */
    val speakReplies: Boolean = true,
    /** Whether the screen-help bubble is switched on (it is set up in its own page). */
    val bubbleOn: Boolean = false,
    /** Whether the app may read the phone's location right now. */
    val locationOn: Boolean = false,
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
        private val account: AccountRepository,
        private val location: LocationProvider,
        private val speech: SpeakReplies,
        bubble: BubblePrefs,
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

        init {
            refresh()
            viewModelScope.launch { speech.enabled.collect { on -> _uiState.update { it.copy(speakReplies = on) } } }
            viewModelScope.launch { bubble.enabled.collect { on -> _uiState.update { it.copy(bubbleOn = on) } } }
        }

        fun onSpeakRepliesChanged(on: Boolean) {
            _uiState.update { it.copy(speakReplies = on) }
            viewModelScope.launch { speech.setEnabled(on) }
        }

        /** Re-reads what can change outside the app: the name, and the location permission (in the phone's settings). */
        fun refresh() {
            _uiState.update { it.copy(locationOn = location.hasPermission()) }
            viewModelScope.launch {
                (account.profileName() as? AuthResult.Success)?.let { r -> _uiState.update { it.copy(name = r.value) } }
            }
        }

        fun onNameRowClicked() =
            _uiState.update { it.copy(isNameDialogOpen = true, nameDraft = it.name.orEmpty(), nameError = null) }

        fun onNameDraftChanged(v: String) = _uiState.update { it.copy(nameDraft = v.take(MAX_NAME), nameError = null) }

        fun onNameDialogDismissed() = _uiState.update { it.copy(isNameDialogOpen = false, nameError = null) }

        fun onNameSaved() {
            val draft = _uiState.value.nameDraft.trim()
            if (draft.length < MIN_NAME || _uiState.value.isSavingName) return
            _uiState.update { it.copy(isSavingName = true, nameError = null) }
            viewModelScope.launch {
                when (val r = account.saveName(draft)) {
                    is AuthResult.Success -> {
                        _uiState.update { it.copy(name = draft, isNameDialogOpen = false, isSavingName = false) }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(isSavingName = false, nameError = r.error) }
                    }
                }
            }
        }

        fun onLanguageRowClicked() = _uiState.update { it.copy(isLanguageDialogOpen = true) }

        fun onLanguageDialogDismissed() = _uiState.update { it.copy(isLanguageDialogOpen = false) }

        fun onLanguageSelected(language: SupportedLanguage) {
            _uiState.update { it.copy(language = language, isLanguageDialogOpen = false) }
            // Applies at once; the app redraws in the new language.
            localeManager.setLanguage(language)
        }

        companion object {
            const val MIN_NAME = 2
            const val MAX_NAME = 60
        }
    }
