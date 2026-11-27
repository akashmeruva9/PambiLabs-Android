package com.pambilabs.core.data.chat

import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskStatusValue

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
        link =
            linkUrl?.let { url ->
                MessageLink(
                    url = url,
                    label = linkLabel.orEmpty(),
                    kind =
                        when (linkKind) {
                            "app" -> LinkKind.MerchantApp
                            "secure" -> LinkKind.SecurePage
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
