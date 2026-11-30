package com.pambilabs.feature.chat

import androidx.compose.runtime.Immutable
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatAttachment
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.DEFAULT_CHAT
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.MAX_ATTACHMENTS
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.connections.ConnectionLimits
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.location.LocationExplained
import com.pambilabs.core.data.review.LiveViewResult
import com.pambilabs.core.data.review.SecureLink
import com.pambilabs.core.data.review.SecurePages
import com.pambilabs.core.data.routines.RoutineLimits
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutinesRepository
import com.pambilabs.core.data.routines.RoutinesResult
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.emergency.EmergencyCheck
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.ChatItem
import com.pambilabs.feature.chat.activity.StatusCheck
import com.pambilabs.feature.chat.activity.TaskActivity
import com.pambilabs.feature.chat.activity.Toggle
import com.pambilabs.feature.chat.activity.buildChatItems
import com.pambilabs.feature.chat.activity.isAwaitingReply
import com.pambilabs.feature.chat.activity.tasksToRefresh
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

/** What the microphone is doing. */
sealed interface VoiceState {
    data object Idle : VoiceState

    data class Recording(
        val seconds: Int,
    ) : VoiceState

    /** The recording is on its way to the backend. */
    data object Sending : VoiceState
}

/**
 * A short line above the composer. Most are about voice; [StopFailed] is a Stop that did not reach the backend,
 * [LiveUnavailable] a Watch live the backend could not give, [SecurePageBlocked] a secure link the app won't open.
 */
enum class VoiceNotice {
    TooShort,
    NoConnection,
    Failed,
    MicUnavailable,
    PermissionDenied,
    StopFailed,
    LiveUnavailable,
    SecurePageBlocked,

    /** More documents were picked than one message can carry ([MAX_ATTACHMENTS]); the first ones were kept. */
    TooManyDocuments,

    /** The phone could not confirm it is the user (no screen lock, or locked out), so nothing was saved. */
    ConfirmFailed,

    /** The phone has no document picker (rare, some locked-down devices). */
    NoPicker,
}

/** Why a picked document could not be saved. The chip says it in plain words, with ✕ to remove it. */
enum class AttachError { TooLarge, UnsupportedType, Full, Unreadable, Network, Failed }

/**
 * A document the user is attaching to their next message. It is saved to their files (Connections > Files, removable
 * there) as soon as it is picked; [savedId] is its id there once saved. Only its name, type and size are on the
 * phone: the contents are read once, uploaded and let go of.
 */
@Immutable
data class ComposerAttachment(
    /** The picked document's uri: identifies the chip while it is being saved. */
    val key: String,
    /** Empty until the phone has read it. */
    val name: String = "",
    val mimeType: String = "",
    val sizeBytes: Long? = null,
    val savedId: String? = null,
    val error: AttachError? = null,
) {
    val isSaving: Boolean get() = savedId == null && error == null
}

/** The secure page open full screen: a take-over link from a message, or a task's live view ([live]). */
@Immutable
data class OpenSecurePage(
    val link: SecureLink,
    val live: Boolean,
)

@Immutable
data class ChatUiState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    /** The conversation as the list shows it: messages, each task's activity, times and the typing row. */
    val items: List<ChatItem> = emptyList(),
    val input: String = "",
    val voice: VoiceState = VoiceState.Idle,
    val notice: VoiceNotice? = null,
    /** False until the user has been told why Pambi wants the location. Starts true so nothing flashes up early. */
    val locationExplained: Boolean = true,
    /** Weekly status checks the user asked for from a receipt card, by acknowledgement number. */
    val statusChecks: Map<String, StatusCheck> = emptyMap(),
    /** The secure page shown in the app's own browser; in memory only (its link carries a token). */
    val securePage: OpenSecurePage? = null,
    /** The task whose live view is being asked for, so its button shows it is busy. */
    val liveOpening: String? = null,
    /** Documents going with the next message, at most [MAX_ATTACHMENTS]. */
    val attachments: List<ComposerAttachment> = emptyList(),
) {
    /** The user has had the last word and Pambi has not answered yet: show that it is working on it. */
    val isThinking: Boolean get() = messages.isAwaitingReply()

    /** A task Pambi is working on right now, if any: the screen keeps its clock and its pill going. */
    val working: TaskActivity? get() =
        items.firstNotNullOfOrNull { (it as? ChatItem.Activity)?.activity?.takeIf { a -> !a.phase.isOver } }

    /** Words are needed (what to do with the documents), and every document must be saved first. */
    val canSend: Boolean get() = input.isNotBlank() && attachments.all { it.savedId != null }

    /** Room for another document on this message. */
    val canAttach: Boolean get() = attachments.size < MAX_ATTACHMENTS
}

@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chat: ChatRepository,
        private val recorder: VoiceRecorder,
        private val location: LocationExplained,
        private val emergency: EmergencyCheck,
        private val routines: RoutinesRepository,
        private val securePages: SecurePages,
        private val files: ConnectionsRepository,
        private val authenticator: BiometricAuthenticator,
    ) : ViewModel() {
        /** Which chat this screen is: part of the route, so it survives the process being recreated. */
        private val chatId: String = savedStateHandle.get<String>("chatId") ?: DEFAULT_CHAT
        private val input = MutableStateFlow(savedStateHandle.get<String>("initialPrompt").orEmpty())
        private val voice = MutableStateFlow<VoiceState>(VoiceState.Idle)
        private val notice = MutableStateFlow<VoiceNotice?>(null)
        private var timer: Job? = null
        private val explained = MutableStateFlow(true)
        private val toggles = MutableStateFlow<Map<String, Toggle>>(emptyMap())
        private val checks = MutableStateFlow<Map<String, StatusCheck>>(emptyMap())
        private val securePage = MutableStateFlow<OpenSecurePage?>(null)
        private val liveOpening = MutableStateFlow<String?>(null)
        private val attachments = MutableStateFlow<List<ComposerAttachment>>(emptyList())

        init {
            viewModelScope.launch { explained.value = location.isExplained() }
            // Only this chat's replies are spoken while it is on screen.
            chat.setActiveChat(chatId)
            viewModelScope.launch {
                // Again whenever a new task appears in the chat.
                chat
                    .messages(chatId)
                    .map { messages -> messages.mapNotNull { it.taskRef }.distinct() }
                    .distinctUntilChanged()
                    .collectLatest { catchUp() }
            }
        }

        private val conversation =
            combine(chat.messages(chatId), chat.activity(chatId), toggles) { messages, steps, open ->
                messages to buildChatItems(messages, steps, open)
            }

        private val extras =
            combine(explained, checks, securePage, liveOpening, attachments) { known, set, page, opening, attached ->
                Extras(known, set, page, opening, attached)
            }

        val uiState: StateFlow<ChatUiState> =
            combine(
                conversation,
                input,
                voice,
                notice,
                extras,
            ) { (messages, items), text, voiceState, voiceNotice, more ->
                ChatUiState(
                    messages = messages,
                    items = items,
                    input = text,
                    voice = voiceState,
                    notice = voiceNotice,
                    locationExplained = more.explained,
                    statusChecks = more.checks,
                    securePage = more.page,
                    liveOpening = more.opening,
                    attachments = more.attachments,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatUiState())

        /**
         * Brings the activity of the chat's recent tasks up to date: steps missed while the app was closed, and,
         * while a task is still going, its new steps every few seconds (a backend that runs tasks in another
         * process sends no steps on the stream, only on request). Stops once nothing is going.
         */
        private suspend fun catchUp() {
            val asked = mutableSetOf<String>()
            while (true) {
                val messages = chat.messages(chatId).first()
                val steps = chat.activity(chatId).first()
                val due = tasksToRefresh(messages, steps)
                // A task with no steps at all is asked about once: an old backend has none to give.
                val fetch = due.filter { task -> steps.any { it.taskId == task } || asked.add(task) }
                if (fetch.isEmpty()) return
                fetch.forEach { chat.refreshActivity(it) }
                delay(POLL_MS)
            }
        }

        /** The user opened or shut a task's steps. Holds until the task moves on (it shuts itself when done). */
        fun onToggleActivity(
            taskId: String,
            phase: ActivityPhase,
            expanded: Boolean,
        ) {
            toggles.update { it + (taskId to Toggle(phase, !expanded)) }
        }

        fun onInputChanged(text: String) {
            notice.value = null
            input.update { text }
        }

        /**
         * Checks what the user is about to send for emergency words, on the phone, before anything else (even the
         * location question): the emergency card shows at once, with no network. The message is still sent.
         */
        fun onSendRequested() {
            emergency.check(input.value)
        }

        fun onSend() {
            val text = input.value
            // A document still being saved, or one that could not be, holds the message until it is saved or removed.
            if (text.isBlank() || attachments.value.any { it.savedId == null }) return
            chat.stopSpeaking()
            // Clear at once so the field is ready for the next message; the outbox now owns delivery.
            input.update { "" }
            val attached = takeSaved()
            viewModelScope.launch { chat.send(chatId, text, attached) }
        }

        // --- attaching documents ---

        /**
         * Saving a document to the user's files is confirmed with the phone's biometrics or screen lock first, as it
         * is in Connections (Android rule 6: Vault writes need a BiometricPrompt). True only when the user confirmed.
         */
        suspend fun confirmSave(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
        ): Boolean {
            val result = authenticator.authenticate(activity, title, subtitle)
            if (result != BiometricResult.Success && result != BiometricResult.Canceled) {
                notice.value = VoiceNotice.ConfirmFailed
            }
            return result == BiometricResult.Success
        }

        /**
         * The user picked documents with the system picker and confirmed saving them. Each becomes a chip at once, and
         * is checked and saved to their files with a label from [labelFormat] ("From chat: %1$s"). At most
         * [MAX_ATTACHMENTS] in all; any more are left out and the user is told.
         */
        fun onDocumentsPicked(
            uris: List<String>,
            labelFormat: String,
        ) {
            notice.value = null
            val fresh = uris.distinct().filter { uri -> attachments.value.none { it.key == uri } }
            val room = (MAX_ATTACHMENTS - attachments.value.size).coerceAtLeast(0)
            if (fresh.size > room) notice.value = VoiceNotice.TooManyDocuments
            fresh.take(room).forEach { uri ->
                attachments.update { it + ComposerAttachment(key = uri) }
                viewModelScope.launch { save(uri, labelFormat) }
            }
        }

        /** ＋ > Attach a document with [MAX_ATTACHMENTS] already on the message: nothing to pick, say why. */
        fun onAttachFull() {
            notice.value = VoiceNotice.TooManyDocuments
        }

        fun onPickerUnavailable() {
            notice.value = VoiceNotice.NoPicker
        }

        /** ✕ on a chip: it does not go with the message, and the copy saved for it is deleted from the user's files. */
        fun onRemoveAttachment(key: String) {
            val gone = attachments.value.firstOrNull { it.key == key } ?: return
            attachments.update { list -> list.filterNot { it.key == key } }
            gone.savedId?.let { id -> viewModelScope.launch { files.deleteFile(id) } }
        }

        private suspend fun save(
            uri: String,
            labelFormat: String,
        ) {
            val picked =
                when (val r = files.describeFile(uri)) {
                    is ConnectionsResult.Success -> r.value
                    is ConnectionsResult.Failure -> return change(uri) { it.copy(error = r.error.toAttachError()) }
                }
            change(uri) { it.copy(name = picked.name, mimeType = picked.mimeType, sizeBytes = picked.sizeBytes) }
            val label = attachLabel(labelFormat, picked.name.substringBeforeLast('.').ifBlank { picked.name })
            when (val r = files.uploadFile(UUID.randomUUID().toString(), picked, label)) {
                is ConnectionsResult.Success -> {
                    if (attachments.value.any { it.key == uri }) {
                        change(uri) { it.copy(savedId = r.value.id) }
                    } else {
                        // Removed while it was being saved: it is not wanted, so it is not kept either.
                        files.deleteFile(r.value.id)
                    }
                }

                is ConnectionsResult.Failure -> {
                    change(uri) { it.copy(error = r.error.toAttachError()) }
                }
            }
        }

        private fun change(
            key: String,
            edit: (ComposerAttachment) -> ComposerAttachment,
        ) = attachments.update { list -> list.map { if (it.key == key) edit(it) else it } }

        /** The saved documents, as they go with a message; the chips are cleared. */
        private fun takeSaved(): List<ChatAttachment> {
            val saved =
                attachments.value.mapNotNull { a ->
                    a.savedId?.let { ChatAttachment(it, a.name, a.mimeType, a.sizeBytes) }
                }
            attachments.update { list -> list.filter { it.savedId == null } }
            return saved
        }

        /** The user tapped Stop on a running task. The task's own steps then show it as stopped. */
        fun onStopTask(taskId: String) {
            notice.value = null
            viewModelScope.launch {
                if (chat.stopTask(taskId) != SendResult.Delivered) notice.value = VoiceNotice.StopFailed
            }
        }

        /**
         * The user's own tap on a receipt card: a routine that opens the portal's status page every Monday morning
         * and tells them what it says. Status pages need a security code, so each run stops for the user's take-over;
         * the routine never gets around it. Nothing is created without this tap.
         */
        fun onWeeklyCheck(receipt: GovReceipt) {
            val ref = receipt.reference
            if (checks.value[ref] == StatusCheck.Saving || checks.value[ref] == StatusCheck.Set) return
            checks.update { it + (ref to StatusCheck.Saving) }
            viewModelScope.launch {
                val r =
                    routines.create(
                        idempotencyKey = "status-check-$ref",
                        title = statusTitle(receipt).take(RoutineLimits.MAX_TITLE),
                        prompt = statusPrompt(receipt),
                        schedule = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), LocalTime.of(STATUS_HOUR, 0)),
                        enabled = true,
                    )
                val state = if (r is RoutinesResult.Success) StatusCheck.Set else StatusCheck.Failed
                checks.update { it + (ref to state) }
            }
        }

        /** A take-over link from Pambi: opens in the app's own browser, never in another app. */
        fun onOpenSecurePage(url: String) {
            val link = securePages.link(url)
            if (link == null) {
                notice.value = VoiceNotice.SecurePageBlocked
                return
            }
            notice.value = null
            securePage.value = OpenSecurePage(link, live = false)
        }

        /**
         * The user's tap on Watch live while a task runs: asks the backend for a fresh, single-use link and opens it
         * in the app's own browser, view only (the page refuses input unless the task waits for a take-over).
         */
        fun onWatchLive(taskId: String) {
            if (liveOpening.value != null) return
            notice.value = null
            liveOpening.value = taskId
            viewModelScope.launch {
                when (val r = securePages.live(taskId)) {
                    is LiveViewResult.Ready -> securePage.value = OpenSecurePage(r.link, live = true)
                    LiveViewResult.Offline -> notice.value = VoiceNotice.NoConnection
                    LiveViewResult.Unavailable -> notice.value = VoiceNotice.LiveUnavailable
                }
                liveOpening.value = null
            }
        }

        /** The secure page was closed; its link is dropped (it was single-use). */
        fun onSecurePageClosed() {
            securePage.value = null
        }

        fun onRetry(messageId: String) {
            viewModelScope.launch { chat.retry(messageId) }
        }

        /** The microphone was tapped and the permission is granted: start listening. */
        fun onMicTapped() {
            if (voice.value != VoiceState.Idle) return
            chat.stopSpeaking() // the user's turn: Pambi stops talking
            notice.value = null
            if (!recorder.start()) {
                notice.value = VoiceNotice.MicUnavailable
                return
            }
            voice.value = VoiceState.Recording(0)
            timer =
                viewModelScope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(TICK_MS)
                        elapsed += TICK_MS
                        if (elapsed >= VoiceRecorder.MAX_MILLIS) {
                            // The speech service takes 30 seconds at most, so send what there is.
                            onStopRecording()
                            return@launch
                        }
                        voice.value = VoiceState.Recording((elapsed / TICK_MS).toInt())
                    }
                }
        }

        /** The user has been told why the location is wanted; whatever they answered, do not ask again. */
        fun onLocationExplained() {
            explained.value = true
            viewModelScope.launch { location.markExplained() }
        }

        fun onPermissionDenied() {
            notice.value = VoiceNotice.PermissionDenied
        }

        /** Stop listening and send what was said. */
        fun onStopRecording() {
            if (voice.value !is VoiceState.Recording) return
            timer?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                voice.value = VoiceState.Idle
                notice.value = VoiceNotice.TooShort
                return
            }
            voice.value = VoiceState.Sending
            // Saved documents go with what is said; ones still saving wait for the next message.
            val attached =
                attachments.value.mapNotNull { a ->
                    a.savedId?.let { ChatAttachment(it, a.name, a.mimeType, a.sizeBytes) }
                }
            viewModelScope.launch {
                val result = chat.sendVoice(chatId, recording, attached)
                notice.value =
                    when (result) {
                        SendResult.Delivered -> null
                        SendResult.Retryable -> VoiceNotice.NoConnection
                        SendResult.Rejected -> VoiceNotice.Failed
                    }
                if (result == SendResult.Delivered) {
                    val sent = attached.map { it.id }.toSet()
                    attachments.update { list -> list.filterNot { it.savedId in sent } }
                }
                voice.value = VoiceState.Idle
            }
        }

        fun onCancelRecording() {
            timer?.cancel()
            recorder.cancel()
            voice.value = VoiceState.Idle
        }

        override fun onCleared() {
            recorder.cancel()
            chat.setActiveChat(null)
        }

        /** A one-tap answer, such as "I've paid" after paying in the merchant's app. */
        fun onQuickReply(text: String) {
            chat.stopSpeaking()
            send(text)
        }

        private fun send(text: String) {
            viewModelScope.launch { chat.send(chatId, text, emptyList()) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val TICK_MS = 1_000L
            const val POLL_MS = 4_000L
        }
    }

private const val STATUS_HOUR = 10

/** The smaller pieces of the screen's state, combined once. */
private data class Extras(
    val explained: Boolean,
    val checks: Map<String, StatusCheck>,
    val page: OpenSecurePage?,
    val opening: String?,
    val attachments: List<ComposerAttachment>,
)

private fun ConnectionsError.toAttachError(): AttachError =
    when (this) {
        ConnectionsError.TooLarge -> AttachError.TooLarge
        ConnectionsError.UnsupportedType -> AttachError.UnsupportedType
        ConnectionsError.Full -> AttachError.Full
        ConnectionsError.EmptyFile, ConnectionsError.FileUnreadable -> AttachError.Unreadable
        ConnectionsError.Network -> AttachError.Network
        else -> AttachError.Failed
    }

/** [format] with [name], shortened with "…" so the whole label fits the backend's 40 characters. */
internal fun attachLabel(
    format: String,
    name: String,
): String {
    val max = ConnectionLimits.MAX_FILE_LABEL
    val trimmed = name.trim()
    val full = format.format(trimmed)
    if (full.length <= max) return full
    val room = (max - (full.length - trimmed.length) - 1).coerceAtLeast(1)
    return format.format(trimmed.take(room).trimEnd() + "…").take(max)
}

/** The routine's name in the list: the number is what the user recognises. */
internal fun statusTitle(receipt: GovReceipt): String =
    when (receipt.portal) {
        GovPortal.Nch -> "Consumer complaint ${receipt.reference}"
        else -> "Grievance ${receipt.reference}"
    }

/** What the routine asks Pambi each week. The number was checked on the portal; the page is the portal's own. */
internal fun statusPrompt(receipt: GovReceipt): String {
    val where = receipt.statusUrl ?: ""
    return "Check the status of my complaint ${receipt.reference} on $where and tell me what it says. " +
        "I will type the security code myself. Do not submit, send or change anything."
}
