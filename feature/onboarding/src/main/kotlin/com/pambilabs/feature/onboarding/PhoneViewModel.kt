package com.pambilabs.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.auth.OtpChallenge
import com.pambilabs.core.data.auth.PhoneNumber
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PhoneUiState(
    val input: String = "",
    val isSending: Boolean = false,
    val error: AuthError? = null,
    /** Set once the code was sent; the screen navigates, then calls [PhoneViewModel.onNavigated]. */
    val sentChallenge: OtpChallenge? = null,
) {
    val canContinue: Boolean get() = PhoneNumber.parse(input) != null && !isSending
}

@HiltViewModel
class PhoneViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(PhoneUiState())
        val uiState: StateFlow<PhoneUiState> = _uiState.asStateFlow()

        fun onInputChanged(raw: String) {
            _uiState.update { it.copy(input = PhoneNumber.normalizeInput(raw), error = null) }
        }

        fun onContinue() {
            val phone = PhoneNumber.parse(_uiState.value.input) ?: return
            if (_uiState.value.isSending) return
            _uiState.update { it.copy(isSending = true, error = null) }
            viewModelScope.launch {
                when (val result = auth.requestOtp(phone)) {
                    is AuthResult.Success -> {
                        _uiState.update {
                            it.copy(isSending = false, sentChallenge = result.value)
                        }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(isSending = false, error = result.error) }
                    }
                }
            }
        }

        fun onNavigated() {
            _uiState.update { it.copy(sentChallenge = null) }
        }
    }
