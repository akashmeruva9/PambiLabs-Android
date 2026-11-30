package com.pambilabs.core.data.chat

import com.pambilabs.core.data.family.FamilyEvent
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.data.health.HealthEvents
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.FamilyEventDto
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.SpokenDto
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.StepDto
import com.pambilabs.core.data.network.StreamException
import com.pambilabs.core.data.network.StreamLinkDto
import com.pambilabs.core.data.network.StreamMessageDto
import com.pambilabs.core.data.network.StreamPrescriptionDto
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRequest
import com.pambilabs.core.data.secret.SecretRequests
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.Json

/**
 * The real backend behind the chat. The backend's model is one conversation with one current task: messages go
 * in over POST, and Pambi's replies arrive on a server-sent event stream. This turns that into what the chat
 * and task screens show.
 *
 * - A reply that arrives while a new task is still going carries that task's card; later replies for the same
 *   task update the card. A task that is already over when its first reply arrives gets no card (a greeting
 *   does not need one).
 * - A task waiting for approval becomes the approval screen's prompt. Questions and code requests stay as chat
 *   messages the user answers by typing.
 * - The stream is open only while the user is signed in and online.
 */
internal class BackendChatRemote(
    private val api: PambiApi,
    private val sessions: SessionStore,
    private val state: StreamState,
    private val signedIn: Flow<Boolean>,
    private val online: Flow<Boolean>,
    private val clock: () -> Long,
    private val json: Json,
    private val locations: LocationProvider,
    private val secrets: SecretRequests = SecretRequests(),
    private val emergencies: EmergencyAlerts = EmergencyAlerts(),
    private val healthEvents: HealthEvents = HealthEvents(),
    private val family: FamilyEvents = FamilyEvents(),
    private val waitBeforeRetry: suspend (attempt: Int) -> Unit = { delay(backoffMillis(it)) },
) : ChatRemote {
    override val events: Flow<RemoteEvent> =
        channelFlow {
            combine(signedIn, online) { s, o -> s && o }
                .distinctUntilChanged()
                .collectLatest { active -> if (active) follow { send(it) } }
        }

    private suspend fun follow(emit: suspend (RemoteEvent) -> Unit) {
        var attempt = 0
        while (true) {
            try {
                catchUp(emit)
                api.stream(state.read().lastEventId).collect { event ->
                    when (event.type) {
                        SseEvent.OPEN -> attempt = 0
                        "message" -> handleMessage(event, emit)
                        "audio" -> handleAudio(event, emit)
                        "step" -> handleStep(event, emit)
                        "prescription" -> handlePrescription(event)
                        "family" -> handleFamily(event)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamException) {
                // Signed out: stop. The gate above restarts this when the user signs in again.
                if (e.result == ApiResult.SignedOut) return
            } catch (_: java.io.IOException) {
                // fall through to retry
            }
            waitBeforeRetry(attempt++)
        }
    }

    /**
     * On connecting, bring every chat's current task card up to date, in case it changed while the app was away:
     * a task left running in one chat may have finished, or be waiting for the user, in the meantime.
     */
    private suspend fun catchUp(emit: suspend (RemoteEvent) -> Unit) {
        for ((chatId, ref) in state.read().chats) {
            val task = (api.latestTask(chatId) as? ApiResult.Ok)?.value ?: continue
            if (task.id == ref.taskId) emit(progress(ref.ownerId, task))
        }
    }

    /** A step of a task. One that cannot be read or placed is skipped: the rest of the stream still matters. */
    private suspend fun handleStep(
        event: SseEvent,
        emit: suspend (RemoteEvent) -> Unit,
    ) {
        val dto = runCatching { json.decodeFromString(StepDto.serializer(), event.data) }.getOrNull()
        dto?.toStep(clock)?.let { emit(RemoteEvent.Step(it)) }
        event.id?.let { state.write(state.read().copy(lastEventId = it)) }
    }

    /** A prescription photo has been read: the health screens fetch it again. Nothing about it is kept here. */
    private suspend fun handlePrescription(event: SseEvent) {
        runCatching { json.decodeFromString(StreamPrescriptionDto.serializer(), event.data) }
            .getOrNull()
            ?.id
            ?.takeIf { it.isNotBlank() }
            ?.let { healthEvents.onPrescriptionRead(it) }
        event.id?.let { state.write(state.read().copy(lastEventId = it)) }
    }

    /** Something in family mode changed: tell the screens to fetch it. The event carries only a kind and IDs. */
    private suspend fun handleFamily(event: SseEvent) {
        val dto = runCatching { json.decodeFromString(FamilyEventDto.serializer(), event.data) }.getOrNull()
        dto?.kind?.takeIf { it.isNotBlank() }?.let { family.emit(FamilyEvent(it, dto.linkId, dto.id)) }
        event.id?.let { state.write(state.read().copy(lastEventId = it)) }
    }

    override suspend fun steps(taskId: String): List<TaskStep>? =
        (api.taskSteps(taskId) as? ApiResult.Ok)?.value?.mapNotNull { it.toStep(clock) }

    /** The backend has a spoken version of the last reply ready: fetch it. A reply that cannot be fetched is skipped. */
    private suspend fun handleAudio(
        event: SseEvent,
        emit: suspend (RemoteEvent) -> Unit,
    ) {
        val spoken = runCatching { json.decodeFromString(SpokenDto.serializer(), event.data) }.getOrNull() ?: return
        val audio = (api.spokenReply(spoken.id) as? ApiResult.Ok)?.value ?: return
        emit(RemoteEvent.Spoken(audio.bytes, audio.mimeType, spoken.chat ?: DEFAULT_CHAT_ID))
    }

    private suspend fun handleMessage(
        event: SseEvent,
        emit: suspend (RemoteEvent) -> Unit,
    ) {
        val message =
            runCatching { json.decodeFromString(StreamMessageDto.serializer(), event.data) }.getOrNull() ?: return
        val text = message.text
        val chatId = message.chat ?: DEFAULT_CHAT_ID
        // The field is a trigger only: the card and its numbers are the app's own. A reason the app does not know
        // still shows the medical card, since being shown it needlessly is far better than missing one.
        message.emergency?.let {
            emergencies.raise(if (it.reason == "distress") EmergencyReason.Distress else EmergencyReason.Medical)
        }
        if (message.from != null) {
            handleFromSomeoneElse(event, message, chatId, emit)
            return
        }
        // Only web links are opened: a link the backend sends is https (or http on a development build).
        val link =
            message.review?.takeIf { it.taskId.isNotBlank() }?.let {
                // A review opens inside the app, never in another app or the browser.
                StreamLinkDto(url = REVIEW_SCHEME + it.taskId, label = "", kind = "review")
            } ?: message.takeover?.takeIf { it.taskId.isNotBlank() }?.let {
                // So does a take-over: the page opens in the app's own browser, with Done to hand it back.
                StreamLinkDto(url = TAKEOVER_SCHEME + it.taskId, label = "", kind = "takeover")
            } ?: message.link?.takeIf {
                it.kind != "secure" && (it.url.startsWith("https://") || it.url.startsWith("http://"))
            }
        // Only a well-formed Android package name is kept.
        val appPackage = link?.appPackage?.takeIf { PACKAGE.matches(it) }
        message.secret?.let { s ->
            val kind =
                when (s.kind) {
                    "otp" -> SecretKind.Otp
                    "login" -> SecretKind.Login
                    else -> null
                }
            if (kind != null && s.taskId.isNotBlank()) secrets.open(SecretRequest(s.taskId, kind, s.host, text))
        }
        val id = "srv-${event.id ?: clock()}"
        val at = event.id?.toLongOrNull()?.takeIf { it >= MIN_EPOCH_MILLIS } ?: clock()
        val task = (api.latestTask(chatId) as? ApiResult.Ok)?.value
        val snapshot = state.read()
        val ref = snapshot.chats[chatId]
        when {
            task != null && ref != null && task.id == ref.taskId -> {
                emit(
                    RemoteEvent.NewMessage(
                        id,
                        text,
                        task = null,
                        atMillis = at,
                        chatId = chatId,
                        link?.url,
                        link?.label,
                        link?.kind,
                        appPackage,
                        taskRef = message.taskId ?: task.id,
                    ),
                )
                emit(progress(ref.ownerId, task))
            }

            task != null && !task.isEnded() -> {
                val card = TaskCard(task.goal, task.status(), currentStep = null)
                emit(
                    RemoteEvent.NewMessage(
                        id,
                        text,
                        card,
                        at,
                        chatId,
                        link?.url,
                        link?.label,
                        link?.kind,
                        appPackage,
                        taskRef = message.taskId ?: task.id,
                    ),
                )
                state.write(snapshot.with(chatId, ChatTaskRef(task.id, ownerId = id)))
                emit(progress(id, task))
            }

            else -> {
                emit(
                    RemoteEvent.NewMessage(
                        id,
                        text,
                        task = null,
                        atMillis = at,
                        chatId = chatId,
                        link?.url,
                        link?.label,
                        link?.kind,
                        appPackage,
                        taskRef = message.taskId,
                    ),
                )
            }
        }
        event.id?.let { state.write(state.read().copy(lastEventId = it)) }
    }

    /**
     * Words that are not Pambi's. A family helper's reply is shown with their name and never treated as Pambi's (no
     * task card, no link, no secret box). Any other sender this app does not know is not shown.
     */
    private suspend fun handleFromSomeoneElse(
        event: SseEvent,
        message: StreamMessageDto,
        chatId: String,
        emit: suspend (RemoteEvent) -> Unit,
    ) {
        val from = message.from
        if (from?.kind == "helper" && message.text.isNotBlank()) {
            val at = event.id?.toLongOrNull()?.takeIf { it >= MIN_EPOCH_MILLIS } ?: clock()
            val name =
                from.name
                    ?.trim()
                    ?.take(MAX_NAME)
                    .orEmpty()
            emit(RemoteEvent.HelperReply("srv-${event.id ?: clock()}", message.text, name, at, chatId))
            family.emit(FamilyEvent("reply", from.linkId, message.helpId))
        }
        event.id?.let { state.write(state.read().copy(lastEventId = it)) }
    }

    private fun progress(
        ownerId: String,
        task: TaskDto,
    ) = RemoteEvent.TaskProgress(ownerId, task.status(), step = null, prompt = task.prompt(ownerId))

    override suspend fun send(
        messageId: String,
        text: String,
        chatId: String,
        attachmentIds: List<String>,
    ): SendResult = api.sendMessage(messageId, text, locations.current(), chatId, attachmentIds).toSendResult()

    override suspend fun sendVoice(
        messageId: String,
        audio: ByteArray,
        mimeType: String,
        chatId: String,
        attachmentIds: List<String>,
    ): SendResult = api.sendVoice(messageId, audio, mimeType, locations.current(), chatId, attachmentIds).toSendResult()

    override suspend fun deleteChat(chatId: String): SendResult {
        // The original conversation was never a chat on the backend, and a chat it never heard of is already gone.
        if (chatId == DEFAULT_CHAT_ID) return SendResult.Delivered
        return when (val r = api.deleteChat(chatId)) {
            is ApiResult.Failure -> if (r.status == NOT_FOUND) SendResult.Delivered else r.toSendResult()
            else -> r.toSendResult()
        }
    }

    /** The backend asks questions in words and takes the answer as a message, so there are no options to choose. */
    override suspend fun chooseOption(
        taskId: String,
        optionId: String,
    ): SendResult = SendResult.Rejected

    override suspend fun approve(
        taskId: String,
        approvalId: String,
        signatureBase64: String,
    ): SendResult {
        // Without a registered device key the backend can never accept the signature.
        val deviceId = sessions.read()?.deviceId ?: return SendResult.Rejected
        return api.decide(approvalId, deviceId, signatureBase64).toSendResult()
    }

    override suspend fun cancelTask(taskId: String): SendResult {
        // The card's message id says which chat's task this is.
        val ref =
            state
                .read()
                .chats.values
                .firstOrNull { it.ownerId == taskId } ?: return SendResult.Rejected
        return stopTask(ref.taskId)
    }

    override suspend fun stopTask(serverTaskId: String): SendResult =
        when (val r = api.cancelTask(serverTaskId)) {
            // Already over: stopping it again changes nothing.
            is ApiResult.Failure -> if (r.status == CONFLICT) SendResult.Delivered else r.toSendResult()

            else -> r.toSendResult()
        }

    private fun ApiResult<*>.toSendResult(): SendResult =
        when (this) {
            is ApiResult.Ok -> SendResult.Delivered
            is ApiResult.Failure -> if (isFinal()) SendResult.Rejected else SendResult.Retryable
            ApiResult.Offline, ApiResult.SignedOut -> SendResult.Retryable
        }

    /** The server will never accept this request as sent: a client error that is not about who or when. */
    private fun ApiResult.Failure.isFinal(): Boolean =
        status in CLIENT_ERRORS && status !in setOf(UNAUTHORIZED, REQUEST_TIMEOUT, TOO_MANY_REQUESTS)

    companion object {
        /** Event ids are milliseconds since the epoch; anything smaller is not a time. */
        private const val MIN_EPOCH_MILLIS = 1_000_000_000_000L
        private const val MAX_NAME = 60
        private const val CONFLICT = 409
        private const val NOT_FOUND = 404
        private const val UNAUTHORIZED = 401
        private const val REQUEST_TIMEOUT = 408
        private const val TOO_MANY_REQUESTS = 429
        private val CLIENT_ERRORS = 400..499

        /** 1 s, 2 s, 4 s ... up to 30 s. */
        fun backoffMillis(attempt: Int): Long = minOf(30_000L, 1_000L shl minOf(attempt, 5))
    }
}

private val PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

/** The link of a message that opens a task's final page in the app's review browser. */
const val REVIEW_SCHEME = "pambi-review:"
const val TAKEOVER_SCHEME = "pambi-takeover:"
