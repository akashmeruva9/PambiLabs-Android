package com.pambilabs.feature.approval

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.account.DeviceRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.data.task.TaskPrompt
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import com.pambilabs.core.security.DeviceKeyInvalidatedException
import com.pambilabs.core.security.DeviceKeyManager
import com.pambilabs.core.security.SignResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class ApprovalPhase { Review, Signing, Sending, Approved }

enum class ApprovalProblem {
    /** Could not reach Pambi. Nothing was approved. */
    CouldNotSend,

    /** Pambi no longer accepts this approval (it changed or was cancelled). Nothing was approved. */
    NoLongerValid,

    /** The phone has no screen lock or fingerprint set up. */
    NoScreenLock,

    LockedOut,

    /** Fingerprints changed, so the phone's security key was renewed. The user taps Approve again. */
    KeyRenewed,

    CouldNotConfirmIdentity,
}

data class ApprovalUiState(
    val request: ApprovalRequest? = null,
    val isLoaded: Boolean = false,
    val phase: ApprovalPhase = ApprovalPhase.Review,
    val problem: ApprovalProblem? = null,
) {
    val canApprove: Boolean get() = request != null && phase == ApprovalPhase.Review
}

@HiltViewModel
class ApprovalViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val tasks: TaskRepository,
        private val deviceKey: DeviceKeyManager,
        private val devices: DeviceRepository,
        private val authenticator: BiometricAuthenticator,
    ) : ViewModel() {
        private val taskId: String = checkNotNull(savedStateHandle["taskId"])
        private val local = MutableStateFlow(Local())

        val uiState: StateFlow<ApprovalUiState> =
            combine(tasks.task(taskId), local) { task, local ->
                val request = (task?.prompt as? TaskPrompt.Approval)?.request
                ApprovalUiState(
                    request = request ?: local.lastRequest,
                    isLoaded = true,
                    phase = local.phase,
                    problem = local.problem ?: noLongerValid(task != null, request, local),
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ApprovalUiState())

        /**
         * Signs exactly what is on screen, after the user proves it is them, then sends it. The signature is
         * produced by the Keystore key, which only unlocks for this one authentication.
         */
        suspend fun approve(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
        ) {
            val request = uiState.value.request
            if (request == null || local.value.phase != ApprovalPhase.Review) return
            local.update { Local(phase = ApprovalPhase.Signing, lastRequest = request) }

            val signature =
                try {
                    deviceKey.ensureKey()
                    deviceKey.newSigningSignature()
                } catch (_: DeviceKeyInvalidatedException) {
                    fail(request, if (renewDeviceKey()) ApprovalProblem.KeyRenewed else ApprovalProblem.CouldNotSend)
                    return
                }

            when (val result = authenticator.sign(activity, title, subtitle, signature, request.signingPayload())) {
                is SignResult.NotSigned -> fail(request, result.reason.toProblem())
                is SignResult.Signed -> send(request, result.signatureBase64)
            }
        }

        private suspend fun send(
            request: ApprovalRequest,
            signatureBase64: String,
        ) {
            local.update { it.copy(phase = ApprovalPhase.Sending) }
            when (tasks.approve(taskId, request.approvalId, signatureBase64)) {
                SendResult.Delivered -> local.update { it.copy(phase = ApprovalPhase.Approved, lastRequest = request) }
                SendResult.Retryable -> fail(request, ApprovalProblem.CouldNotSend)
                SendResult.Rejected -> fail(request, ApprovalProblem.NoLongerValid)
            }
        }

        /** Back to review with a reason; the user can try again. */
        private fun fail(
            request: ApprovalRequest,
            problem: ApprovalProblem?,
        ) = local.update { Local(phase = ApprovalPhase.Review, problem = problem, lastRequest = request) }

        /** Fingerprints changed: the old key is gone for good. Make a new one and tell the backend about it. */
        private suspend fun renewDeviceKey(): Boolean {
            deviceKey.deleteKey()
            val key = deviceKey.ensureKey()
            return devices.registerDevice(key.publicKeyBase64, key.isHardwareBacked) is AuthResult.Success
        }

        private fun BiometricResult.toProblem(): ApprovalProblem? =
            when (this) {
                BiometricResult.Canceled -> null
                BiometricResult.Unavailable -> ApprovalProblem.NoScreenLock
                BiometricResult.LockedOut -> ApprovalProblem.LockedOut
                else -> ApprovalProblem.CouldNotConfirmIdentity
            }

        /** After it was shown, if the task stops waiting for this approval, the user must not approve a stale one. */
        private fun noLongerValid(
            taskKnown: Boolean,
            current: ApprovalRequest?,
            local: Local,
        ): ApprovalProblem? =
            if (taskKnown && current == null && local.phase == ApprovalPhase.Review) {
                ApprovalProblem.NoLongerValid
            } else {
                null
            }

        private data class Local(
            val phase: ApprovalPhase = ApprovalPhase.Review,
            val problem: ApprovalProblem? = null,
            val lastRequest: ApprovalRequest? = null,
        )

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
