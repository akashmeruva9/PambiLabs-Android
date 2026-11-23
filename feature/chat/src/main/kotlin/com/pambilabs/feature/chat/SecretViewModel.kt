package com.pambilabs.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRepository
import com.pambilabs.core.data.secret.SecretRequest
import com.pambilabs.core.data.secret.SecretResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SecretProblem { BadCode, Incomplete, Rejected, Offline }

data class SecretUiState(
    val request: SecretRequest? = null,
    val code: String = "",
    val username: String = "",
    val password: String = "",
    val sending: Boolean = false,
    val problem: SecretProblem? = null,
) {
    val canSend: Boolean
        get() =
            !sending &&
                when (request?.kind) {
                    SecretKind.Otp -> code.length in CODE_LENGTHS
                    SecretKind.Login -> username.isNotBlank() && password.isNotEmpty()
                    null -> false
                }
}

private val CODE_LENGTHS = 4..8

/** What the user has typed, and for which request. */
private data class Form(
    val taskId: String? = null,
    val code: String = "",
    val username: String = "",
    val password: String = "",
    val sending: Boolean = false,
    val problem: SecretProblem? = null,
)

/** The secure box for a one-time code or a site login. Values live only in memory until sent. */
@HiltViewModel
class SecretViewModel
    @Inject
    constructor(
        private val secrets: SecretRepository,
    ) : ViewModel() {
        private val form = MutableStateFlow(Form())

        val uiState: StateFlow<SecretUiState> =
            combine(secrets.request, form) { request, f ->
                // A form typed for another request (or none) is never shown with this one.
                val mine = f.takeIf { request != null && it.taskId == request.taskId } ?: Form()
                SecretUiState(request, mine.code, mine.username, mine.password, mine.sending, mine.problem)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, SecretUiState())

        private fun edit(change: (Form) -> Form) {
            val taskId = secrets.request.value?.taskId ?: return
            form.update { current -> change(if (current.taskId == taskId) current else Form(taskId)) }
        }

        fun onCodeChanged(value: String) =
            edit { it.copy(code = value.filter(Char::isDigit).take(CODE_LENGTHS.last), problem = null) }

        fun onUsernameChanged(value: String) = edit { it.copy(username = value, problem = null) }

        fun onPasswordChanged(value: String) = edit { it.copy(password = value, problem = null) }

        fun onDismiss() {
            secrets.request.value?.let { secrets.dismiss(it.taskId) }
            form.value = Form()
        }

        fun onSend() {
            val state = uiState.value
            val request = state.request ?: return
            if (!state.canSend) {
                edit {
                    it.copy(
                        problem =
                            if (request.kind ==
                                SecretKind.Otp
                            ) {
                                SecretProblem.BadCode
                            } else {
                                SecretProblem.Incomplete
                            },
                    )
                }
                return
            }
            edit { it.copy(sending = true, problem = null) }
            viewModelScope.launch {
                val result =
                    when (request.kind) {
                        SecretKind.Otp -> secrets.sendCode(request.taskId, state.code)
                        SecretKind.Login -> secrets.sendLogin(request.taskId, state.username.trim(), state.password)
                    }
                when (result) {
                    // Forget what was typed as soon as it is sent.
                    SecretResult.Sent -> form.value = Form()

                    SecretResult.Rejected -> form.update { it.copy(sending = false, problem = SecretProblem.Rejected) }

                    SecretResult.Offline -> form.update { it.copy(sending = false, problem = SecretProblem.Offline) }
                }
            }
        }
    }
