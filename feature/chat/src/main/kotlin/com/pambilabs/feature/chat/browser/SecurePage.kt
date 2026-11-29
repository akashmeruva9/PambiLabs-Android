package com.pambilabs.feature.chat.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.pambilabs.core.data.review.SecureLink
import com.pambilabs.feature.chat.R
import kotlin.math.roundToInt

/**
 * Our backend's secure page, full screen inside the app: the task's browser, live. The user takes over there (types a
 * password or a code), or just watches. It never opens in another browser or app, and it never leaves the secure
 * page's own origin. Nothing about it is logged: the link carries a token, and what is typed may be a password.
 */
@Composable
internal fun SecurePageDialog(
    link: SecureLink,
    title: String,
    onClose: () -> Unit,
) {
    val debuggable = LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    Dialog(
        onDismissRequest = onClose,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
                // No screenshots or screen recording of a page where a password may be typed; test builds allow it.
                securePolicy = if (debuggable) SecureFlagPolicy.Inherit else SecureFlagPolicy.SecureOn,
            ),
    ) {
        Surface(Modifier.fillMaxSize()) {
            SecurePage(link, title, onClose)
        }
    }
}

@Composable
private fun SecurePage(
    link: SecureLink,
    title: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val textZoom = (LocalDensity.current.fontScale * PERCENT).roundToInt()
    var progress by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val webView =
        remember(link) {
            secureWebView(
                context = context,
                link = link,
                textZoom = textZoom,
                onProgress = { progress = it },
                onFailed = { failed = true },
            )
        }
    DisposableEffect(webView) {
        webView.loadUrl(link.url)
        onDispose {
            webView.stopLoading()
            webView.destroy()
            forgetSession(link)
        }
    }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Surface(tonalElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val close = stringResource(R.string.browser_close)
                TextButton(
                    onClick = onClose,
                    contentPadding = PaddingValues(0.dp),
                    modifier =
                        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics {
                            contentDescription =
                                close
                        },
                ) { Text("✕", style = MaterialTheme.typography.titleMedium) }
                val lock = stringResource(R.string.review_secure)
                Text(
                    "🔒",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { contentDescription = lock },
                )
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (progress in 1 until PERCENT) {
                LinearProgressIndicator(progress = { progress / PERCENT.toFloat() }, modifier = Modifier.fillMaxSize())
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            if (failed) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.secure_page_failed),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = onClose, modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.browser_close))
                    }
                }
            }
        }
    }
}

/**
 * A WebView that can show only [link]'s origin: JavaScript and cookies on (the page polls and posts with its session
 * cookie), and nothing else: no other hosts, no popups, no files, no downloads, no other apps.
 */
@SuppressLint("SetJavaScriptEnabled")
private fun secureWebView(
    context: Context,
    link: SecureLink,
    textZoom: Int,
    onProgress: (Int) -> Unit,
    onFailed: () -> Unit,
): WebView =
    WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
            this.textZoom = textZoom
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(
                    view: WebView,
                    newProgress: Int,
                ) = onProgress(newProgress)
            }
        webViewClient = SecurePageClient(link, onFailed)
    }

private class SecurePageClient(
    private val link: SecureLink,
    private val onFailed: () -> Unit,
) : WebViewClient() {
    /** Every navigation, the 303 redirect included, stays on the page's own origin; anything else is dropped. */
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = !link.allows(request.url.toString())

    /** The page's own scripts and calls only: nothing is fetched from another origin. */
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? =
        if (link.allows(request.url.toString())) {
            null
        } else {
            WebResourceResponse("text/plain", "utf-8", FORBIDDEN, "Forbidden", null, null)
        }

    override fun onPageStarted(
        view: WebView,
        url: String?,
        favicon: Bitmap?,
    ) {
        // A page that somehow ended up elsewhere is stopped at once.
        if (url != null && !link.allows(url)) view.stopLoading()
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) onFailed()
    }

    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        // Never past a bad certificate.
        handler.cancel()
        onFailed()
    }
}

/** The secure page's session cookie does not outlive the screen; the link was single-use anyway. */
private fun forgetSession(link: SecureLink) {
    val cookies = CookieManager.getInstance()
    val page = link.origin + SECURE_PATH
    cookies
        .getCookie(page)
        ?.split(';')
        ?.map { it.substringBefore('=').trim() }
        ?.filter { it.isNotEmpty() }
        ?.forEach { name -> cookies.setCookie(page, "$name=; Max-Age=0; Path=/s") }
    cookies.flush()
}

private const val PERCENT = 100
private const val SECURE_PATH = "/s/"
private const val FORBIDDEN = 403
