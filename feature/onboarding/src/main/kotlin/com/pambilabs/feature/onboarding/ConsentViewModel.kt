package com.pambilabs.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.ConsentType
import com.pambilabs.core.data.account.DeviceRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.session.SessionRepository
import com.pambilabs.core.security.DeviceKeyManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConsentUiState(
    /** Never pre-ticked: consent must be a deliberate act. */
    val granted: Set<ConsentType> = emptySet(),
    val isSaving: Boolean = false,
    val error: AuthError? = null,
    val completed: Boolean = false,
    val privacyUrl: String,
    val termsUrl: String,
) {
    val canContinue: Boolean get() = granted.containsAll(REQUIRED) && !isSaving

    companion object {
        /** Both purposes are needed for Pambi to work at all. */
        val REQUIRED: Set<ConsentType> = ConsentType.entries.toSet()
    }
}

@HiltViewModel
class ConsentViewModel
    @Inject
    constructor(
        private val account: AccountRepository,
        private val devices: DeviceRepository,
        private val deviceKey: DeviceKeyManager,
        private val session: SessionRepository,
        config: AppConfig,
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                ConsentUiState(privacyUrl = config.privacyUrl, termsUrl = config.termsUrl),
            )
        val uiState: StateFlow<ConsentUiState> = _uiState.asStateFlow()

        fun onConsentToggled(
            type: ConsentType,
            granted: Boolean,
        ) {
            _uiState.update {
                it.copy(granted = if (granted) it.granted + type else it.granted - type, error = null)
            }
        }

        fun onContinue() {
            val state = _uiState.value
            if (!state.canContinue) return
            _uiState.update { it.copy(isSaving = true, error = null) }
            viewModelScope.launch {
                // Each step is idempotent, so a retry after a failure is safe.
                val failure = recordConsentsAndRegisterDevice(state.granted)
                if (failure == null) session.markOnboarded()
                _uiState.update {
                    if (failure == null) {
                        it.copy(isSaving = false, completed = true)
                    } else {
                        it.copy(isSaving = false, error = failure)
                    }
                }
            }
        }

        private suspend fun recordConsentsAndRegisterDevice(granted: Set<ConsentType>): AuthError? {
            val consent = account.recordConsents(granted)
            if (consent is AuthResult.Failure) return consent.error
            // The device signing key is created here, on first sign-up. The private key never leaves the Keystore.
            val key = deviceKey.ensureKey()
            val registration = devices.registerDevice(key.publicKeyBase64, key.isHardwareBacked)
            return (registration as? AuthResult.Failure)?.error
        }
    }
