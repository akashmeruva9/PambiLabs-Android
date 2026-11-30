package com.pambilabs.core.data.chat

import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskStatusValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal fun ChatMessageEntity.toModel() =
    ChatMessage(
        id = id,
        sender =
            when (sender) {
                SenderValue.USER -> Sender.User
                SenderValue.HELPER -> Sender.Helper
                else -> Sender.Pambi
            },
        senderName = senderName,
        text = text,
        sendState =
            when (sendState) {
                SendStateValue.PENDING -> SendState.Pending
                SendStateValue.SENDING -> SendState.Sending
                SendStateValue.FAILED -> SendState.Failed
                else -> SendState.Sent
            },
        createdAtMillis = createdAtMillis,
        taskRef = taskRef,
        attachments = decodeAttachments(attachments),
        link =
            linkUrl?.takeIf { linkKind != OLD_SECURE_PAGE }?.let { url ->
                MessageLink(
                    url = url,
                    label = linkLabel.orEmpty(),
                    kind =
                        when (linkKind) {
                            "app" -> LinkKind.MerchantApp
                            "takeover" -> LinkKind.Takeover
                            "review" -> LinkKind.Review
                            else -> LinkKind.Other
                        },
                    appPackage = linkPackage,
                )
            },
        task =
            taskTitle?.let {
                TaskCard(
                    title = it,
                    status =
                        when (taskStatus) {
                            TaskStatusValue.WORKING -> TaskStatus.Working
                            TaskStatusValue.NEEDS_YOU -> TaskStatus.NeedsYou
                            TaskStatusValue.DONE -> TaskStatus.Done
                            TaskStatusValue.FAILED -> TaskStatus.Failed
                            TaskStatusValue.CANCELLED -> TaskStatus.Cancelled
                            else -> TaskStatus.Unknown
                        },
                    currentStep = taskStep,
                )
            },
    )

internal fun String?.toTaskStatus(): TaskStatus =
    when (this) {
        TaskStatusValue.WORKING -> TaskStatus.Working
        TaskStatusValue.NEEDS_YOU -> TaskStatus.NeedsYou
        TaskStatusValue.DONE -> TaskStatus.Done
        TaskStatusValue.FAILED -> TaskStatus.Failed
        TaskStatusValue.CANCELLED -> TaskStatus.Cancelled
        else -> TaskStatus.Unknown
    }

internal fun TaskStatus.toValue(): String =
    when (this) {
        TaskStatus.Working -> TaskStatusValue.WORKING
        TaskStatus.NeedsYou -> TaskStatusValue.NEEDS_YOU
        TaskStatus.Done -> TaskStatusValue.DONE
        TaskStatus.Failed -> TaskStatusValue.FAILED
        TaskStatus.Cancelled -> TaskStatusValue.CANCELLED
        TaskStatus.Unknown -> TaskStatusValue.WORKING
    }

/** How a message's attachments are kept in the database column. Unknown keys are ignored, so older rows still read. */
@Serializable
private data class StoredAttachment(
    val id: String,
    val name: String = "",
    val type: String = "",
    val size: Long? = null,
)

private val attachmentsJson = Json { ignoreUnknownKeys = true }
private val attachmentsSerializer = ListSerializer(StoredAttachment.serializer())

internal fun encodeAttachments(attachments: List<ChatAttachment>): String? =
    if (attachments.isEmpty()) {
        null
    } else {
        attachmentsJson.encodeToString(
            attachmentsSerializer,
            attachments.map { StoredAttachment(it.id, it.name, it.mimeType, it.sizeBytes) },
        )
    }

internal fun decodeAttachments(stored: String?): List<ChatAttachment> {
    if (stored.isNullOrBlank()) return emptyList()
    return try {
        attachmentsJson
            .decodeFromString(attachmentsSerializer, stored)
            .map { ChatAttachment(it.id, it.name, it.type, it.size) }
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}

/** The old secure page's links no longer open anywhere: a take-over is done in the app's own browser. */
private const val OLD_SECURE_PAGE = "secure"
