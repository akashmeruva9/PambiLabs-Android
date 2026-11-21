package com.pambilabs.core.data.network

import kotlinx.coroutines.flow.Flow

/** The outcome of one backend call. Nothing here ever carries user data in its text. */
internal sealed interface ApiResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : ApiResult<T>

    /** The server answered with an error. [code] is its stable problem code, when it sent one. */
    data class Failure(
        val status: Int,
        val code: String?,
    ) : ApiResult<Nothing>

    /** No answer: no network, a timeout, or a dropped connection. Safe to retry. */
    data object Offline : ApiResult<Nothing>

    /** The session is over (refresh was refused) or there is none. The user must sign in again. */
    data object SignedOut : ApiResult<Nothing>
}

/** The live stream could not be opened or ended badly. */
internal class StreamException(
    val result: ApiResult<Nothing>,
) : Exception("stream failed")

/** INTERIM hand-written client for docs/app-api.md. See ApiModels.kt. */
internal interface PambiApi {
    suspend fun requestOtp(phoneE164: String): ApiResult<Unit>

    suspend fun verifyOtp(
        phoneE164: String,
        code: String,
    ): ApiResult<TokensDto>

    /** Registers the device key; returns the backend's device id. */
    suspend fun registerDevice(publicKeyBase64: String): ApiResult<String>

    suspend fun revokeDevice(deviceId: String): ApiResult<Unit>

    suspend fun sendMessage(
        idempotencyKey: String,
        text: String,
    ): ApiResult<Unit>

    /** Ok(null) when the user has no task yet. */
    suspend fun latestTask(): ApiResult<TaskDto?>

    suspend fun decide(
        approvalId: String,
        deviceId: String,
        signatureBase64: String,
    ): ApiResult<Unit>

    suspend fun cancelTask(taskId: String): ApiResult<Unit>

    /**
     * Server-sent events from after [lastEventId]. Starts with an [SseEvent.OPEN] event once connected. Ends when
     * the server closes the connection; throws [StreamException] if it cannot be opened.
     */
    fun stream(lastEventId: String?): Flow<SseEvent>
}
