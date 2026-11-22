package com.pambilabs.feature.chat

import com.pambilabs.core.data.chat.ChatSummary
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How long ago a chat was last used, by calendar day, as the history groups them. */
enum class Recency { Today, Yesterday, Last7Days, Older }

data class ChatGroup(
    val recency: Recency,
    /** The most recently used first. */
    val chats: List<ChatSummary>,
)

private const val LAST_WEEK_DAYS = 7L

/**
 * Splits chats (newest first) into Today, Yesterday, the previous seven days and older, by the user's own calendar
 * days, leaving out any group with nothing in it.
 */
internal fun groupByRecency(
    chats: List<ChatSummary>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<ChatGroup> {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return chats
        .groupBy { chat ->
            val day = Instant.ofEpochMilli(chat.updatedAtMillis).atZone(zone).toLocalDate()
            when (ChronoUnit.DAYS.between(day, today)) {
                // A clock that ran backwards still counts as today.
                in Long.MIN_VALUE..0L -> Recency.Today

                1L -> Recency.Yesterday

                in 2L..LAST_WEEK_DAYS -> Recency.Last7Days

                else -> Recency.Older
            }
        }.entries
        .sortedBy { it.key.ordinal }
        .map { ChatGroup(it.key, it.value) }
}
