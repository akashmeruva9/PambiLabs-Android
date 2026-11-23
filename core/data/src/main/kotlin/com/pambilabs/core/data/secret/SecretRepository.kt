package com.pambilabs.core.data.secret

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** How sending a code or login went. */
enum class SecretResult { Sent, Rejected, Offline }

/**
 * Sends what the user enters in the secure box straight to the waiting task. Nothing is stored on the device
 * (project rule: credentials are never cached on the phone); the backend seals a login in its vault.
 */
@Singleton
class SecretRepository
    @Inject
    internal constructor(
        private val api: PambiApi,
        private val requests: SecretRequests,
    ) {
        val request: StateFlow<SecretRequest?> = requests.request

        suspend fun sendCode(
            taskId: String,
            code: String,
        ): SecretResult = finish(taskId, api.submitSecret(taskId, code = code))

        suspend fun sendLogin(
            taskId: String,
            username: String,
            password: String,
        ): SecretResult = finish(taskId, api.submitSecret(taskId, username = username, password = password))

        fun dismiss(taskId: String) = requests.close(taskId)

        private fun finish(
            taskId: String,
            result: ApiResult<Unit>,
        ): SecretResult =
            when (result) {
                is ApiResult.Ok -> SecretResult.Sent.also { requests.close(taskId) }
                is ApiResult.Failure -> SecretResult.Rejected
                ApiResult.Offline -> SecretResult.Offline
                ApiResult.SignedOut -> SecretResult.Rejected
            }
    }
