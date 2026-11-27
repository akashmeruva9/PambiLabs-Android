package com.pambilabs.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import java.time.format.DateTimeFormatter

/**
 * The details of a mail account (Gmail): connect with Google, the daily bill check, the bills found, and
 * disconnect. Pambi only reads mail; the sheet says so.
 */
@Composable
internal fun MailDetails(
    connection: Connection,
    busy: Boolean,
    dates: DateTimeFormatter,
    actions: ConnectionsActions,
    onClose: () -> Unit,
) {
    val mail = connection.mail ?: return
    SecureSheet(onDismiss = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PambiIconAvatar(ConnectionsIcons.Mail, size = 52.dp, accent = mail.connected)
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text(connection.name, style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.mail_detail_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (mail.connected) {
            // One group for the account: who, until when, and the daily bill check.
            PambiGroupedCard {
                DetailLine(
                    stringResource(R.string.mail_detail_account),
                    mail.emailHint ?: stringResource(R.string.mail_status_connected_plain),
                    ok = true,
                )
                mail.reconnectBy?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailLine(stringResource(R.string.mail_detail_reconnect_by), dates.format(it), ok = false)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                BillWatchSwitch(connection, mail.billWatch, busy, actions)
            }
            mail.reconnectBy?.let {
                Footnote(stringResource(R.string.mail_detail_reconnect_note, dates.format(it)), ConnectionsIcons.Info)
            }
        } else {
            Text(
                stringResource(R.string.mail_detail_intro, connection.name),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ConnectButton(busy = busy, onClick = { actions.onConnectMail(connection) })
        }
        Spacer(Modifier.height(4.dp))
        PambiGroupedCard {
            PambiActionRow(
                icon = ConnectionsIcons.Receipt,
                label = stringResource(R.string.mail_open_bills),
                onClick = {
                    onClose()
                    actions.onOpenBills()
                },
            )
            if (mail.connected) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PambiActionRow(
                    icon = ConnectionsIcons.Logout,
                    label = stringResource(R.string.mail_disconnect, connection.name),
                    enabled = !busy,
                    danger = true,
                    onClick = {
                        onClose()
                        actions.onForgetLogin(connection)
                    },
                )
            }
        }
        Footnote(stringResource(R.string.mail_read_only), ConnectionsIcons.Lock)
    }
}

/** A quiet line under a group: a small muted icon and muted text, no box. */
@Composable
private fun Footnote(
    text: String,
    icon: ImageVector,
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp)) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun BillWatchSwitch(
    connection: Connection,
    on: Boolean,
    busy: Boolean,
    actions: ConnectionsActions,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(
                    value = on,
                    enabled = !busy,
                    role = Role.Switch,
                    onValueChange = { actions.onBillWatchChanged(connection, it) },
                ).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        ) {
            Text(stringResource(R.string.mail_bill_watch), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.mail_bill_watch_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null, enabled = !busy)
    }
}

@Composable
private fun ConnectButton(
    busy: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = !busy,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(ConnectionsIcons.Mail, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(
            stringResource(if (busy) R.string.mail_connecting else R.string.mail_connect),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
