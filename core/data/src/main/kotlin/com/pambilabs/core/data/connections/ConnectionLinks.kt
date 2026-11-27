package com.pambilabs.core.data.connections

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** How a provider sign-in (Gmail) ended, as the backend reports it in the App Link it opens. */
enum class LinkOutcome { Connected, Denied, Expired, Failed }

data class LinkResult(
    /** The connection's site, like "gmail.com". */
    val site: String,
    val outcome: LinkOutcome,
)

/**
 * Hands the result of a provider sign-in from the App Link (https://pambilabs.com/app/connections/gmail?ok=1) to
 * the Connections screen. Holds at most one result until the screen has shown it.
 */
@Singleton
class ConnectionLinks
    @Inject
    constructor() {
        private val _result = MutableStateFlow<LinkResult?>(null)
        val result: StateFlow<LinkResult?> = _result.asStateFlow()

        fun post(result: LinkResult) {
            _result.value = result
        }

        /** The screen showed [result]; a newer one is kept. */
        fun consume(result: LinkResult) {
            _result.compareAndSet(result, null)
        }

        companion object {
            /** Providers the backend redirects for, by the last path segment of the App Link. */
            private val SITES = mapOf("gmail" to "gmail.com")

            /**
             * Reads `/app/connections/{provider}?ok=1` or `?ok=0&reason=denied|expired|failed`. Returns null for a
             * provider the app does not know (the link then just opens Connections).
             */
            fun parse(
                pathSegments: List<String>,
                ok: String?,
                reason: String?,
            ): LinkResult? {
                val provider = pathSegments.dropWhile { it != "connections" }.getOrNull(1) ?: return null
                val site = SITES[provider.lowercase()] ?: return null
                val outcome =
                    when {
                        ok == "1" -> LinkOutcome.Connected
                        reason == "denied" -> LinkOutcome.Denied
                        reason == "expired" -> LinkOutcome.Expired
                        else -> LinkOutcome.Failed
                    }
                return LinkResult(site, outcome)
            }
        }
    }
