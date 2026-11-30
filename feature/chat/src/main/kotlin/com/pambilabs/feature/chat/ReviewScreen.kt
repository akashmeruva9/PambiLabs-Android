package com.pambilabs.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.review.HandBack
import com.pambilabs.feature.chat.browser.BrowserPage
import com.pambilabs.feature.chat.browser.BrowserState
import com.pambilabs.feature.chat.browser.findActivity
import com.pambilabs.feature.chat.browser.rememberBrowserState
import org.json.JSONObject
import org.json.JSONTokener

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
            Message(
                stringResource(if (viewModel.takeover) R.string.takeover_closed else R.string.review_closed),
                onClose,
            )
        }

        ReviewUiState.Offline -> {
            Message(stringResource(R.string.review_offline), viewModel::onRetry)
        }

        is ReviewUiState.Ready -> {
            if (viewModel.takeover) {
                // Done hands the page back and Pambi carries on; ✕ (Cancel) just closes, and the task keeps waiting
                // for the chat's button to open it again.
                ReviewBrowser(s, onClose = { onClose() }, onDone = viewModel::onDone)
            } else {
                // Closing is the only way out: Pambi then checks the site for the order and reports in the chat.
                // If Pambi can't be reached, a second tap closes anyway; the task keeps waiting and can be reopened.
                ReviewBrowser(s, onClose = { seen -> if (s.failed) onClose() else viewModel.onClose(seen) })
            }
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

/**
 * A browser like Chrome: one slim bar on top (close, padlock and site, reload, menu), a loading line, and the page
 * filling the rest of the screen. The user pays on the page and closes it; Pambi does the rest.
 */
@Composable
private fun ReviewBrowser(
    state: ReviewUiState.Ready,
    onClose: (seenReference: String?) -> Unit,
    onDone: ((HandBack) -> Unit)? = null,
) {
    val browser = rememberBrowserState(state.pass)
    val close = { onClose(browser.seenReference) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        AddressBar(browser, state, close, showSendFailed = onDone == null)
        if (onDone != null) {
            TakeoverBanner(state, onCancel = { onClose(null) }) { collectHandBack(browser, state.pass.url, onDone) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (browser.loading) {
                LinearProgressIndicator(progress = { browser.progress / FULL }, modifier = Modifier.fillMaxSize())
            }
        }
        BrowserPage(state.pass, browser, onLeave = close, modifier = Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun AddressBar(
    browser: BrowserState,
    state: ReviewUiState.Ready,
    onClose: () -> Unit,
    showSendFailed: Boolean = true,
) {
    Surface(tonalElevation = 2.dp) {
        Column {
            Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconText("✕", stringResource(R.string.browser_close), onClose)
                val lock = stringResource(if (browser.secure) R.string.review_secure else R.string.browser_not_secure)
                Text(
                    if (browser.secure) "🔒" else "⚠",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { contentDescription = lock },
                )
                Text(
                    browser.host,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                if (browser.loading) {
                    IconText("✕", stringResource(R.string.browser_stop)) { browser.webView?.stopLoading() }
                } else {
                    IconText("⟳", stringResource(R.string.browser_reload)) { browser.webView?.reload() }
                }
                BrowserMenu(browser)
            }
            if (state.failed && showSendFailed) {
                Text(
                    stringResource(R.string.review_send_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                )
            }
        }
    }
}

/**
 * Take-over: what Pambi needs the user to do on this page (its own words, marked as Pambi's), with Done to hand the page
 * back and Cancel to leave it for later.
 */
@Composable
private fun TakeoverBanner(
    state: ReviewUiState.Ready,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                stringResource(R.string.takeover_from_pambi, state.pass.instruction.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (state.failed) {
                Text(
                    stringResource(R.string.takeover_send_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.takeover_cancel))
                }
                Button(onClick = onDone, enabled = !state.sending, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (state.sending) {
                        CircularProgressIndicator(Modifier.height(18.dp).widthIn(max = 18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.takeover_done))
                    }
                }
            }
        }
    }
}

/**
 * Reads what the page holds now, on the phone: its address, its cookies (name and value, which is all the phone's
 * browser gives) and its origin's local storage. Nothing is logged or kept; it goes straight to the backend.
 */
private fun collectHandBack(
    browser: BrowserState,
    fallbackUrl: String,
    then: (HandBack) -> Unit,
) {
    val view = browser.webView
    val url = (view?.url ?: browser.url).takeIf { it.startsWith("https://") } ?: fallbackUrl
    val cookies =
        CookieManager
            .getInstance()
            .getCookie(url)
            .orEmpty()
            .split(';')
            .mapNotNull { part ->
                val at = part.indexOf('=')
                if (at <= 0) return@mapNotNull null
                val name = part.substring(0, at).trim()
                val value = part.substring(at + 1).trim()
                (name to value).takeIf { COOKIE_NAME.matches(name) && value.length <= MAX_COOKIE_VALUE }
            }.take(MAX_COOKIES)
    val origin = url.toUri().let { u -> "${u.scheme}://${u.host}" + if (u.port != -1) ":${u.port}" else "" }
    if (view == null) {
        then(HandBack(url, cookies, emptyMap()))
        return
    }
    view.evaluateJavascript(STORAGE_JS) { result ->
        val items = mutableMapOf<String, String>()
        runCatching {
            val obj = JSONObject(JSONTokener(result).nextValue() as? String ?: "{}")
            obj
                .keys()
                .asSequence()
                .take(MAX_STORAGE_ITEMS)
                .forEach { k -> items[k] = obj.optString(k) }
        }
        val sameOrigin = view.url?.startsWith("$origin/") == true || view.url == origin
        then(HandBack(url, cookies, if (sameOrigin && items.isNotEmpty()) mapOf(origin to items) else emptyMap()))
    }
}

private const val STORAGE_JS =
    "(() => { try { return JSON.stringify(Object.assign({}, localStorage)); } catch (e) { return '{}'; } })()"
private val COOKIE_NAME = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]{1,256}$")
private const val MAX_COOKIE_VALUE = 4096
private const val MAX_COOKIES = 150
private const val MAX_STORAGE_ITEMS = 300

@Composable
private fun BrowserMenu(browser: BrowserState) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val copied = stringResource(R.string.browser_link_copied)
    Box {
        IconText("⋮", stringResource(R.string.browser_more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_back)) },
                enabled = browser.canGoBack,
                onClick = {
                    open = false
                    browser.webView?.goBack()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_forward)) },
                enabled = browser.canGoForward,
                onClick = {
                    open = false
                    browser.webView?.goForward()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_reload)) },
                onClick = {
                    open = false
                    browser.webView?.reload()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_copy_link)) },
                onClick = {
                    open = false
                    context
                        .getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText(browser.host, browser.url))
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

/** A 48dp button showing a symbol, read out by its [label]. */
@Composable
private fun IconText(
    symbol: String,
    label: String,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = label },
    ) { Text(symbol, style = MaterialTheme.typography.titleMedium) }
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

private const val FULL = 100f
