package com.pambilabs.feature.vault

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class VaultUiState(
    /** Why the last confirmation did not go through. Null when it did, or the user simply cancelled. */
    val problem: BiometricResult? = null,
)

/**
 * The Connections tab opens without a lock: nothing in it can be read back (saved values never come to
 * the phone). Saving something new to the vault (a site password, a detail, a file) is confirmed with the
 * phone's biometrics or screen lock first (Android rule 6: Vault writes need a BiometricPrompt).
 */
@HiltViewModel
class VaultViewModel
    @Inject
    constructor(
        private val authenticator: BiometricAuthenticator,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(VaultUiState())
        val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

        /** Ask the user to confirm it's them. Returns true only when they did. */
        suspend fun confirm(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
        ): Boolean {
            val result = authenticator.authenticate(activity, title, subtitle)
            _uiState.update {
                VaultUiState(
                    problem =
                        result.takeUnless {
                            it == BiometricResult.Success ||
                                it == BiometricResult.Canceled
                        },
                )
            }
            return result == BiometricResult.Success
        }

        fun onProblemShown() {
            _uiState.update { VaultUiState() }
        }
    }
