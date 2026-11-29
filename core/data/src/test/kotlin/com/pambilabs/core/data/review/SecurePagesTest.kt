package com.pambilabs.core.data.review

import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.LiveViewDto
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SecurePagesTest {
    private val api = FakeApi()

    private fun pages(debug: Boolean) =
        SecurePages(api, AppConfig("https://api.example.test", "https://example.test", "h@example.test", "1", debug))

    @Test
    fun `an https secure page opens and stays on its own origin`() {
        val link = pages(debug = false).link("https://api.pambilabs.com/s/tok-1")!!

        assertEquals("https://api.pambilabs.com:443", link.origin)
        assertTrue(link.allows("https://api.pambilabs.com/s/"))
        assertTrue(link.allows("https://api.pambilabs.com/s/api/state"))
        assertFalse(link.allows("https://evil.example/s/"))
        assertFalse(link.allows("http://api.pambilabs.com/s/"))
        assertFalse(link.allows("https://api.pambilabs.com:8443/s/"))
        assertFalse(link.allows("intent://x#Intent;end"))
    }

    @Test
    fun `local http is allowed only in debug builds and only for this computer`() {
        assertNotNull(pages(debug = true).link("http://localhost:8080/s/tok-1"))
        assertNotNull(pages(debug = true).link("http://127.0.0.1:8080/s/tok-1"))
        assertNull(pages(debug = false).link("http://localhost:8080/s/tok-1"))
        assertNull(pages(debug = true).link("http://example.com/s/tok-1"))
        assertNull(pages(debug = true).link("http://10.0.0.5:8080/s/tok-1"))
    }

    @Test
    fun `only paths under s are secure pages, without credentials in the url`() {
        val pages = pages(debug = false)
        assertNull(pages.link("https://api.pambilabs.com/v1/tasks"))
        assertNull(pages.link("https://user:pw@api.pambilabs.com/s/tok"))
        assertNull(pages.link("javascript:alert(1)"))
        assertNull(pages.link("not a url"))
    }

    @Test
    fun `the token never appears in the link's text`() {
        val link = pages(debug = true).link("http://localhost:8080/s/secret-token")!!
        assertFalse("secret-token" in link.toString())
    }

    @Test
    fun `a live view gives a fresh link, or says it is unavailable`() =
        runBlocking {
            val pages = pages(debug = true)
            api.live = ApiResult.Ok(LiveViewDto("http://localhost:8080/s/tok-1", 600))
            val ready = assertInstanceOf(LiveViewResult.Ready::class.java, pages.live("task-1"))
            assertEquals("http://localhost:8080/s/tok-1", ready.link.url)

            api.live = ApiResult.Failure(409, null)
            assertEquals(LiveViewResult.Unavailable, pages.live("task-1"))
            api.live = ApiResult.Failure(503, null)
            assertEquals(LiveViewResult.Unavailable, pages.live("task-1"))
            api.live = ApiResult.Offline
            assertEquals(LiveViewResult.Offline, pages.live("task-1"))
            // A link the app may not open (plain http to another host) is never handed on.
            api.live = ApiResult.Ok(LiveViewDto("http://example.com/s/tok", 600))
            assertEquals(LiveViewResult.Unavailable, pages.live("task-1"))
            assertEquals(5, api.calls.count { it == "live:task-1" })
        }
}
