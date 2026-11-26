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

        /** When the system file picker was opened (elapsed-realtime millis); null when it is not open. */
        private var pickerOpenedAt: Long? = null

        /** Called whenever the user leaves the tab or the app: it must ask again next time. */
        fun lock() {
            pickerOpenedAt = null
            _uiState.update { VaultUiState() }
        }

        /**
         * The app went to the background. It locks, except while the system file picker the user opened from this
         * screen is in front: leaving for it is part of adding a file, not leaving the app.
         */
        fun onAppStopped() {
            if (pickerOpenedAt == null) lock()
        }

        fun onPickerOpened(nowMillis: Long) {
            if (_uiState.value.isUnlocked) pickerOpenedAt = nowMillis
        }

        /**
         * The picker closed. If the user was away longer than [PICKER_GRACE_MILLIS] (they may have left the phone in
         * the picker), it locks and the pick is dropped. Returns whether the pick may be used.
         */
        fun onPickerClosed(nowMillis: Long): Boolean {
            val openedAt = pickerOpenedAt ?: return false
            pickerOpenedAt = null
            if (nowMillis - openedAt > PICKER_GRACE_MILLIS) {
                lock()
                return false
            }
            return _uiState.value.isUnlocked
        }

        companion object {
            const val PICKER_GRACE_MILLIS: Long = 2 * 60 * 1000L
        }
    }
