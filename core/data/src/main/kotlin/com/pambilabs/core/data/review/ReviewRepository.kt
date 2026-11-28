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
    /** Set for a government portal's form: the app reads the acknowledgement number on the portal's own page. */
    val receipt: ReceiptPatterns? = null,
)

/** How a portal's confirmation page and acknowledgement number read, as the backend gives them. */
data class ReceiptPatterns(
    val reference: String,
    val confirmation: String,
) {
    private val referenceRegex: Regex? = runCatching { Regex(reference) }.getOrNull()
    private val confirmationRegex: Regex? =
        runCatching { Regex(confirmation, RegexOption.IGNORE_CASE) }.getOrNull()

    /**
     * The acknowledgement number on a page's text, or null. Only a page that reads like a confirmation counts, and the
     * number nearest those words wins, so an earlier complaint's number typed into the form is not taken for it. The
     * backend checks the number's shape again before it uses it.
     */
    fun find(text: String): String? {
        val refs = referenceRegex ?: return null
        val words = confirmationRegex?.find(text) ?: return null
        return refs
            .findAll(text)
            .minByOrNull { kotlin.math.abs(it.range.first - (words.range.last + 1)) }
            ?.value
            ?.takeIf { it.length <= MAX_REFERENCE }
    }

    private companion object {
        const val MAX_REFERENCE = 40
    }
}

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
                            receipt =
                                r.value.referencePattern?.let { ref ->
                                    r.value.receiptPattern?.let { ReceiptPatterns(ref, it) }
                                },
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

        /**
         * Tells the backend the user closed the page; Pambi then checks the site for the order itself. [reference] is a
         * government form's acknowledgement number the app read on the portal's page, if any. True when taken.
         */
        suspend fun close(
            taskId: String,
            reference: String? = null,
        ): Boolean = api.reviewed(taskId, "closed", reference) is ApiResult.Ok
    }
