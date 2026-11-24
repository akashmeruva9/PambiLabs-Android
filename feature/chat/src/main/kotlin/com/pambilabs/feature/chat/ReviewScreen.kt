package com.pambilabs.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.feature.chat.browser.BrowserPage
import com.pambilabs.feature.chat.browser.BrowserState
import com.pambilabs.feature.chat.browser.findActivity
import com.pambilabs.feature.chat.browser.rememberBrowserState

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
            ReviewBrowser(
                s,
                onClose = onClose,
                onDone = { viewModel.onFinish(true) },
                onCancel = { viewModel.onFinish(false) },
            )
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

/** A Chrome-like browser: the address bar and controls on top, the page, then Pambi's own two buttons. */
@Composable
private fun ReviewBrowser(
    state: ReviewUiState.Ready,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val browser = rememberBrowserState(state.pass)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        AddressBar(browser, onClose)
        if (browser.loading) {
            LinearProgressIndicator(
                progress = { browser.progress / FULL },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        BrowserPage(state.pass, browser, onLeave = onClose, modifier = Modifier.weight(1f).fillMaxWidth())
        ReviewActions(state, onDone, onCancel)
    }
}

@Composable
private fun AddressBar(
    browser: BrowserState,
    onClose: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconText("✕", stringResource(R.string.browser_close), onClose)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    browser.title.ifBlank { browser.host },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val lock =
                        stringResource(if (browser.secure) R.string.review_secure else R.string.browser_not_secure)
                    Text(
                        if (browser.secure) "🔒" else "⚠",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { contentDescription = lock },
                    )
                    Text(
                        browser.host,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            if (browser.loading) {
                IconText("✕", stringResource(R.string.browser_stop)) { browser.webView?.stopLoading() }
            } else {
                IconText("⟳", stringResource(R.string.browser_reload)) { browser.webView?.reload() }
            }
            BrowserMenu(browser)
        }
    }
}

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
        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = label },
    ) { Text(symbol, style = MaterialTheme.typography.titleMedium) }
}

/** Pambi's part: what this page is, and telling Pambi the user finished or backed out. */
@Composable
private fun ReviewActions(
    state: ReviewUiState.Ready,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.review_cancel)) }
                Button(
                    onClick = onDone,
                    enabled = !state.sending,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.review_done)) }
            }
        }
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

private const val FULL = 100f
