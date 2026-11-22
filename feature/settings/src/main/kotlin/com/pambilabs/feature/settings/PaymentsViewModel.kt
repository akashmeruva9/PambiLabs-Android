package com.pambilabs.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.account.SavedUpi
import com.pambilabs.core.data.account.UpiApp
import com.pambilabs.core.data.account.isUpiId
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PaymentsUiState(
    val saved: SavedUpi? = null,
    val isLoading: Boolean = true,
    val loadError: AuthError? = null,
    /** The form is open: first set-up, or changing the saved ID. */
    val editing: Boolean = false,
    val app: UpiApp = UpiApp.PhonePe,
    val upiId: String = "",
    val isSaving: Boolean = false,
    val saveError: AuthError? = null,
    /** Shown after the user leaves the field, not while they are still typing. */
    val showFormatError: Boolean = false,
    val confirmingRemove: Boolean = false,
) {
    val idValid: Boolean get() = isUpiId(upiId)
    val canSave: Boolean get() = idValid && !isSaving
}

@HiltViewModel
class PaymentsViewModel
    @Inject
    constructor(
        private val account: AccountRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(PaymentsUiState())
        val uiState: StateFlow<PaymentsUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun load() {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            viewModelScope.launch {
                when (val r = account.upi()) {
                    is AuthResult.Success -> {
                        // Nothing saved yet: open the form straight away, so setting up is one screen.
                        _uiState.update { it.copy(saved = r.value, isLoading = false, editing = r.value == null) }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(isLoading = false, loadError = r.error) }
                    }
                }
            }
        }

        fun onAppChosen(app: UpiApp) {
            _uiState.update { s ->
                // Picking an app suggests its usual handle, but never overwrites what the user typed after the @.
                val id = s.upiId
                val suggested =
                    when {
                        app.usualHandle.isEmpty() -> id
                        id.isEmpty() -> ""
                        "@" !in id -> "$id@${app.usualHandle}"
                        else -> id
                    }
                s.copy(app = app, upiId = suggested, saveError = null)
            }
        }

        fun onUpiIdChanged(value: String) {
            _uiState.update {
                it.copy(
                    upiId = value.trim().take(MAX_LENGTH),
                    saveError = null,
                    showFormatError = false,
                )
            }
        }

        fun onUpiIdDone() {
            _uiState.update { it.copy(showFormatError = it.upiId.isNotEmpty() && !it.idValid) }
        }

        fun onChange() {
            _uiState.update { it.copy(editing = true, upiId = "", app = it.saved?.app ?: UpiApp.PhonePe) }
        }

        fun onCancelEdit() {
            _uiState.update {
                it.copy(
                    editing = it.saved == null,
                    upiId = "",
                    saveError = null,
                    showFormatError = false,
                )
            }
        }

        fun onSave() {
            val s = _uiState.value
            if (!s.idValid) {
                _uiState.update { it.copy(showFormatError = true) }
                return
            }
            if (s.isSaving) return
            _uiState.update { it.copy(isSaving = true, saveError = null) }
            viewModelScope.launch {
                when (val r = account.saveUpi(s.upiId, s.app)) {
                    is AuthResult.Success -> {
                        _uiState.update { it.copy(saved = r.value, isSaving = false, editing = false, upiId = "") }
                    }

                    is AuthResult.Failure -> {
                        _uiState.update { it.copy(isSaving = false, saveError = r.error) }
                    }
                }
            }
        }

        fun onRemoveClicked() = _uiState.update { it.copy(confirmingRemove = true) }

        fun onRemoveDismissed() = _uiState.update { it.copy(confirmingRemove = false) }

        fun onRemoveConfirmed() {
            _uiState.update { it.copy(confirmingRemove = false) }
            viewModelScope.launch {
                when (val r = account.deleteUpi()) {
                    is AuthResult.Success -> _uiState.update { it.copy(saved = null, editing = true) }
                    is AuthResult.Failure -> _uiState.update { it.copy(saveError = r.error) }
                }
            }
        }

        private companion object {
            const val MAX_LENGTH = 320
        }
    }
