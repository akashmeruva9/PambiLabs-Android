package com.pambilabs.core.data.network

import com.pambilabs.core.data.location.DeviceLocation
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import kotlinx.coroutines.flow.Flow

/** The outcome of one backend call. Nothing here ever carries user data in its text. */
internal sealed interface ApiResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : ApiResult<T>

    /**
     * The server answered with an error. [code] is its stable problem code, when it sent one. [retryAfterSeconds] is
     * the Retry-After header of a 429 or 503, when there was one.
     */
    data class Failure(
        val status: Int,
        val code: String?,
        val retryAfterSeconds: Long? = null,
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

/** A spoken reply: the audio and its type ("audio/wav"). */
internal class SpokenAudio(
    val bytes: ByteArray,
    val mimeType: String,
)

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

    suspend fun saveName(name: String): ApiResult<Unit>

    suspend fun savePlace(
        label: String,
        line: String,
        city: String,
        pincode: String,
        location: DeviceLocation?,
    ): ApiResult<Unit>

    suspend fun places(): ApiResult<List<PlaceDto>>

    suspend fun deletePlace(id: String): ApiResult<Unit>

    /** The name on the user's profile; empty when none is saved. */
    suspend fun profileName(): ApiResult<String>

    /** Records what the user agreed to. [types] are the backend's names, [version] names the text they saw. */
    suspend fun recordConsents(
        types: List<String>,
        version: String,
    ): ApiResult<Unit>

    /**
     * [location] is sent with the message, so "order food" can mean "near here". [attachments] are saved files' ids
     * (`POST /v1/me/files`) sent with it; the backend refuses any that are not the user's own.
     */
    suspend fun sendMessage(
        idempotencyKey: String,
        text: String,
        location: DeviceLocation?,
        chat: String = DEFAULT_CHAT_ID,
        attachments: List<String> = emptyList(),
    ): ApiResult<Unit>

    suspend fun deleteChat(chat: String): ApiResult<Unit>

    /** Sends a spoken message. The backend turns it into text in the language that was spoken. */
    suspend fun sendVoice(
        idempotencyKey: String,
        audio: ByteArray,
        mimeType: String,
        location: DeviceLocation?,
        chat: String = DEFAULT_CHAT_ID,
        attachments: List<String> = emptyList(),
    ): ApiResult<Unit>

    /** A spoken reply the stream announced, by its id. */
    suspend fun spokenReply(id: String): ApiResult<SpokenAudio>

    /** Ok(null) when the user has no task yet. */
    suspend fun latestTask(chat: String = DEFAULT_CHAT_ID): ApiResult<TaskDto?>

    suspend fun decide(
        approvalId: String,
        deviceId: String,
        signatureBase64: String,
    ): ApiResult<Unit>

    suspend fun cancelTask(taskId: String): ApiResult<Unit>

    /** Every step of a task so far, to rebuild its activity after a restart. Oldest first. */
    suspend fun taskSteps(taskId: String): ApiResult<List<StepDto>>

    /** The final page and its site session, while the task waits for the user to review it in the app. */
    suspend fun reviewSession(taskId: String): ApiResult<ReviewSessionDto>

    /** The page a task waits on for a take-over, its site session and the fields to fill in, for the app's browser. */
    suspend fun takeoverSession(taskId: String): ApiResult<TakeoverSessionDto>

    /** The user's Done on a take-over: the page they ended on, its cookies and storage. [key] makes it idempotent. */
    suspend fun takeoverResult(
        taskId: String,
        body: TakeoverResultBody,
        key: String,
    ): ApiResult<Unit>

    /** The user left the review: "closed" (Pambi checks the site), or "done" / "cancelled". */
    suspend fun reviewed(
        taskId: String,
        outcome: String,
        reference: String? = null,
    ): ApiResult<Unit>

    /** Sends a one-time code, or a site's username and password, to a task waiting for it. Never via the chat. */
    suspend fun submitSecret(
        taskId: String,
        code: String? = null,
        username: String? = null,
        password: String? = null,
    ): ApiResult<Unit>

    /**
     * Server-sent events from after [lastEventId]. Starts with an [SseEvent.OPEN] event once connected. Ends when
     * the server closes the connection; throws [StreamException] if it cannot be opened.
     */
    fun stream(lastEventId: String?): Flow<SseEvent>
}
