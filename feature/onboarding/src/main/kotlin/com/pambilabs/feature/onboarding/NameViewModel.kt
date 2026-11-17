package com.pambilabs.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NameUiState(
    val name: String = "",
    val isSaving: Boolean = false,
    val error: AuthError? = null,
    val saved: Boolean = false,
) {
    val canContinue: Boolean get() = name.trim().length >= MIN_LENGTH && !isSaving

    companion object {
        const val MIN_LENGTH = 2
        const val MAX_LENGTH = 60
    }
}

@HiltViewModel
class NameViewModel
    @Inject
    constructor(
        private val account: AccountRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(NameUiState())
        val uiState: StateFlow<NameUiState> = _uiState.asStateFlow()

        fun onNameChanged(raw: String) {
            _uiState.update { it.copy(name = raw.take(NameUiState.MAX_LENGTH), error = null) }
        }

        fun onContinue() {
            val state = _uiState.value
            if (!state.canContinue) return
            _uiState.update { it.copy(isSaving = true, error = null) }
            viewModelScope.launch {
                when (val result = account.saveName(state.name.trim())) {
                    is AuthResult.Success -> _uiState.update { it.copy(isSaving = false, saved = true) }
                    is AuthResult.Failure -> _uiState.update { it.copy(isSaving = false, error = result.error) }
                }
            }
        }
    }
