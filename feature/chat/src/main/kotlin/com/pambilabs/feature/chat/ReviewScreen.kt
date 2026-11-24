package com.pambilabs.feature.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pambilabs.core.data.review.ReviewCookie
import com.pambilabs.core.data.review.ReviewPass
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The final page of a task in the app's own browser: check it, change anything, and pay or submit there. */
@Composable
fun ReviewRoute(
    onClose: () -> Unit,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == ReviewUiState.Finished) onClose() }
    SecureWindow()
    when (val s = state) {
        ReviewUiState.Loading, ReviewUiState.Finished -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }

        ReviewUiState.Closed -> {
            Message(stringResource(R.string.review_closed), onClose)
        }

        ReviewUiState.Offline -> {
            Message(stringResource(R.string.review_offline), viewModel::onRetry)
        }

        is ReviewUiState.Ready -> {
            ReviewBrowser(s, onDone = { viewModel.onFinish(true) }, onCancel = { viewModel.onFinish(false) })
        }
    }
}

@Composable
private fun Message(
    text: String,
    onAction: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.review_ok))
        }
    }
}

@Composable
private fun ReviewBrowser(
    state: ReviewUiState.Ready,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    // The address bar shows the page's real host, read from the browser, so the user always knows whose page it is.
    var host by remember { mutableStateOf(state.pass.host) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val secure = stringResource(R.string.review_secure)
                    Text("🔒", modifier = Modifier.semantics { contentDescription = secure })
                    Text(
                        host,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(
                    stringResource(R.string.review_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.failed) {
                    Text(stringResource(R.string.review_send_failed), color = MaterialTheme.colorScheme.error)
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !state.sending,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.review_cancel))
                    }
                    Button(onClick = onDone, enabled = !state.sending, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.review_done))
                    }
                }
            }
        }
        ReviewWebView(state.pass, onHost = { host = it }, modifier = Modifier.fillMaxSize())
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReviewWebView(
    pass: ReviewPass,
    onHost: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val webView =
        remember {
            WebView(context).apply {
                // Fill the space given. With the default wrap-content height a WebView reports a zero-height
                // viewport to the page (100vh = 0), and sites that lay out in a full-screen box render blank.
                layoutParams =
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true // merchant checkouts need it
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportMultipleWindows(false)
                val cookies = CookieManager.getInstance()
                cookies.setAcceptCookie(true)
                // Payment and bank (3-D Secure) pages run in frames from other sites.
                cookies.setAcceptThirdPartyCookies(this, true)
                pass.cookies.forEach { cookies.setCookie(cookieUrl(it), cookieHeader(it)) }
                restoreLocalStorage(this, pass.localStorage)
                webViewClient = ReviewClient(context, onHost)
                loadUrl(pass.url)
            }
        }
    DisposableEffect(webView) {
        onDispose {
            // The site's session never outlives the review on this phone.
            webView.stopLoading()
            webView.loadUrl("about:blank")
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
            webView.clearHistory()
            webView.destroy()
        }
    }
    AndroidView(factory = { webView }, modifier = modifier)
}

private class ReviewClient(
    private val context: Context,
    private val onHost: (String) -> Unit,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val uri = request.url
        return when (uri.scheme?.lowercase()) {
            "https" -> {
                false
            }

            in PAYMENT_SCHEMES -> {
                openPaymentApp(uri)
                true
            }

            "intent" -> {
                openIntentUri(view, uri.toString())
                true
            }

            else -> {
                true
            } // http, file, javascript and anything else are not opened
        }
    }

    override fun doUpdateVisitedHistory(
        view: WebView,
        url: String?,
        isReload: Boolean,
    ) {
        Uri.parse(url ?: return).host?.let(onHost)
    }

    /** A UPI or wallet link opens the user's own payment app, where they enter their PIN. */
    private fun openPaymentApp(uri: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // No app for it: the page usually offers another way (QR, card).
        }
    }

    private fun openIntentUri(
        view: WebView,
        raw: String,
    ) {
        val intent =
            try {
                Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
            } catch (e: java.net.URISyntaxException) {
                return
            }
        // Only a plain "view" of a link is allowed: no components, no selectors.
        intent.component = null
        intent.selector = null
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        val scheme = intent.data?.scheme?.lowercase()
        if (scheme in PAYMENT_SCHEMES || scheme == "https") {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // fall through to the page's own fallback
            }
        }
        intent.getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") }?.let(view::loadUrl)
    }
}

private val PAYMENT_SCHEMES = setOf("upi", "tez", "phonepe", "paytmmp", "gpay", "credpay", "bhim")

private fun cookieUrl(c: ReviewCookie): String = "https://" + c.domain.trimStart('.') + c.path.ifBlank { "/" }

private fun cookieHeader(c: ReviewCookie): String =
    buildString {
        append(c.name).append('=').append(c.value)
        append("; Domain=").append(c.domain)
        append("; Path=").append(c.path.ifBlank { "/" })
        append("; Expires=").append(HTTP_DATE.get()!!.format(Date(c.expiresEpochSeconds * MILLIS)))
        append("; Secure") // https only
        if (c.httpOnly) append("; HttpOnly")
        if (c.sameSite.isNotBlank()) append("; SameSite=").append(c.sameSite)
    }

private const val MILLIS = 1000L

private val HTTP_DATE =
    object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() =
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
                timeZone =
                    TimeZone.getTimeZone("GMT")
            }
    }

/** Puts the site's saved local storage back before its own scripts run, for its own origins only. */
private fun restoreLocalStorage(
    webView: WebView,
    storage: Map<String, Map<String, String>>,
) {
    if (storage.isEmpty() || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
    storage.forEach { (origin, items) ->
        if (!origin.startsWith("https://")) return@forEach
        val data = JSONObject(items).toString()
        val script =
            "(() => { const items = $data; try { for (const [k, v] of Object.entries(items)) " +
                "{ if (localStorage.getItem(k) === null) localStorage.setItem(k, v); } } catch (e) {} })();"
        WebViewCompat.addDocumentStartJavaScript(webView, script, setOf(origin))
    }
}

/**
 * No screenshots or screen recording while a checkout is open. Test (debuggable) builds allow them, so pages
 * can be captured while testing; release builds always block them.
 */
@Composable
private fun SecureWindow() {
    val context = LocalContext.current
    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) return
    val activity = context.findActivity()
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
