package com.pambilabs.feature.chat.browser

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pambilabs.core.data.review.ReviewCookie
import com.pambilabs.core.data.review.ReviewPass
import com.pambilabs.feature.chat.R
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** The browser state for a review, kept across a screen rotation. */
@Composable
internal fun rememberBrowserState(pass: ReviewPass): BrowserState =
    rememberSaveable(saver = BrowserState.saver) { BrowserState(pass.url) }.also {
        it.receiptScan = pass.receipt
        it.receiptHost = pass.host.lowercase()
        it.prefill = pass.prefill
        it.prefillPage = pageOf(pass.url)
    }

/**
 * The merchant's page in Chrome's engine, with what Chrome adds around a page: windows the page opens, its dialogs,
 * location, camera and microphone prompts, file uploads, downloads, full-screen video, back navigation and recovery
 * when the page's process dies. The review's session (cookies and storage) is put in place before the first load and
 * wiped when the review ends.
 */
@Composable
internal fun BrowserPage(
    pass: ReviewPass,
    state: BrowserState,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val textZoom = (LocalDensity.current.fontScale * PERCENT).roundToInt()
    WipeSessionWhenDone(state)
    BackHandler {
        val popup = state.popup
        val page = state.webView
        when {
            state.fullscreen != null -> state.fullscreen?.callback?.onCustomViewHidden()
            popup != null -> if (popup.canGoBack()) popup.goBack() else state.closePopup()
            page != null && page.canGoBack() -> page.goBack()
            else -> onLeave()
        }
    }
    Box(modifier) {
        key(state.generation) {
            val webView =
                remember {
                    WebView(context).apply {
                        setUpLikeChrome(textZoom)
                        webViewClient = PageClient(context, state, isPopup = false)
                        webChromeClient =
                            PageChromeClient(state, isPopup = false) { msg -> openPopup(context, state, textZoom, msg) }
                        setDownloadListener {
                            url,
                            ua,
                            disposition,
                            mime,
                            _,
                            ->
                            download(context, url, ua, disposition, mime)
                        }
                        state.webView = this
                        start(this, pass, state)
                    }
                }
            DisposableEffect(webView) {
                onDispose {
                    if (state.webView === webView) state.webView = null
                    webView.release()
                }
            }
            if (!webView.released) AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        }
        state.error?.let { ErrorPanel(it, state) }
        state.popup?.let { Popup(it, state) }
        state.fullscreen?.let { fs ->
            AndroidView(factory = { fs.view }, modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }
    PageDialogs(state)
    PermissionAsks(state)
    FilePicker(state)
}

/** Loads the page: the saved page after a rotation, the review's own page the first time, else the last address. */
private fun start(
    webView: WebView,
    pass: ReviewPass,
    state: BrowserState,
) {
    val saved = state.takeSavedPage()
    if (saved != null && webView.restoreState(saved) != null) return
    if (state.seeded) {
        webView.loadUrl(state.url)
        return
    }
    state.seeded = true
    val cookies = CookieManager.getInstance()
    // Start from an empty jar, so nothing from an earlier review is mixed in.
    cookies.removeAllCookies {
        WebStorage.getInstance().deleteAllData()
        restoreLocalStorage(webView, pass.localStorage)
        setCookies(pass.cookies) { if (!webView.released) webView.loadUrl(pass.url) }
    }
}

private fun openPopup(
    context: Context,
    state: BrowserState,
    textZoom: Int,
    msg: Message,
): Boolean {
    val transport = msg.obj as? WebView.WebViewTransport ?: return false
    val child =
        WebView(context).apply {
            setUpLikeChrome(textZoom)
            webViewClient = PageClient(context, state, isPopup = true)
            webChromeClient = PageChromeClient(state, isPopup = true) { false }
            setDownloadListener { url, ua, disposition, mime, _ -> download(context, url, ua, disposition, mime) }
        }
    state.openPopup(child)
    transport.webView = child
    msg.sendToTarget()
    return true
}

/** The review's session never outlives the review on this phone; a rotation is not the end of it. */
@Composable
private fun WipeSessionWhenDone(state: BrowserState) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(Unit) {
        onDispose {
            state.cancelAll()
            if (activity?.isChangingConfigurations != true) {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
    }
}

@Composable
private fun Popup(
    popup: WebView,
    state: BrowserState,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    state.popupHost,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                val close = stringResource(R.string.browser_popup_close)
                TextButton(
                    onClick = state::closePopup,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = close },
                ) { Text("✕") }
            }
        }
        AndroidView(factory = { popup }, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun ErrorPanel(
    error: PageError,
    state: BrowserState,
) {
    val text =
        when (error) {
            PageError.Offline -> R.string.browser_error_offline
            PageError.Failed -> R.string.browser_error_failed
            PageError.Certificate -> R.string.browser_error_certificate
            PageError.Crashed -> R.string.browser_error_crashed
        }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (error != PageError.Certificate) {
            Button(
                onClick = {
                    if (error == PageError.Crashed) {
                        state.restart()
                    } else {
                        state.error = null
                        state.webView?.reload()
                    }
                },
                modifier = Modifier.padding(top = 16.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.browser_retry)) }
        }
    }
}

@Composable
private fun PageDialogs(state: BrowserState) {
    val dialog = state.dialog ?: return
    val answer: (() -> Unit) -> Unit = { action ->
        state.dismissDialog()
        action()
    }
    when (dialog) {
        is PageDialog.Alert -> {
            Ask(
                title = stringResource(R.string.browser_says, dialog.host),
                body = dialog.message,
                yes = stringResource(R.string.browser_ok),
                onYes = { answer { dialog.result.confirm() } },
                no = null,
                onNo = { answer { dialog.result.confirm() } },
            )
        }

        is PageDialog.Confirm -> {
            Ask(
                title = stringResource(R.string.browser_says, dialog.host),
                body = dialog.message,
                yes = stringResource(R.string.browser_ok),
                onYes = { answer { dialog.result.confirm() } },
                no = stringResource(R.string.browser_cancel),
                onNo = { answer { dialog.result.cancel() } },
            )
        }

        is PageDialog.Prompt -> {
            PromptDialog(dialog, onDone = { text ->
                answer {
                    if (text ==
                        null
                    ) {
                        dialog.result.cancel()
                    } else {
                        dialog.result.confirm(text)
                    }
                }
            })
        }

        is PageDialog.Leave -> {
            Ask(
                title = stringResource(R.string.browser_leave_title),
                body = stringResource(R.string.browser_leave_body),
                yes = stringResource(R.string.browser_leave),
                onYes = { answer { dialog.result.confirm() } },
                no = stringResource(R.string.browser_stay),
                onNo = { answer { dialog.result.cancel() } },
            )
        }

        is PageDialog.Location -> {
            Ask(
                title = stringResource(R.string.browser_location_title, dialog.host),
                body = null,
                yes = stringResource(R.string.browser_allow),
                onYes = { dialog.decide(true) },
                no = stringResource(R.string.browser_block),
                onNo = { dialog.decide(false) },
            )
        }

        is PageDialog.Media -> {
            val title =
                when {
                    dialog.camera && dialog.microphone -> R.string.browser_camera_mic_title
                    dialog.camera -> R.string.browser_camera_title
                    else -> R.string.browser_mic_title
                }
            Ask(
                title = stringResource(title, dialog.host),
                body = null,
                yes = stringResource(R.string.browser_allow),
                onYes = { dialog.decide(true) },
                no = stringResource(R.string.browser_block),
                onNo = { dialog.decide(false) },
            )
        }

        is PageDialog.OpenApp -> {
            Ask(
                title = stringResource(R.string.browser_open_app_title),
                body = stringResource(R.string.browser_open_app_body),
                yes = stringResource(R.string.browser_open),
                onYes = { answer { dialog.decide(true) } },
                no = stringResource(R.string.browser_cancel),
                onNo = { answer { dialog.decide(false) } },
            )
        }
    }
}

@Composable
private fun Ask(
    title: String,
    body: String?,
    yes: String,
    onYes: () -> Unit,
    no: String?,
    onNo: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title) },
        text = body?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onYes, modifier = Modifier.heightIn(min = 48.dp)) { Text(yes) } },
        dismissButton =
            no?.let {
                {
                    TextButton(
                        onClick = onNo,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(it) }
                }
            },
    )
}

@Composable
private fun PromptDialog(
    dialog: PageDialog.Prompt,
    onDone: (String?) -> Unit,
) {
    var text by remember(dialog) { mutableStateOf(dialog.default) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(stringResource(R.string.browser_says, dialog.host)) },
        text = {
            Column {
                if (dialog.message.isNotBlank()) Text(dialog.message)
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(text) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.browser_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDone(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.browser_cancel))
            }
        },
    )
}

/** Asks Android for the permissions a page needs, only after the user allowed it in the page's own prompt. */
@Composable
private fun PermissionAsks(state: BrowserState) {
    val ask = state.permissionAsk
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            val current = state.permissionAsk
            state.permissionAsk = null
            current?.onResult?.invoke(granted)
        }
    LaunchedEffect(ask) { ask?.let { launcher.launch(it.permissions.toTypedArray()) } }
}

@Composable
private fun FilePicker(state: BrowserState) {
    val ask = state.fileAsk
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val current = state.fileAsk
            state.fileAsk = null
            current?.callback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data),
            )
        }
    LaunchedEffect(ask) {
        val current = ask ?: return@LaunchedEffect
        try {
            launcher.launch(current.intent)
        } catch (e: ActivityNotFoundException) {
            state.fileAsk = null
            current.callback.onReceiveValue(null)
        }
    }
}

/** Sets each cookie, then runs [then] once all are stored. */
private fun setCookies(
    cookies: List<ReviewCookie>,
    then: () -> Unit,
) {
    val manager = CookieManager.getInstance()
    if (cookies.isEmpty()) {
        then()
        return
    }
    var left = cookies.size
    cookies.forEach { c ->
        manager.setCookie(cookieUrl(c), cookieHeader(c)) {
            left -= 1
            if (left == 0) {
                manager.flush()
                then()
            }
        }
    }
}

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

internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private const val PERCENT = 100f
private const val MILLIS = 1000L

// !! is safe: initialValue never returns null.
private val HTTP_DATE =
    object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() =
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
                timeZone =
                    TimeZone.getTimeZone("GMT")
            }
    }
