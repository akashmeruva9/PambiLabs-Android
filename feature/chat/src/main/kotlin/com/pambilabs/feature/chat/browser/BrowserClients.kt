package com.pambilabs.feature.chat.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.net.toUri
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.pambilabs.feature.chat.R
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URISyntaxException

/** Sets a WebView up to behave like Chrome: same engine, with the features Chrome turns on for every page. */
@SuppressLint("SetJavaScriptEnabled")
internal fun WebView.setUpLikeChrome(textZoomPercent: Int) {
    // Fill the space given. With the default wrap-content height a WebView reports a zero-height viewport to the
    // page (100vh = 0), and sites that lay out in a full-screen box render blank.
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    with(settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        // Honour each page's viewport tag, and fit pages that have none, as Chrome does.
        useWideViewPort = true
        loadWithOverviewMode = true
        // Pinch to zoom, without the old on-screen zoom buttons.
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        // Payment and bank pages open windows; they are shown on top and closed when the page closes them.
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        setGeolocationEnabled(true)
        mediaPlaybackRequiresUserGesture = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        allowFileAccess = false
        allowContentAccess = false
        // Follow the phone's font size, like Chrome's text scaling.
        textZoom = textZoomPercent
    }
    // Lets checkout pages use Google Pay and other payment apps through the web Payment Request API.
    if (WebViewFeature.isFeatureSupported(WebViewFeature.PAYMENT_REQUEST)) {
        WebSettingsCompat.setPaymentRequestEnabled(settings, true)
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        // Payment and bank (3-D Secure) pages run in frames from other sites.
        setAcceptThirdPartyCookies(this@setUpLikeChrome, true)
    }
}

/** Destroys a WebView once, however many owners let go of it. */
internal fun WebView.release() {
    if (getTag(R.id.browser_released) == true) return
    setTag(R.id.browser_released, true)
    stopLoading()
    webChromeClient = null
    destroy()
}

internal val WebView.released: Boolean get() = getTag(R.id.browser_released) == true

/** Page navigation and loading, for the main page ([isPopup] false) or a window it opened. */
internal class PageClient(
    private val context: Context,
    private val state: BrowserState,
    private val isPopup: Boolean,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val url = request.url.toString()
        val action = linkAction(url)
        return when (action) {
            LinkAction.Load -> {
                false
            }

            LinkAction.Block -> {
                true
            }

            else -> {
                if (needsConfirmation(action, request.hasGesture())) {
                    state.show(PageDialog.OpenApp { yes -> if (yes) openOutside(context, view, url) })
                } else {
                    openOutside(context, view, url)
                }
                true
            }
        }
    }

    override fun onPageStarted(
        view: WebView,
        url: String?,
        favicon: Bitmap?,
    ) {
        if (isPopup) {
            state.popupHost = hostOf(url)
            return
        }
        state.error = null
        state.certificateProblem = false
        state.loading = true
        state.onUrl(url)
    }

    override fun onPageFinished(
        view: WebView,
        url: String?,
    ) {
        if (isPopup) return
        state.loading = false
        state.syncNavigation(view)
        readReceipt(view, url)
        fillIn(view, url)
    }

    /**
     * Take-over: puts back what Pambi typed on this page (a service number, say), since a form's unsent fields are not
     * part of the session. Only empty, visible text fields are filled; never a password field.
     */
    private fun fillIn(
        view: WebView,
        url: String?,
    ) {
        if (state.prefill.isEmpty() || pageOf(url) != state.prefillPage) return
        val fields = JSONArray()
        state.prefill.forEach { fields.put(JSONObject().put("s", it.selector).put("v", it.value)) }
        view.evaluateJavascript(PREFILL_JS.replace("__FIELDS__", fields.toString()), null)
    }

    /**
     * After a government form is submitted, the portal shows its acknowledgement number. It is read here, on the
     * phone, only on the portal's own pages, and only handed to Pambi when the user closes the page (it is checked
     * again there). No page text leaves the phone.
     */
    private fun readReceipt(
        view: WebView,
        url: String?,
    ) {
        val scan = state.receiptScan ?: return
        val host = hostOf(url).lowercase()
        val site = state.receiptHost
        if (host.isEmpty() || !(host == site || host.endsWith(".$site"))) return
        view.evaluateJavascript(PAGE_TEXT_JS) { result ->
            val text =
                runCatching { JSONTokener(result).nextValue() as? String }.getOrNull() ?: return@evaluateJavascript
            scan.find(text)?.let { state.seenReference = it }
        }
    }

    override fun doUpdateVisitedHistory(
        view: WebView,
        url: String?,
        isReload: Boolean,
    ) {
        if (isPopup) {
            state.popupHost = hostOf(url)
            return
        }
        state.onUrl(url)
        state.syncNavigation(view)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (isPopup || !request.isForMainFrame) return
        if (error.description?.contains("ERR_ABORTED") == true) return // a navigation the page itself replaced
        state.error = if (error.errorCode in OFFLINE_ERRORS) PageError.Offline else PageError.Failed
    }

    /** A bad certificate is never accepted, as in Chrome without the "proceed anyway" link. */
    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
        if (isPopup) return
        state.certificateProblem = true
        if (error.url == view.url || error.url == state.url) {
            state.error = PageError.Certificate
        }
    }

    /** The page's process died or was killed for memory: show an error instead of crashing the app. */
    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        if (isPopup) {
            state.closePopup()
        } else {
            (view.parent as? ViewGroup)?.removeView(view)
            view.release()
            state.error = PageError.Crashed
        }
        return true
    }

    private companion object {
        val OFFLINE_ERRORS = setOf(ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT)
    }
}

/** Progress, title, windows, dialogs, permissions, file pickers and full-screen video. */
internal class PageChromeClient(
    private val state: BrowserState,
    private val isPopup: Boolean,
    private val makePopup: (Message) -> Boolean,
) : WebChromeClient() {
    override fun onProgressChanged(
        view: WebView,
        newProgress: Int,
    ) {
        if (!isPopup) state.progress = newProgress
    }

    override fun onReceivedTitle(
        view: WebView,
        title: String?,
    ) {
        if (!isPopup) state.title = title.orEmpty()
    }

    /** A window the page opens is shown on top, if the user tapped for it; Chrome blocks the rest too. */
    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message,
    ): Boolean = !isPopup && isUserGesture && makePopup(resultMsg)

    override fun onCloseWindow(window: WebView) {
        if (window === state.popup) state.closePopup()
    }

    override fun onJsAlert(
        view: WebView,
        url: String?,
        message: String?,
        result: JsResult,
    ): Boolean {
        state.show(PageDialog.Alert(hostOf(url), message.orEmpty(), result))
        return true
    }

    override fun onJsConfirm(
        view: WebView,
        url: String?,
        message: String?,
        result: JsResult,
    ): Boolean {
        state.show(PageDialog.Confirm(hostOf(url), message.orEmpty(), result))
        return true
    }

    override fun onJsPrompt(
        view: WebView,
        url: String?,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult,
    ): Boolean {
        state.show(PageDialog.Prompt(hostOf(url), message.orEmpty(), defaultValue.orEmpty(), result))
        return true
    }

    override fun onJsBeforeUnload(
        view: WebView,
        url: String?,
        message: String?,
        result: JsResult,
    ): Boolean {
        state.show(PageDialog.Leave(result))
        return true
    }

    /** Asks the user (and Android, if needed), every time; nothing is remembered between pages. */
    override fun onGeolocationPermissionsShowPrompt(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) {
        state.show(
            PageDialog.Location(hostOf(origin)) { allow ->
                state.dismissDialog()
                if (!allow) {
                    callback.invoke(origin, false, false)
                } else {
                    state.permissionAsk =
                        PermissionAsk(LOCATION) { granted -> callback.invoke(origin, granted.values.any { it }, false) }
                }
            },
        )
    }

    override fun onGeolocationPermissionsHidePrompt() {
        if (state.dialog is PageDialog.Location) state.dismissDialog()
    }

    /** Camera and microphone, for video KYC and similar; anything else a page asks for is refused. */
    override fun onPermissionRequest(request: PermissionRequest) {
        val camera = PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources
        val microphone = PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources
        if (!camera && !microphone) {
            request.deny()
            return
        }
        state.show(
            PageDialog.Media(hostOf(request.origin.toString()), camera, microphone) { allow ->
                state.dismissDialog()
                if (!allow) {
                    request.deny()
                } else {
                    val wanted =
                        buildList {
                            if (camera) add(Manifest.permission.CAMERA)
                            if (microphone) add(Manifest.permission.RECORD_AUDIO)
                        }
                    state.permissionAsk =
                        PermissionAsk(wanted) { granted ->
                            val resources =
                                buildList {
                                    if (camera && granted[Manifest.permission.CAMERA] == true) {
                                        add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                                    }
                                    if (microphone && granted[Manifest.permission.RECORD_AUDIO] == true) {
                                        add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                    }
                                }
                            if (resources.isEmpty()) request.deny() else request.grant(resources.toTypedArray())
                        }
                }
            },
        )
    }

    override fun onPermissionRequestCanceled(request: PermissionRequest) {
        if (state.dialog is PageDialog.Media) state.dismissDialog()
    }

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ): Boolean {
        state.fileAsk?.callback?.onReceiveValue(null)
        state.fileAsk = FileAsk(fileChooserParams.createIntent(), filePathCallback)
        return true
    }

    override fun onShowCustomView(
        view: View,
        callback: CustomViewCallback,
    ) {
        state.fullscreen?.callback?.onCustomViewHidden()
        state.fullscreen = Fullscreen(view, callback)
    }

    override fun onHideCustomView() {
        state.fullscreen = null
    }

    private companion object {
        val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/**
 * Opens a link meant for another app, the way Chrome does: as a plain "view" of it, never a named component, with
 * the page's web fallback when no app can take it.
 */
internal fun openOutside(
    context: Context,
    view: WebView,
    url: String,
) {
    val intent =
        if (url.startsWith("intent:", ignoreCase = true)) {
            try {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } catch (e: URISyntaxException) {
                return
            }
        } else {
            Intent(Intent.ACTION_VIEW, url.toUri())
        }
    val fallback = intent.getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") }
    // A web link with no app named stays here, with the user's session.
    val data = intent.data
    if (intent.`package` == null && data != null && linkAction(data.toString()) == LinkAction.Load) {
        if (data.scheme.equals("https", ignoreCase = true)) view.loadUrl(data.toString())
        return
    }
    intent.component = null
    intent.selector = null
    intent.clipData = null
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        if (fallback != null) {
            view.loadUrl(fallback)
        } else {
            Toast.makeText(context, R.string.browser_no_app, Toast.LENGTH_SHORT).show()
        }
    } catch (e: SecurityException) {
        Toast.makeText(context, R.string.browser_no_app, Toast.LENGTH_SHORT).show()
    }
}

/** Saves a file the page offers (a ticket, an invoice) to Downloads, with the page's session for https links. */
internal fun download(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?,
) {
    val https = url.startsWith("https://", ignoreCase = true)
    if (!https && !url.startsWith("http://", ignoreCase = true)) {
        Toast.makeText(context, R.string.browser_download_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
    val request =
        DownloadManager.Request(url.toUri()).apply {
            setMimeType(mimeType)
            if (https) CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            userAgent?.let { addRequestHeader("User-Agent", it) }
            setTitle(name)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            } else {
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
            }
        }
    try {
        context.getSystemService(DownloadManager::class.java).enqueue(request)
        Toast.makeText(context, context.getString(R.string.browser_downloading, name), Toast.LENGTH_SHORT).show()
    } catch (e: IllegalArgumentException) {
        Toast.makeText(context, R.string.browser_download_failed, Toast.LENGTH_SHORT).show()
    } catch (e: IllegalStateException) {
        Toast.makeText(context, R.string.browser_download_failed, Toast.LENGTH_SHORT).show()
    }
}

/** The page's visible text, capped: enough for a confirmation box. */
private const val PAGE_TEXT_JS = "(function(){var b=document.body;return b?b.innerText.slice(0,20000):'';})()"

/** Fills each named field that is empty, the way typing would, so the page's own scripts see the value. */
private const val PREFILL_JS =
    "(() => { const fields = __FIELDS__; for (const f of fields) { try {" +
        " const e = document.querySelector(f.s); if (!e || e.value) continue;" +
        " const t = (e.getAttribute('type') || 'text').toLowerCase();" +
        " if (t === 'password' || t === 'hidden' || t === 'file') continue;" +
        " const proto = e instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype" +
        " : e instanceof HTMLSelectElement ? HTMLSelectElement.prototype : HTMLInputElement.prototype;" +
        " Object.getOwnPropertyDescriptor(proto, 'value').set.call(e, f.v);" +
        " e.dispatchEvent(new Event('input', { bubbles: true }));" +
        " e.dispatchEvent(new Event('change', { bubbles: true }));" +
        " } catch (err) {} } })();"
