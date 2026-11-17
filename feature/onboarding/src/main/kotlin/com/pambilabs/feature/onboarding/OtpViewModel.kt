package com.pambilabs.feature.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.auth.OtpChallenge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OtpUiState(
    val maskedPhone: String,
    val code: String = "",
    val isVerifying: Boolean = false,
    val isResending: Boolean = false,
    val secondsUntilResend: Int = 0,
    val error: AuthError? = null,
    val verified: Boolean = false,
    val codeLength: Int = OtpChallenge.DEFAULT_CODE_LENGTH,
) {
    val canResend: Boolean get() = secondsUntilResend == 0 && !isResending && !isVerifying
}

@HiltViewModel
class OtpViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val auth: AuthRepository,
    ) : ViewModel() {
        private val challengeId: String = checkNotNull(savedStateHandle["challengeId"])

        private val _uiState =
            MutableStateFlow(
                OtpUiState(
                    maskedPhone = savedStateHandle["maskedPhone"] ?: "",
                    secondsUntilResend = savedStateHandle["resendAfterSeconds"] ?: 0,
                ),
            )
        val uiState: StateFlow<OtpUiState> = _uiState.asStateFlow()

        private var countdownJob: Job? = null

        init {
            startCountdown()
        }

        fun onCodeChanged(raw: String) {
            val state = _uiState.value
            if (state.isVerifying || state.verified) return
            val code = raw.filter { it in '0'..'9' }.take(state.codeLength)
            _uiState.update { it.copy(code = code, error = null) }
            if (code.length == state.codeLength) verify(code)
        }

        fun onResend() {
            if (!_uiState.value.canResend) return
            _uiState.update { it.copy(isResending = true, error = null, code = "") }
            viewModelScope.launch {
                when (val result = auth.resendOtp(challengeId)) {
                    is AuthResult.Success -> {
                        _uiState.update {
                            it.copy(isResending = false, secondsUntilResend = result.value.resendAfterSeconds)
                        }
                        startCountdown()
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(isResending = false, error = result.error) }
                    }
                }
            }
        }

        private fun verify(code: String) {
            _uiState.update { it.copy(isVerifying = true) }
            viewModelScope.launch {
                when (val result = auth.verifyOtp(challengeId, code)) {
                    is AuthResult.Success -> {
                        _uiState.update { it.copy(isVerifying = false, verified = true) }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update {
                            it.copy(isVerifying = false, error = result.error, code = "")
                        }
                    }
                }
            }
        }

        private fun startCountdown() {
            countdownJob?.cancel()
            countdownJob =
                viewModelScope.launch {
                    while (_uiState.value.secondsUntilResend > 0) {
                        delay(ONE_SECOND_MS)
                        _uiState.update { it.copy(secondsUntilResend = (it.secondsUntilResend - 1).coerceAtLeast(0)) }
                    }
                }
        }

        private companion object {
            const val ONE_SECOND_MS = 1_000L
        }
    }
