package com.pambilabs.core.data.network

import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SseTest {
    private fun parse(text: String) = Buffer().writeUtf8(text).sseEvents().toList()

    @Test
    fun `events carry their id, type and data`() {
        val events = parse("id: 7\nevent: message\ndata: {\"text\":\"hi\"}\n\n")

        assertEquals(listOf(SseEvent("7", "message", "{\"text\":\"hi\"}")), events)
    }

    @Test
    fun `keep-alive comments and the connected line are skipped`() {
        assertEquals(emptyList<SseEvent>(), parse(": connected\n\n: ping\n\n"))
    }

    @Test
    fun `type defaults to message and resets between events`() {
        val events = parse("event: ack\ndata: a\n\ndata: b\n\n")

        assertEquals(listOf("ack", "message"), events.map { it.type })
    }

    @Test
    fun `multi-line data is joined with line feeds and non-ASCII survives`() {
        val events = parse("data: ₹299\ndata: नमस्ते\n\n")

        assertEquals("₹299\nनमस्ते", events.single().data)
    }

    @Test
    fun `an event cut off before its blank line is not delivered`() {
        assertEquals(emptyList<SseEvent>(), parse("id: 1\ndata: half"))
    }

    @Test
    fun `a field with no colon and unknown fields are tolerated`() {
        val events = parse("retry: 5000\nsomething\ndata\n\ndata: x\n\n")

        assertEquals(listOf(SseEvent(null, "message", ""), SseEvent(null, "message", "x")), events)
    }
}
