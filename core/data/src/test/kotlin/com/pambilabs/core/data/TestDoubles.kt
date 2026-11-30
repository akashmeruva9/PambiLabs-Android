package com.pambilabs.core.data

import com.pambilabs.core.data.chat.StreamSnapshot
import com.pambilabs.core.data.chat.StreamState
import com.pambilabs.core.data.location.DeviceLocation
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.PlaceDto
import com.pambilabs.core.data.network.ReviewSessionDto
import com.pambilabs.core.data.network.SpokenAudio
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.StepDto
import com.pambilabs.core.data.network.TakeoverResultBody
import com.pambilabs.core.data.network.TakeoverSessionDto
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.network.TokensDto
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.session.StoredSession
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.SpeakReplies
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
    var saveName: ApiResult<Unit> = ApiResult.Ok(Unit)
    var recordConsents: ApiResult<Unit> = ApiResult.Ok(Unit)
    var savePlace: ApiResult<Unit> = ApiResult.Ok(Unit)
    var places: ApiResult<List<PlaceDto>> = ApiResult.Ok(emptyList())
    var deletePlace: ApiResult<Unit> = ApiResult.Ok(Unit)
    var profileName: ApiResult<String> = ApiResult.Ok("")

    var deleteChat: ApiResult<Unit> = ApiResult.Ok(Unit)

    /** What each chat's latest task is, when it differs from [latestTask]. */
    val latestTasks = mutableMapOf<String, ApiResult<TaskDto?>>()

    /** The chats [latestTask] was asked about, in order. */
    val latestTaskAsked = mutableListOf<String>()

    /** The chat the last message or recording was sent into. */
    var lastChat: String? = null

    /** The location the last call that takes one was given. */
    var lastLocation: DeviceLocation? = null
    var sendMessage: ApiResult<Unit> = ApiResult.Ok(Unit)
    var sendVoice: ApiResult<Unit> = ApiResult.Ok(Unit)
    var spoken: ApiResult<SpokenAudio> = ApiResult.Ok(SpokenAudio(byteArrayOf(1, 2, 3), "audio/wav"))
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

    override suspend fun saveName(name: String): ApiResult<Unit> {
        calls += "saveName:$name"
        return saveName
    }

    override suspend fun savePlace(
        label: String,
        line: String,
        city: String,
        pincode: String,
        location: DeviceLocation?,
    ): ApiResult<Unit> {
        calls += "place:$label:$line:$city:$pincode"
        lastLocation = location
        return savePlace
    }

    override suspend fun places(): ApiResult<List<PlaceDto>> {
        calls += "places"
        return places
    }

    override suspend fun deletePlace(id: String): ApiResult<Unit> {
        calls += "deletePlace:$id"
        return deletePlace
    }

    override suspend fun profileName(): ApiResult<String> {
        calls += "profileName"
        return profileName
    }

    override suspend fun recordConsents(
        types: List<String>,
        version: String,
    ): ApiResult<Unit> {
        calls += "consents:${types.joinToString(",")}:$version"
        return recordConsents
    }

    override suspend fun sendVoice(
        idempotencyKey: String,
        audio: ByteArray,
        mimeType: String,
        location: DeviceLocation?,
        chat: String,
        attachments: List<String>,
    ): ApiResult<Unit> {
        calls += "voice:$idempotencyKey:${audio.size}:$mimeType"
        lastLocation = location
        lastChat = chat
        return sendVoice
    }

    override suspend fun spokenReply(id: String): ApiResult<SpokenAudio> {
        calls += "spoken:$id"
        return spoken
    }

    override suspend fun sendMessage(
        idempotencyKey: String,
        text: String,
        location: DeviceLocation?,
        chat: String,
        attachments: List<String>,
    ): ApiResult<Unit> {
        calls += "send:$idempotencyKey"
        lastLocation = location
        lastChat = chat
        return sendMessage
    }

    override suspend fun latestTask(chat: String): ApiResult<TaskDto?> {
        calls += "latestTask"
        latestTaskAsked += chat
        return latestTasks[chat] ?: latestTask
    }

    override suspend fun deleteChat(chat: String): ApiResult<Unit> {
        calls += "deleteChat:$chat"
        return deleteChat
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

    var steps: ApiResult<List<StepDto>> = ApiResult.Ok(emptyList())

    override suspend fun taskSteps(taskId: String): ApiResult<List<StepDto>> {
        calls += "steps:$taskId"
        return steps
    }

    var secret: ApiResult<Unit> = ApiResult.Ok(Unit)
    var review: ApiResult<ReviewSessionDto> = ApiResult.Failure(409, null)

    var takeover: ApiResult<TakeoverSessionDto> = ApiResult.Offline

    override suspend fun takeoverSession(taskId: String): ApiResult<TakeoverSessionDto> {
        calls += "takeover-session:$taskId"
        return takeover
    }

    override suspend fun takeoverResult(
        taskId: String,
        body: TakeoverResultBody,
        key: String,
    ): ApiResult<Unit> {
        calls += "takeover-result:$taskId"
        return ApiResult.Ok(Unit)
    }

    override suspend fun reviewSession(taskId: String): ApiResult<ReviewSessionDto> {
        calls += "review-session:$taskId"
        return review
    }

    override suspend fun reviewed(
        taskId: String,
        outcome: String,
        reference: String?,
    ): ApiResult<Unit> {
        calls += "reviewed:$taskId:$outcome" + (reference?.let { ":$it" } ?: "")
        return ApiResult.Ok(Unit)
    }

    override suspend fun submitSecret(
        taskId: String,
        code: String?,
        username: String?,
        password: String?,
    ): ApiResult<Unit> {
        // The values themselves are not recorded, only which were given.
        calls += "secret:$taskId:${code != null}:${username != null}:${password != null}"
        return secret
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

/** A phone that is at a fixed place, or has no location to give. */
internal class FakeLocation(
    var permitted: Boolean = true,
    var at: DeviceLocation? = DeviceLocation(12.9716, 77.6412, 25f),
) : LocationProvider {
    override fun hasPermission() = permitted

    override suspend fun current(): DeviceLocation? = if (permitted) at else null
}

/** A speaker that remembers what it was asked to say. */
internal class FakePlayer : AudioPlayer {
    val played = mutableListOf<Pair<Int, String>>()
    var stops = 0

    override suspend fun play(
        audio: ByteArray,
        mimeType: String,
    ) {
        played += audio.size to mimeType
    }

    override fun stop() {
        stops++
    }
}

internal class FakeSpeakReplies(
    var on: Boolean = true,
) : SpeakReplies {
    override val enabled: Flow<Boolean> get() = flowOf(on)

    override suspend fun isEnabled() = on

    override suspend fun setEnabled(value: Boolean) {
        on = value
    }
}
