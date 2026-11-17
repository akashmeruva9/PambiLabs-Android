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
    val isUnlocked: Boolean = false,
    /** Why the last unlock attempt did not succeed. Null when it was fine or the user simply cancelled. */
    val problem: BiometricResult? = null,
)

@HiltViewModel
class VaultViewModel
    @Inject
    constructor(
        private val authenticator: BiometricAuthenticator,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(VaultUiState())
        val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

        suspend fun unlock(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
        ) {
            val result = authenticator.authenticate(activity, title, subtitle)
            _uiState.update {
                when (result) {
                    BiometricResult.Success -> VaultUiState(isUnlocked = true)
                    BiometricResult.Canceled -> VaultUiState()
                    else -> VaultUiState(problem = result)
                }
            }
        }

        /** Called whenever the user leaves the Vault or the app: it must ask again next time. */
        fun lock() {
            _uiState.update { VaultUiState() }
        }
    }
