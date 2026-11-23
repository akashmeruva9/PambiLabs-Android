package com.pambilabs.core.data.review

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import javax.inject.Inject
import javax.inject.Singleton

/** One cookie of the site's session, to set in the review browser for a few minutes only. */
data class ReviewCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val sameSite: String,
    val expiresEpochSeconds: Long,
)

/** Everything the review browser needs to show the page as Pambi left it. Kept in memory only. */
data class ReviewPass(
    val url: String,
    val host: String,
    val cookies: List<ReviewCookie>,
    /** origin -> key -> value, restored before the site's own scripts run. */
    val localStorage: Map<String, Map<String, String>>,
)

sealed interface ReviewOpen {
    data class Ready(
        val pass: ReviewPass,
    ) : ReviewOpen

    /** The task is no longer waiting for review (finished, cancelled or timed out). */
    data object Closed : ReviewOpen

    data object Offline : ReviewOpen
}

/** Opens a task's final page for review in the app, and reports when the user is done. Nothing is stored. */
@Singleton
class ReviewRepository
    @Inject
    internal constructor(
        private val api: PambiApi,
    ) {
        suspend fun open(taskId: String): ReviewOpen =
            when (val r = api.reviewSession(taskId)) {
                is ApiResult.Ok -> {
                    ReviewOpen.Ready(
                        ReviewPass(
                            url = r.value.url,
                            host = r.value.host,
                            cookies =
                                r.value.cookies.map {
                                    ReviewCookie(
                                        it.name,
                                        it.value,
                                        it.domain,
                                        it.path,
                                        it.secure,
                                        it.httpOnly,
                                        it.sameSite,
                                        it.expires.toLong(),
                                    )
                                },
                            localStorage = r.value.localStorage,
                        ),
                    )
                }

                is ApiResult.Failure, ApiResult.SignedOut -> {
                    ReviewOpen.Closed
                }

                ApiResult.Offline -> {
                    ReviewOpen.Offline
                }
            }

        /** True when the backend took the answer. */
        suspend fun finish(
            taskId: String,
            done: Boolean,
        ): Boolean = api.reviewed(taskId, if (done) "done" else "cancelled") is ApiResult.Ok
    }
