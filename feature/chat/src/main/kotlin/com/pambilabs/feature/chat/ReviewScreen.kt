package com.pambilabs.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.view.WindowManager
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
import androidx.compose.material3.HorizontalDivider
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

/**
 * A browser like Chrome: one slim bar on top (close, padlock and site, reload, Done, menu), a loading line, and the
 * page filling the rest of the screen. Telling Pambi the user backed out is in the menu.
 */
@Composable
private fun ReviewBrowser(
    state: ReviewUiState.Ready,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val browser = rememberBrowserState(state.pass)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        AddressBar(browser, state, onClose, onDone, onCancel)
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (browser.loading) {
                LinearProgressIndicator(progress = { browser.progress / FULL }, modifier = Modifier.fillMaxSize())
            }
        }
        BrowserPage(state.pass, browser, onLeave = onClose, modifier = Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun AddressBar(
    browser: BrowserState,
    state: ReviewUiState.Ready,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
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
                Button(
                    onClick = onDone,
                    enabled = !state.sending,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 6.dp),
                ) { Text(stringResource(R.string.review_done_short)) }
                BrowserMenu(browser, state, onCancel)
            }
            if (state.failed) {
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

@Composable
private fun BrowserMenu(
    browser: BrowserState,
    state: ReviewUiState.Ready,
    onCancel: () -> Unit,
) {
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
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.review_dont_go_ahead)) },
                enabled = !state.sending,
                onClick = {
                    open = false
                    onCancel()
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
