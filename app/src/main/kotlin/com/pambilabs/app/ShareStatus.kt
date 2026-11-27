package com.pambilabs.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.connections.ConnectionsError

/** While a shared file is sent to Pambi: what is happening, with Cancel. If a share can't be used: why, and what next. */
@Composable
internal fun ShareStatus(
    state: ShareUiState,
    onCancel: () -> Unit,
    onErrorShown: () -> Unit,
) {
    val uploading = state.uploading
    if (uploading != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.share_uploading_title)) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(
                        if (uploading.isEmpty()) {
                            stringResource(R.string.share_checking)
                        } else {
                            stringResource(R.string.share_uploading, uploading)
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.share_cancel))
                }
            },
        )
    }
    state.error?.let { error ->
        AlertDialog(
            onDismissRequest = onErrorShown,
            title = { Text(stringResource(R.string.share_error_title)) },
            text = { Text(stringResource(error.shareMessage())) },
            confirmButton = {
                TextButton(onClick = onErrorShown, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.share_ok))
                }
            },
        )
    }
}

/** Every error says what happened and what to do next. */
@StringRes
private fun ConnectionsError.shareMessage(): Int =
    when (this) {
        ConnectionsError.TooLarge -> R.string.share_error_too_large
        ConnectionsError.UnsupportedType -> R.string.share_error_type
        ConnectionsError.EmptyFile, ConnectionsError.FileUnreadable -> R.string.share_error_unreadable
        ConnectionsError.Network -> R.string.share_error_network
        ConnectionsError.Full -> R.string.share_error_full
        ConnectionsError.SignedOut -> R.string.share_error_signed_out
        else -> R.string.share_error_unknown
    }
