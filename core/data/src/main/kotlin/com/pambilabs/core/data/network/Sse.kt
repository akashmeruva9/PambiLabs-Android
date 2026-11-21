package com.pambilabs.core.data.network

import okio.BufferedSource

/** One server-sent event. [type] is "message" when the stream names none. */
internal data class SseEvent(
    val id: String?,
    val type: String,
    val data: String,
) {
    companion object {
        /** Not from the server: emitted once when a stream connection is accepted. */
        const val OPEN = "open"
    }
}

/**
 * Reads events from a text/event-stream body, blocking while it waits. Comment lines (":" keep-alives) are
 * skipped, multi-line data is joined with line feeds, and an event with no data is not delivered.
 */
internal fun BufferedSource.sseEvents(): Sequence<SseEvent> =
    sequence {
        var id: String? = null
        var type = "message"
        val data = StringBuilder()
        var hasData = false
        while (true) {
            val line = readUtf8Line() ?: break
            if (line.isEmpty()) {
                if (hasData) yield(SseEvent(id, type, data.toString()))
                type = "message"
                data.clear()
                hasData = false
                continue
            }
            if (line.startsWith(":")) continue
            val colon = line.indexOf(':')
            val field = if (colon < 0) line else line.substring(0, colon)
            val value = if (colon < 0) "" else line.substring(colon + 1).removePrefix(" ")
            when (field) {
                "id" -> {
                    id = value
                }

                "event" -> {
                    type = value
                }

                "data" -> {
                    if (hasData) data.append('\n')
                    data.append(value)
                    hasData = true
                }
            }
        }
    }
