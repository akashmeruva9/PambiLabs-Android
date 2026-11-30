package com.pambilabs.feature.chat.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.pambilabs.core.data.review.Prefill
import com.pambilabs.core.data.review.ReceiptPatterns

/** Why the page cannot be shown. */
internal enum class PageError { Offline, Failed, Certificate, Crashed }

/** Something the page asks of the user, shown as a dialog. Each one is answered exactly once. */
internal sealed interface PageDialog {
    /** Answer "no" (or "OK" for an alert): used when the dialog is dismissed or replaced. */
    fun cancel()

    class Alert(
        val host: String,
        val message: String,
        val result: JsResult,
    ) : PageDialog {
        override fun cancel() = result.confirm()
    }

    class Confirm(
        val host: String,
        val message: String,
        val result: JsResult,
    ) : PageDialog {
        override fun cancel() = result.cancel()
    }

    class Prompt(
        val host: String,
        val message: String,
        val default: String,
        val result: JsPromptResult,
    ) : PageDialog {
        override fun cancel() = result.cancel()
    }

    /** The page asks before it is left ("onbeforeunload"). */
    class Leave(
        val result: JsResult,
    ) : PageDialog {
        override fun cancel() = result.cancel()
    }

    class Location(
        val host: String,
        val decide: (Boolean) -> Unit,
    ) : PageDialog {
        override fun cancel() = decide(false)
    }

    class Media(
        val host: String,
        val camera: Boolean,
        val microphone: Boolean,
        val decide: (Boolean) -> Unit,
    ) : PageDialog {
        override fun cancel() = decide(false)
    }

    /** The page tries to open another app without the user having tapped. */
    class OpenApp(
        val decide: (Boolean) -> Unit,
    ) : PageDialog {
        override fun cancel() = decide(false)
    }
}

/** Android permissions the page needs, asked for just in time; [onResult] gets what was granted. */
internal class PermissionAsk(
    val permissions: List<String>,
    val onResult: (Map<String, Boolean>) -> Unit,
)

/** A file picker the page opened; [callback] must always be answered, with null when nothing was picked. */
internal class FileAsk(
    val intent: Intent,
    val callback: ValueCallback<Array<Uri>>,
)

/** A video (or other element) the page shows full screen. */
internal class Fullscreen(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback,
)

/**
 * Everything the browser's own controls show: address, title, progress, back and forward, errors, and what the page
 * is asking for. It survives a screen rotation through [saver]; the page itself is restored from the WebView's state.
 */
@Stable
internal class BrowserState(
    url: String,
) {
    var url by mutableStateOf(url)
        private set
    var host by mutableStateOf(hostOf(url))
        private set
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(true)
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set
    var certificateProblem by mutableStateOf(false)
    var error by mutableStateOf<PageError?>(null)
    var dialog by mutableStateOf<PageDialog?>(null)
        private set
    var permissionAsk by mutableStateOf<PermissionAsk?>(null)
    var fileAsk by mutableStateOf<FileAsk?>(null)
    var fullscreen by mutableStateOf<Fullscreen?>(null)
    var popup by mutableStateOf<WebView?>(null)
        private set
    var popupHost by mutableStateOf("")

    /** Set for a government form: what its confirmation page and number look like. Not saved: the pass gives it. */
    var receiptScan: ReceiptPatterns? = null

    /** The portal's host the number may be read on: the review's own site. */
    var receiptHost: String = ""

    /** Take-over: fields Pambi typed, filled in again when [prefillPage] has loaded. Not saved: the pass gives it. */
    var prefill: List<Prefill> = emptyList()

    /** The page (scheme, host and path) the prefill belongs to. */
    var prefillPage: String = ""

    /** The acknowledgement number read on the portal's page after the user submitted, if any. */
    var seenReference by mutableStateOf<String?>(null)

    /** Bumped to replace a WebView whose page process died. */
    var generation by mutableIntStateOf(0)
        private set

    /** The live page; not state, the controls call into it. */
    var webView: WebView? = null

    /** Whether the review's cookies and storage were put in place; done once per review. */
    var seeded = false

    /** The page's state saved across a rotation, taken once by the next WebView. */
    private var savedPage: Bundle? = null

    /** True on https with no certificate problem: what the padlock shows. */
    val secure: Boolean get() = url.startsWith("https://", ignoreCase = true) && !certificateProblem

    fun onUrl(newUrl: String?) {
        if (newUrl.isNullOrBlank() || newUrl == "about:blank") return
        url = newUrl
        host = hostOf(newUrl)
    }

    fun syncNavigation(view: WebView) {
        canGoBack = view.canGoBack()
        canGoForward = view.canGoForward()
    }

    /** Shows [next], answering "no" to any dialog it replaces so the page is never left waiting. */
    fun show(next: PageDialog) {
        dialog?.cancel()
        dialog = next
    }

    fun dismissDialog() {
        dialog = null
    }

    fun openPopup(view: WebView) {
        closePopup()
        popup = view
        popupHost = ""
    }

    fun closePopup() {
        val view = popup ?: return
        popup = null
        (view.parent as? ViewGroup)?.removeView(view)
        view.release()
    }

    /** Starts over with a fresh WebView after the page process died. The page reloads from [url]. */
    fun restart() {
        error = null
        webView = null
        generation += 1
    }

    fun takeSavedPage(): Bundle? = savedPage.also { savedPage = null }

    /** Answers everything still open, so nothing in the page waits on a screen that is gone. */
    fun cancelAll() {
        dialog?.cancel()
        dialog = null
        fileAsk?.callback?.onReceiveValue(null)
        fileAsk = null
        permissionAsk = null
        fullscreen?.callback?.onCustomViewHidden()
        fullscreen = null
        closePopup()
    }

    companion object {
        val saver: Saver<BrowserState, Bundle> =
            Saver(
                save = { s ->
                    Bundle().apply {
                        putString(KEY_URL, s.url)
                        putBoolean(KEY_SEEDED, s.seeded)
                        s.webView?.let { view -> putBundle(KEY_PAGE, Bundle().also { view.saveState(it) }) }
                    }
                },
                restore = { b ->
                    BrowserState(b.getString(KEY_URL).orEmpty()).apply {
                        seeded = b.getBoolean(KEY_SEEDED)
                        savedPage = b.getBundle(KEY_PAGE)
                    }
                },
            )

        private const val KEY_URL = "url"
        private const val KEY_SEEDED = "seeded"
        private const val KEY_PAGE = "page"
    }
}

internal fun hostOf(url: String?): String = url?.let { it.toUri().host }.orEmpty()

/** A page's address without its query and fragment, as the backend keys what it typed there. */
internal fun pageOf(url: String?): String {
    val uri = url?.toUri() ?: return ""
    if (uri.scheme.isNullOrEmpty() || uri.host.isNullOrEmpty()) return ""
    val port = if (uri.port != -1) ":${uri.port}" else ""
    return "${uri.scheme}://${uri.host}$port${uri.path?.ifEmpty { "/" } ?: "/"}"
}
