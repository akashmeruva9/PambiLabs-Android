package com.pambilabs.core.data

import com.pambilabs.core.data.chat.StreamSnapshot
import com.pambilabs.core.data.chat.StreamState
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.network.TokensDto
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class MemorySessionStore(
    initial: StoredSession? = null,
) : SessionStore {
    val current = MutableStateFlow(initial)
    override val isSignedIn: Flow<Boolean> = current.map { it != null }

    override suspend fun read() = current.value

    override suspend fun write(session: StoredSession) {
        current.value = session
    }

    override suspend fun update(transform: (StoredSession) -> StoredSession) {
        current.value = current.value?.let(transform)
    }

    override suspend fun clear() {
        current.value = null
    }
}

internal class MemoryStreamState(
    var snapshot: StreamSnapshot = StreamSnapshot(),
) : StreamState {
    override suspend fun read() = snapshot

    override suspend fun write(snapshot: StreamSnapshot) {
        this.snapshot = snapshot
    }

    override suspend fun clear() {
        snapshot = StreamSnapshot()
    }
}

/** A scripted backend. Every call is recorded; each answer can be replaced per test. */
internal class FakeApi : PambiApi {
    val calls = mutableListOf<String>()
    var requestOtp: ApiResult<Unit> = ApiResult.Ok(Unit)
    var verifyOtp: ApiResult<TokensDto> = ApiResult.Ok(TokensDto("access-1", "refresh-1"))
    var registerDevice: ApiResult<String> = ApiResult.Ok("dev-1")
    var revokeDevice: ApiResult<Unit> = ApiResult.Ok(Unit)
    var sendMessage: ApiResult<Unit> = ApiResult.Ok(Unit)
    var latestTask: ApiResult<TaskDto?> = ApiResult.Ok(null)
    var decide: ApiResult<Unit> = ApiResult.Ok(Unit)
    var cancel: ApiResult<Unit> = ApiResult.Ok(Unit)
    var streams: ArrayDeque<Flow<SseEvent>> = ArrayDeque()
    val streamStarts = mutableListOf<String?>()

    override suspend fun requestOtp(phoneE164: String): ApiResult<Unit> {
        calls += "requestOtp"
        return requestOtp
    }

    override suspend fun verifyOtp(
        phoneE164: String,
        code: String,
    ): ApiResult<TokensDto> {
        calls += "verifyOtp:$code"
        return verifyOtp
    }

    override suspend fun registerDevice(publicKeyBase64: String): ApiResult<String> {
        calls += "registerDevice:$publicKeyBase64"
        return registerDevice
    }

    override suspend fun revokeDevice(deviceId: String): ApiResult<Unit> {
        calls += "revokeDevice:$deviceId"
        return revokeDevice
    }

    override suspend fun sendMessage(
        idempotencyKey: String,
        text: String,
    ): ApiResult<Unit> {
        calls += "send:$idempotencyKey"
        return sendMessage
    }

    override suspend fun latestTask(): ApiResult<TaskDto?> {
        calls += "latestTask"
        return latestTask
    }

    override suspend fun decide(
        approvalId: String,
        deviceId: String,
        signatureBase64: String,
    ): ApiResult<Unit> {
        calls += "decide:$approvalId:$deviceId:$signatureBase64"
        return decide
    }

    override suspend fun cancelTask(taskId: String): ApiResult<Unit> {
        calls += "cancel:$taskId"
        return cancel
    }

    override fun stream(lastEventId: String?): Flow<SseEvent> {
        streamStarts += lastEventId
        return streams.removeFirstOrNull()
            ?: kotlinx.coroutines.flow.flow {
                throw com.pambilabs.core.data.network
                    .StreamException(ApiResult.Offline)
            }
    }
}
