package com.pambilabs.core.data.review

import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Our backend's secure page (`<public base>/s/<token>`): the task's browser, shown live, where the user takes over
 * (types a password or code) or just watches. It opens only in the app's own browser and stays on [origin].
 *
 * The token is in [url], so it is never logged: [toString] leaves it out, and the link is kept in memory only.
 */
class SecureLink internal constructor(
    val url: String,
    /** "scheme://host:port": the only place the page may go. */
    val origin: String,
) {
    /** Whether [other] is on this page's own origin; anything else is never loaded. */
    fun allows(other: String): Boolean = other.toHttpUrlOrNull()?.let(::originOf) == origin

    override fun equals(other: Any?): Boolean = other is SecureLink && other.url == url

    override fun hashCode(): Int = url.hashCode()

    override fun toString(): String = "SecureLink(origin=$origin)"
}

sealed interface LiveViewResult {
    class Ready(
        val link: SecureLink,
    ) : LiveViewResult

    /** No such task, it is not running, its browser is closed, or live view is off. */
    data object Unavailable : LiveViewResult

    data object Offline : LiveViewResult
}

/** Checks secure-page links and asks the backend for a live view of a running task. Nothing is stored. */
@Singleton
class SecurePages
    @Inject
    internal constructor(
        private val api: PambiApi,
        private val config: AppConfig,
    ) {
        /** [url] as a secure page the app may open, or null when it is not one (wrong scheme, host or path). */
        fun link(url: String): SecureLink? = secureLink(url, config.allowLocalHttp)

        /** A fresh, single-use link to watch [taskId]'s browser. Mint one per tap; never reuse it. */
        suspend fun live(taskId: String): LiveViewResult =
            when (val r = api.liveView(taskId)) {
                is ApiResult.Ok -> link(r.value.url)?.let { LiveViewResult.Ready(it) } ?: LiveViewResult.Unavailable
                ApiResult.Offline -> LiveViewResult.Offline
                is ApiResult.Failure, ApiResult.SignedOut -> LiveViewResult.Unavailable
            }
    }

private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1")

/**
 * A secure page is https on any host, at a path under /s/. Plain http is allowed only for localhost or 127.0.0.1 and
 * only when [allowLocalHttp] (debug builds). No user name or password in the URL.
 */
internal fun secureLink(
    url: String,
    allowLocalHttp: Boolean,
): SecureLink? {
    val parsed = url.trim().toHttpUrlOrNull() ?: return null
    val schemeOk = parsed.isHttps || (allowLocalHttp && parsed.host in LOCAL_HOSTS)
    val clean = parsed.username.isEmpty() && parsed.password.isEmpty()
    if (!schemeOk || !clean || !parsed.encodedPath.startsWith("/s/")) return null
    return SecureLink(parsed.toString(), originOf(parsed))
}

private fun originOf(url: HttpUrl): String = "${url.scheme}://${url.host}:${url.port}"
