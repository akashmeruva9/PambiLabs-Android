package com.pambilabs.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.pambilabs.core.data.connections.ConnectionLinks
import com.pambilabs.core.data.connections.LinkResult

/** Something from outside the app that should open a screen: an App Link or a share. */
sealed interface AppLink {
    /** https://pambilabs.com/app/connections/... : open Connections; [result] is how a provider sign-in ended. */
    data class Connections(
        val result: LinkResult?,
    ) : AppLink

    /** Text shared to "Ask Pambi about this". */
    data class SharedText(
        val text: String,
    ) : AppLink

    /** A PDF or image shared to "Ask Pambi about this", as a content:// uri the app may read for now. */
    data class SharedFile(
        val uri: String,
    ) : AppLink

    /** A share the app cannot use (no text, or a type it doesn't take). */
    data object SharedUnsupported : AppLink

    companion object {
        /** The share target's activity-alias, so other share targets of the app are told apart. */
        private const val ASK_ALIAS = ".AskPambiShare"

        /** Reads what [intent] asks for; null for an ordinary launch. Never logs what was shared. */
        fun from(
            intent: Intent?,
            webHost: String,
        ): AppLink? {
            if (intent == null) return null
            return when (intent.action) {
                Intent.ACTION_VIEW -> fromView(intent.data, webHost)
                Intent.ACTION_SEND -> if (isAskTarget(intent)) fromShare(intent) else null
                else -> null
            }
        }

        private fun fromView(
            data: Uri?,
            webHost: String,
        ): AppLink? {
            if (data == null || data.scheme != "https" || !data.host.equals(webHost, ignoreCase = true)) return null
            val segments = data.pathSegments.orEmpty()
            if (segments.take(2) != listOf("app", "connections")) return null
            return Connections(
                ConnectionLinks.parse(segments, data.getQueryParameter("ok"), data.getQueryParameter("reason")),
            )
        }

        private fun isAskTarget(intent: Intent): Boolean =
            intent.component
                ?.className
                ?.endsWith(ASK_ALIAS) == true

        private fun fromShare(intent: Intent): AppLink {
            val type = intent.type.orEmpty()
            val stream =
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.uri
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            return when {
                type.startsWith("text/") && !text.isNullOrBlank() -> SharedText(text)

                stream != null && stream.scheme == "content" &&
                    !type.startsWith(
                        "text/",
                    )
                -> SharedFile(stream.toString())

                !text.isNullOrBlank() -> SharedText(text)

                else -> SharedUnsupported
            }
        }
    }
}
