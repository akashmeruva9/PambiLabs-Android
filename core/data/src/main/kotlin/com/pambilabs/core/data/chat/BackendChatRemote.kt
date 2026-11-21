package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.StreamException
import com.pambilabs.core.data.network.StreamMessageDto
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.session.SessionStore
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

    /** On connecting, bring the current task's card up to date, in case it changed while the app was away. */
    private suspend fun catchUp(emit: suspend (RemoteEvent) -> Unit) {
        val task = (api.latestTask() as? ApiResult.Ok)?.value ?: return
        val snapshot = state.read()
        if (task.id == snapshot.taskId && snapshot.ownerId != null) emit(progress(snapshot.ownerId, task))
    }

    private suspend fun handleMessage(
        event: SseEvent,
        emit: suspend (RemoteEvent) -> Unit,
    ) {
        val text =
            runCatching { json.decodeFromString(StreamMessageDto.serializer(), event.data).text }.getOrNull()
                ?: return
        val id = "srv-${event.id ?: clock()}"
        val at = event.id?.toLongOrNull()?.takeIf { it >= MIN_EPOCH_MILLIS } ?: clock()
        val task = (api.latestTask() as? ApiResult.Ok)?.value
        val snapshot = state.read()
        when {
            task != null && task.id == snapshot.taskId && snapshot.ownerId != null -> {
                emit(RemoteEvent.NewMessage(id, text, task = null, atMillis = at))
                emit(progress(snapshot.ownerId, task))
            }

            task != null && !task.isEnded() -> {
                val card = TaskCard(task.goal, task.status(), currentStep = null)
                emit(RemoteEvent.NewMessage(id, text, card, at))
                state.write(snapshot.copy(taskId = task.id, ownerId = id))
                emit(progress(id, task))
            }

            else -> {
                emit(RemoteEvent.NewMessage(id, text, task = null, atMillis = at))
            }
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
    ): SendResult = api.sendMessage(messageId, text).toSendResult()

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
        val snapshot = state.read()
        val backendTaskId = snapshot.taskId
        if (snapshot.ownerId != taskId || backendTaskId == null) return SendResult.Rejected
        return when (val r = api.cancelTask(backendTaskId)) {
            // Already over: stopping it again changes nothing.
            is ApiResult.Failure -> if (r.status == CONFLICT) SendResult.Delivered else r.toSendResult()

            else -> r.toSendResult()
        }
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
        private const val CONFLICT = 409
        private const val UNAUTHORIZED = 401
        private const val REQUEST_TIMEOUT = 408
        private const val TOO_MANY_REQUESTS = 429
        private val CLIENT_ERRORS = 400..499

        /** 1 s, 2 s, 4 s ... up to 30 s. */
        fun backoffMillis(attempt: Int): Long = minOf(30_000L, 1_000L shl minOf(attempt, 5))
    }
}
