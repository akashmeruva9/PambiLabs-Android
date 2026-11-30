package com.pambilabs.feature.vault

import android.icu.text.ListFormatter
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionHow
import com.pambilabs.core.data.connections.ConnectionKind
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.SavedFile
import com.pambilabs.core.data.connections.SavedSecret
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiFilterPill
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiSearchField
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiSegmentedTabs
import com.pambilabs.core.designsystem.PambiStatusColors
import com.pambilabs.core.designsystem.PambiTag
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.core.designsystem.secretSurfacePolicy
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the screen can ask the view model to do. */
internal data class ConnectionsActions(
    val onEnabledChanged: (Connection, Boolean) -> Unit,
    val onAddLogin: (Connection) -> Unit,
    val onForgetLogin: (Connection) -> Unit,
    val onLoginUsername: (String) -> Unit,
    val onLoginPassword: (String) -> Unit,
    val onLoginSave: () -> Unit,
    val onLoginDismissed: () -> Unit,
    val onAddSecret: () -> Unit,
    val onSecretName: (String) -> Unit,
    val onSecretUsername: (String) -> Unit,
    val onSecretPassword: (String) -> Unit,
    val onSecretShowPassword: () -> Unit,
    val onSecretSave: () -> Unit,
    val onSecretDismissed: () -> Unit,
    val onRemoveSecret: (SavedSecret) -> Unit,
    val onFileLabel: (String) -> Unit,
    val onFileSave: () -> Unit,
    val onFileDismissed: () -> Unit,
    val onRemoveFile: (SavedFile) -> Unit,
    val onRemoveConfirmed: () -> Unit,
    val onRemoveDismissed: () -> Unit,
    val onRetryConnections: () -> Unit,
    val onRetrySecrets: () -> Unit,
    val onRetryFiles: () -> Unit,
    val onMessageShown: () -> Unit,
    val onConnectMail: (Connection) -> Unit = {},
    val onBillWatchChanged: (Connection, Boolean) -> Unit = { _, _ -> },
    val onOpenBills: () -> Unit = {},
    val onNoticeShown: () -> Unit = {},
    val onOpenSiteHandled: () -> Unit = {},
) {
    companion object {
        fun from(vm: ConnectionsViewModel) =
            ConnectionsActions(
                onEnabledChanged = vm::onEnabledChanged,
                onAddLogin = vm::onAddLoginClicked,
                onForgetLogin = vm::onForgetLoginClicked,
                onLoginUsername = vm::onLoginUsernameChanged,
                onLoginPassword = vm::onLoginPasswordChanged,
                onLoginSave = vm::onLoginSave,
                onLoginDismissed = vm::onLoginDismissed,
                onAddSecret = vm::onAddSecretClicked,
                onSecretName = vm::onSecretNameChanged,
                onSecretUsername = vm::onSecretUsernameChanged,
                onSecretPassword = vm::onSecretPasswordChanged,
                onSecretShowPassword = vm::onSecretShowPasswordToggled,
                onSecretSave = vm::onSecretSave,
                onSecretDismissed = vm::onSecretDismissed,
                onRemoveSecret = vm::onRemoveSecretClicked,
                onFileLabel = vm::onFileLabelChanged,
                onFileSave = vm::onFileSave,
                onFileDismissed = vm::onFileDismissed,
                onRemoveFile = vm::onRemoveFileClicked,
                onRemoveConfirmed = vm::onRemoveConfirmed,
                onRemoveDismissed = vm::onRemoveDismissed,
                onRetryConnections = vm::retryConnections,
                onRetrySecrets = vm::retrySecrets,
                onRetryFiles = vm::retryFiles,
                onMessageShown = vm::onMessageShown,
                onConnectMail = vm::onConnectMail,
                onBillWatchChanged = vm::onBillWatchChanged,
                onNoticeShown = vm::onNoticeShown,
                onOpenSiteHandled = vm::onOpenSiteHandled,
            )
    }
}

@Composable
internal fun ConnectionsScreen(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    onPickFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it.messageRes()) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onMessageShown()
        }
    }
    val notice = state.notice?.let { stringResource(it.messageRes()) }
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onNoticeShown()
        }
    }
    val dates = rememberDateFormatter()
    var tab by rememberSaveable { mutableStateOf(ConnectionsTab.Apps) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<ConnectionKind?>(null) }
    // The app or site whose details are open, by its key; the sheet always shows its latest state.
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val open = state.connections.items.firstOrNull { it.key() == openKey }
    // The saved password whose details are open, by ID; gone when it is removed.
    var openSecretId by rememberSaveable { mutableStateOf<String?>(null) }
    val openSecret = state.secrets.items.firstOrNull { it.id == openSecretId }
    // A sign-in came back: show the Apps tab with that account's details open.
    LaunchedEffect(state.openSite) {
        val site = state.openSite ?: return@LaunchedEffect
        tab = ConnectionsTab.Apps
        openKey = site
        actions.onOpenSiteHandled()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") { Header() }
            item(key = "tabs") {
                PambiSegmentedTabs(
                    labels = ConnectionsTab.entries.map { stringResource(it.labelRes()) },
                    selected = tab.ordinal,
                    counts =
                        listOf(
                            state.connections.items.count { it.isLinked },
                            state.secrets.items.size,
                            state.files.items.size,
                        ),
                    onSelect = { tab = ConnectionsTab.entries[it] },
                )
            }
            when (tab) {
                ConnectionsTab.Apps -> {
                    appsTab(
                        state,
                        query,
                        { query = it },
                        filter,
                        { filter = it },
                        dates,
                        onOpen = { openKey = it.key() },
                        actions,
                    )
                }

                ConnectionsTab.Passwords -> {
                    passwordsTab(state, actions, onOpen = { openSecretId = it.id })
                }

                ConnectionsTab.Files -> {
                    filesTab(state, actions, dates, onPickFile)
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
    if (open != null) {
        ConnectionDetails(
            connection = open,
            busy = open.site in state.busySites,
            dates = dates,
            actions = actions,
            onClose = { openKey = null },
        )
    }
    if (openSecret != null) {
        SecretDetails(openSecret, dates, actions, onClose = { openSecretId = null })
    }
    Sheets(state, actions)
    state.confirming?.let { ConfirmRemoval(it, actions) }
}

internal enum class ConnectionsTab { Apps, Passwords, Files }

private fun Connection.key(): String = site.ifEmpty { "~$name" }

@Composable
private fun Header() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.vault_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                ConnectionsIcons.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.connections_header_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@StringRes
private fun ConnectionsTab.labelRes(): Int =
    when (this) {
        ConnectionsTab.Apps -> R.string.connections_tab_apps
        ConnectionsTab.Passwords -> R.string.connections_tab_passwords
        ConnectionsTab.Files -> R.string.connections_tab_files
    }

// --- apps and sites ---

private fun LazyListScope.appsTab(
    state: ConnectionsUiState,
    query: String,
    onQuery: (String) -> Unit,
    filter: ConnectionKind?,
    onFilter: (ConnectionKind?) -> Unit,
    dates: DateTimeFormatter,
    onOpen: (Connection) -> Unit,
    actions: ConnectionsActions,
) {
    item(key = "search") { PambiSearchField(query, onQuery, stringResource(R.string.connections_search)) }
    val kinds =
        state.connections.items
            .flatMap { it.kinds }
            .distinct()
            .sortedBy { it.ordinal }
    if (kinds.size > 1) {
        item(key = "filters") { KindFilters(kinds, filter, onFilter) }
    }
    if (!sectionStatus("apps", state.connections, R.string.connections_apps_empty, actions.onRetryConnections)) return
    val q = query.trim().lowercase()
    val shown =
        state.connections.items.filter { c ->
            (filter == null || filter in c.kinds) &&
                (q.isEmpty() || q in c.name.lowercase() || q in c.site.lowercase())
        }
    if (shown.isEmpty()) {
        item(key = "no-match") { EmptyState(ConnectionsIcons.Search, R.string.connections_no_match, null) }
        return
    }
    val connected = shown.filter { it.isLinked }
    val available = shown.filter { (it.isWebSite || it.isMail) && !it.isLinked }
    val later = shown.filter { !it.isWebSite && !it.isMail }
    group("connected", R.string.connections_group_connected, connected) { c, last ->
        ConnectionRow(c, dates, last, onOpen)
    }
    group("available", R.string.connections_group_available, available) { c, last ->
        ConnectionRow(c, dates, last, onOpen)
    }
    group("later", R.string.connections_group_later, later) { c, last -> ConnectionRow(c, dates, last, onOpen) }
}

/** A titled, rounded group of rows, like a settings list. Nothing is drawn for an empty list. */
private fun <T> LazyListScope.group(
    key: String,
    @StringRes title: Int,
    rows: List<T>,
    row: @Composable (T, Boolean) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "$key-title") { PambiSectionHeader(stringResource(title), count = rows.size) }
    item(key = "$key-rows") {
        PambiGroupedCard { rows.forEachIndexed { i, r -> row(r, i == rows.lastIndex) } }
    }
}

@Composable
private fun KindFilters(
    kinds: List<ConnectionKind>,
    selected: ConnectionKind?,
    onSelect: (ConnectionKind?) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        PambiFilterPill(
            stringResource(R.string.connections_filter_all),
            selected == null,
            onClick = { onSelect(null) },
            touchHeight = PILL_HEIGHT,
        )
        kinds.forEach { k ->
            PambiFilterPill(
                stringResource(k.labelRes()),
                selected == k,
                onClick = { onSelect(if (selected == k) null else k) },
                touchHeight = PILL_HEIGHT,
            )
        }
    }
}

@Composable
private fun ConnectionRow(
    connection: Connection,
    dates: DateTimeFormatter,
    last: Boolean,
    onOpen: (Connection) -> Unit,
) {
    val status = statusSummary(connection, dates)
    val usable = connection.isWebSite || connection.isMail
    PambiListRow(
        title = connection.name,
        onClick = { onOpen(connection) },
        leading = {
            if (connection.isMail) {
                PambiIconAvatar(
                    ConnectionsIcons.Mail,
                    size = 40.dp,
                    accent = connection.isLinked,
                    faded = !connection.enabled,
                )
            } else {
                PambiBrandAvatar(connection.name, size = 40.dp, faded = !connection.enabled || !usable)
            }
        },
        subtitle = status.text,
        dot = status.dot,
        muted = !(connection.enabled && usable),
        last = last,
        // The address and the reconnect date both matter, so a large font gets more lines for them.
        subtitleMaxLines = if (connection.isMail) MAIL_SUBTITLE_LINES else 2,
    ) {
        when {
            !usable -> PambiTag(stringResource(R.string.connections_tag_app_only))
            !connection.enabled -> PambiTag(stringResource(R.string.connections_tag_off))
        }
    }
}

private class Status(
    val text: String,
    val dot: Color?,
)

@Composable
private fun statusSummary(
    connection: Connection,
    dates: DateTimeFormatter,
): Status {
    val kinds = kindsText(connection.kinds) ?: ""
    if (connection.isMail) return mailStatus(connection, dates)
    if (!connection.isWebSite) return Status(kinds, null)
    if (!connection.enabled) return Status(stringResource(R.string.connections_disabled), null)
    if (!connection.hasLogin) return Status(kinds, null)
    val until = connection.sessionExpiresAt
    val text =
        when {
            connection.sessionSaved && until != null -> {
                stringResource(
                    R.string.connections_status_session_until,
                    dates.format(until),
                )
            }

            connection.sessionSaved -> {
                stringResource(R.string.connections_status_session)
            }

            else -> {
                stringResource(R.string.connections_status_password)
            }
        }
    return Status(text, ConnectedGreen)
}

@Composable
private fun mailStatus(
    connection: Connection,
    dates: DateTimeFormatter,
): Status {
    val mail = connection.mail
    if (!connection.enabled) return Status(stringResource(R.string.connections_disabled), null)
    if (mail == null || !mail.connected) return Status(stringResource(R.string.mail_status_not_connected), null)
    val connected =
        mail.emailHint?.let { stringResource(R.string.mail_status_connected, it) }
            ?: stringResource(R.string.mail_status_connected_plain)
    val reconnect = mail.reconnectBy?.let { stringResource(R.string.mail_status_reconnect_by, dates.format(it)) }
    return Status(listOfNotNull(connected, reconnect).joinToString(" · "), ConnectedGreen)
}

internal val ConnectedGreen = PambiStatusColors.Ok

private const val MAIL_SUBTITLE_LINES = 4

/** The visual height of a filter pill; the row is kept as tall as before so the screen does not shift. */
private val PILL_HEIGHT = 36.dp

// --- the details of one app or site ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectionDetails(
    connection: Connection,
    busy: Boolean,
    dates: DateTimeFormatter,
    actions: ConnectionsActions,
    onClose: () -> Unit,
) {
    if (connection.isMail) {
        MailDetails(connection, busy, dates, actions, onClose)
        return
    }
    SecureSheet(onDismiss = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PambiBrandAvatar(connection.name, size = 52.dp, faded = !connection.isWebSite)
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(connection.name, style = MaterialTheme.typography.headlineSmall)
                kindsText(connection.kinds)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (!connection.isWebSite) {
            PambiInfoNote(
                stringResource(
                    if (connection.how == ConnectionHow.AppOnly) {
                        R.string.connections_detail_app_only
                    } else {
                        R.string.connections_status_unknown
                    },
                    connection.name,
                ),
            )
            return@SecureSheet
        }
        PambiGroupedCard {
            val until = connection.sessionExpiresAt
            DetailLine(
                stringResource(R.string.connections_detail_session),
                when {
                    connection.sessionSaved && until != null -> {
                        stringResource(
                            R.string.connections_detail_saved_until,
                            dates.format(until),
                        )
                    }

                    connection.sessionSaved -> {
                        stringResource(R.string.connections_detail_saved)
                    }

                    else -> {
                        stringResource(R.string.connections_detail_none)
                    }
                },
                ok = connection.sessionSaved,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailLine(
                stringResource(R.string.connections_detail_password),
                stringResource(
                    if (connection.passwordSaved) {
                        R.string.connections_detail_saved
                    } else {
                        R.string.connections_detail_none
                    },
                ),
                ok = connection.passwordSaved,
            )
        }
        PambiGroupedCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .toggleable(
                            value = connection.enabled,
                            enabled = !busy,
                            role = Role.Switch,
                            onValueChange = { on -> actions.onEnabledChanged(connection, on) },
                        ).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.connections_detail_use, connection.name),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(
                            if (connection.enabled) {
                                R.string.connections_detail_use_on
                            } else {
                                R.string.connections_disabled
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = connection.enabled, onCheckedChange = null, enabled = !busy)
            }
        }
        if (connection.officialComingSoon) {
            PambiInfoNote(stringResource(R.string.connections_detail_official, connection.name))
        }
        PambiGroupedCard {
            PambiActionRow(
                icon = ConnectionsIcons.Key,
                label =
                    stringResource(
                        if (connection.passwordSaved) {
                            R.string.connections_change_password
                        } else {
                            R.string.connections_add_password
                        },
                    ),
                enabled = !busy,
                onClick = {
                    onClose()
                    actions.onAddLogin(connection)
                },
            )
            if (connection.hasLogin) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PambiActionRow(
                    icon = ConnectionsIcons.Logout,
                    label = stringResource(R.string.connections_forget_login),
                    enabled = !busy,
                    danger = true,
                    onClick = {
                        onClose()
                        actions.onForgetLogin(connection)
                    },
                )
            }
        }
    }
}

@Composable
internal fun DetailLine(
    label: String,
    value: String,
    ok: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (ok) {
            Box(
                Modifier
                    .padding(end = 8.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ConnectedGreen),
            )
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- saved passwords and details ---

private fun LazyListScope.passwordsTab(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    onOpen: (SavedSecret) -> Unit,
) {
    item(key = "secrets-note") { PambiInfoNote(stringResource(R.string.connections_secrets_intro)) }
    if (!sectionStatus("secrets", state.secrets, null, actions.onRetrySecrets)) return
    if (state.secrets.items.isEmpty()) {
        item(key = "secrets-empty") {
            EmptyState(
                ConnectionsIcons.Key,
                R.string.connections_secrets_empty_title,
                R.string.connections_secrets_empty,
            ) {
                AddButton(R.string.connections_secrets_add, onClick = actions.onAddSecret)
            }
        }
        return
    }
    group("secrets", R.string.connections_group_saved, state.secrets.items) { secret, last ->
        PambiListRow(
            title = secret.name,
            onClick = { onOpen(secret) },
            leading = { PambiIconAvatar(ConnectionsIcons.Key, size = 40.dp) },
            subtitle = secret.usernameMasked?.isolated() ?: stringResource(R.string.connections_secret_no_username),
            last = last,
            subtitleMaxLines = 1,
        )
    }
    item(key = "secrets-add") { AddButton(R.string.connections_secrets_add, onClick = actions.onAddSecret) }
}

/**
 * A masked username keeps its own direction inside right-to-left text, so "•••••3210" does not show as "3210•••••".
 * First-strong isolate: an email or phone reads left to right, a username in Urdu right to left.
 */
private fun String.isolated(): String = "\u2068$this\u2069"

/** A saved password: its name, masked username and date, and Delete. The password is never shown: it is write-only. */
@Composable
private fun SecretDetails(
    secret: SavedSecret,
    dates: DateTimeFormatter,
    actions: ConnectionsActions,
    onClose: () -> Unit,
) {
    SecureSheet(onDismiss = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PambiIconAvatar(ConnectionsIcons.Key, size = 52.dp, accent = true)
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(
                    secret.name,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    secret.usernameMasked?.isolated() ?: stringResource(R.string.connections_secret_no_username),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        PambiGroupedCard {
            DetailLine(
                stringResource(R.string.connections_detail_password),
                stringResource(R.string.connections_secret_password_saved),
                ok = true,
            )
            secret.createdAt?.let {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailLine(stringResource(R.string.connections_secret_added_label), dates.format(it), ok = false)
            }
            if (secret.note.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DetailLine(stringResource(R.string.connections_secret_note), secret.note, ok = false)
            }
        }
        PambiInfoNote(stringResource(R.string.connections_secret_write_only))
        PambiGroupedCard {
            PambiActionRow(
                icon = ConnectionsIcons.Delete,
                label = stringResource(R.string.connections_secret_delete),
                danger = true,
                onClick = {
                    onClose()
                    actions.onRemoveSecret(secret)
                },
            )
        }
    }
}

// --- files ---

private fun LazyListScope.filesTab(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    dates: DateTimeFormatter,
    onPickFile: () -> Unit,
) {
    item(key = "files-note") { PambiInfoNote(stringResource(R.string.connections_files_aadhaar), accent = true) }
    if (!sectionStatus("files", state.files, null, actions.onRetryFiles)) return
    val add: @Composable () -> Unit = {
        AddButton(
            if (state.isCheckingFile) R.string.connections_files_checking else R.string.connections_files_add,
            busy = state.isCheckingFile,
            onClick = onPickFile,
        )
    }
    if (state.files.items.isEmpty()) {
        item(key = "files-empty") {
            EmptyState(
                ConnectionsIcons.Document,
                R.string.connections_files_empty_title,
                R.string.connections_files_intro,
                add,
            )
        }
        return
    }
    group("files", R.string.connections_group_files, state.files.items) { file, last ->
        val context = LocalContext.current
        val size = Formatter.formatShortFileSize(context, file.sizeBytes)
        val added = file.createdAt?.let { dates.format(it) }
        ItemRow(
            icon = if (file.mimeType.startsWith("image/")) ConnectionsIcons.Image else ConnectionsIcons.Document,
            title = file.label,
            subtitle =
                if (added != null) {
                    stringResource(R.string.connections_file_details, file.name, size, added)
                } else {
                    stringResource(R.string.connections_file_name_size, file.name, size)
                },
            last = last,
            removeLabel = stringResource(R.string.connections_remove_named, file.label),
            onRemove = { actions.onRemoveFile(file) },
        )
    }
    item(key = "files-add") { add() }
}

// --- shared pieces ---

@Composable
private fun ItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    last: Boolean,
    removeLabel: String,
    onRemove: () -> Unit,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(
                    start = 14.dp,
                    end = 4.dp,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    ConnectionsIcons.Delete,
                    contentDescription = removeLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!last) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun AddButton(
    @StringRes label: Int,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = !busy,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 4.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(ConnectionsIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
internal fun EmptyState(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes body: Int?,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
    }
}

/**
 * Loading the first time, or could not load (with Try again), or an empty list when [empty] is given.
 * Returns true when the list is ready to show.
 */
internal fun <T> LazyListScope.sectionStatus(
    key: String,
    section: Section<T>,
    @StringRes empty: Int?,
    onRetry: () -> Unit,
): Boolean {
    val error = section.error
    when {
        error != null -> {
            item(key = "$key-error") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .semantics {
                                liveRegion =
                                    LiveRegionMode
                                        .Polite
                            },
                ) {
                    Text(
                        text = stringResource(error.messageRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = onRetry, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.connections_retry))
                    }
                }
            }
            return false
        }

        !section.loaded -> {
            item(key = "$key-loading") {
                val loading = stringResource(R.string.connections_loading)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp).semantics { contentDescription = loading },
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                    )
                }
            }
            return false
        }

        empty != null && section.items.isEmpty() -> {
            item(key = "$key-empty") { EmptyState(ConnectionsIcons.Search, empty, null) }
            return false
        }
    }
    return true
}

@Composable
private fun kindsText(kinds: List<ConnectionKind>): String? {
    if (kinds.isEmpty()) return null
    val words = kinds.map { stringResource(it.labelRes()) }.distinct()
    val locale = LocalConfiguration.current.locales[0]
    return remember(words, locale) { ListFormatter.getInstance(locale).format(words) }
}

@StringRes
private fun ConnectionKind.labelRes(): Int =
    when (this) {
        ConnectionKind.Groceries -> R.string.connections_kind_groceries
        ConnectionKind.RestaurantFood -> R.string.connections_kind_restaurant_food
        ConnectionKind.Medicines -> R.string.connections_kind_medicines
        ConnectionKind.Shopping -> R.string.connections_kind_shopping
        ConnectionKind.Bus -> R.string.connections_kind_bus
        ConnectionKind.Flight -> R.string.connections_kind_flight
        ConnectionKind.Train -> R.string.connections_kind_train
        ConnectionKind.Stay -> R.string.connections_kind_stay
        ConnectionKind.Ride -> R.string.connections_kind_ride
        ConnectionKind.Tickets -> R.string.connections_kind_tickets
        ConnectionKind.Mail -> R.string.connections_kind_mail
        ConnectionKind.Other -> R.string.connections_kind_other
    }

@Composable
internal fun rememberDateFormatter(): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
    }
}

// --- sheets and dialogs (all secure: no screenshots, like the screen) ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheets(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
) {
    state.loginForm?.let { form ->
        SecureSheet(onDismiss = actions.onLoginDismissed) {
            Text(
                stringResource(R.string.connections_login_title, form.name),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.connections_login_body, form.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Field(form.username, actions.onLoginUsername, R.string.connections_login_username, KeyboardType.Email)
            Field(
                form.password,
                actions.onLoginPassword,
                R.string.connections_login_password,
                KeyboardType.Password,
                secret = true,
                onDone = actions.onLoginSave,
            )
            FormError(form.error, R.string.connections_error_unknown)
            SaveButtons(
                R.string.connections_save,
                form.canSave,
                form.isSaving,
                actions.onLoginSave,
                actions.onLoginDismissed,
            )
        }
    }
    state.secretForm?.let { form ->
        SecureSheet(onDismiss = actions.onSecretDismissed) {
            Text(stringResource(R.string.connections_secret_form_title), style = MaterialTheme.typography.titleLarge)
            Field(
                form.name,
                actions.onSecretName,
                R.string.connections_secret_name,
                capitalization = KeyboardCapitalization.Words,
                error =
                    if (SecretFormProblem.NoName in form.problems) R.string.connections_secret_name_missing else null,
            )
            // Plain text: a username can be an email, a phone number or a name, so no keyboard is forced.
            Field(
                form.username,
                actions.onSecretUsername,
                R.string.connections_secret_username,
                autoCorrect = false,
                supporting = R.string.connections_secret_username_optional,
            )
            Field(
                form.password,
                actions.onSecretPassword,
                R.string.connections_secret_password,
                KeyboardType.Password,
                secret = !form.showPassword,
                autoCorrect = false,
                onDone = actions.onSecretSave,
                error =
                    if (SecretFormProblem.NoPassword in form.problems) {
                        R.string.connections_secret_password_missing
                    } else {
                        null
                    },
                trailing = {
                    IconButton(onClick = actions.onSecretShowPassword) {
                        Icon(
                            if (form.showPassword) ConnectionsIcons.VisibilityOff else ConnectionsIcons.Visibility,
                            contentDescription =
                                stringResource(
                                    if (form.showPassword) {
                                        R.string.connections_secret_hide_password
                                    } else {
                                        R.string.connections_secret_show_password
                                    },
                                ),
                        )
                    }
                },
            )
            Text(
                stringResource(R.string.connections_secret_never),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FormError(form.error, R.string.connections_error_secrets_full)
            // Save stays tappable so an empty field gets a message instead of a silent grey button.
            SaveButtons(
                R.string.connections_save,
                !form.isSaving,
                form.isSaving,
                actions.onSecretSave,
                actions.onSecretDismissed,
            )
        }
    }
    state.fileForm?.let { form ->
        SecureSheet(onDismiss = actions.onFileDismissed) {
            Text(stringResource(R.string.connections_file_form_title), style = MaterialTheme.typography.titleLarge)
            val size = form.file.sizeBytes?.let { Formatter.formatShortFileSize(LocalContext.current, it) }
            Text(
                text =
                    if (size != null) {
                        stringResource(R.string.connections_file_name_size, form.file.name, size)
                    } else {
                        form.file.name
                    },
                style = MaterialTheme.typography.bodyMedium,
            )
            Field(
                form.label,
                actions.onFileLabel,
                R.string.connections_file_label,
                capitalization = KeyboardCapitalization.Sentences,
                onDone = actions.onFileSave,
            )
            Text(
                stringResource(R.string.connections_files_aadhaar),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            FormError(form.error, R.string.connections_error_files_full)
            SaveButtons(
                R.string.connections_file_upload,
                form.canSave,
                form.isSaving,
                actions.onFileSave,
                actions.onFileDismissed,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SecureSheet(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(securePolicy = secretSurfacePolicy()),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            content()
        }
    }
}

/**
 * A text field. With [secret] the input is masked, kept out of the keyboard's learning, and not offered to
 * autofill: it goes to Pambi's encrypted store, not to the phone's password manager.
 */
@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    secret: Boolean = false,
    autoCorrect: Boolean = !secret && keyboardType == KeyboardType.Text,
    onDone: (() -> Unit)? = null,
    @StringRes error: Int? = null,
    @StringRes supporting: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val below = error ?: supporting
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = error != null,
        supportingText =
            below?.let {
                {
                    Text(
                        stringResource(it),
                        modifier =
                            if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    )
                }
            },
        trailingIcon = trailing,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
                autoCorrectEnabled = autoCorrect,
                imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
            ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormError(
    error: ConnectionsError?,
    @StringRes whenFull: Int,
) {
    if (error == null) return
    Text(
        text = stringResource(if (error == ConnectionsError.Full) whenFull else error.messageRes()),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun SaveButtons(
    @StringRes save: Int,
    enabled: Boolean,
    saving: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Button(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        }
        Text(stringResource(save))
    }
    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.connections_cancel))
    }
}

@Composable
private fun ConfirmRemoval(
    pending: PendingRemoval,
    actions: ConnectionsActions,
) {
    val (title, body, confirm) =
        when (pending) {
            is PendingRemoval.Login -> {
                Triple(
                    stringResource(R.string.connections_forget_title, pending.connection.name),
                    stringResource(R.string.connections_forget_body, pending.connection.name),
                    stringResource(R.string.connections_forget_confirm),
                )
            }

            is PendingRemoval.Secret -> {
                Triple(
                    stringResource(R.string.connections_secret_remove_title, pending.secret.name),
                    stringResource(R.string.connections_secret_remove_body),
                    stringResource(R.string.connections_secret_remove_confirm),
                )
            }

            is PendingRemoval.File -> {
                Triple(
                    stringResource(R.string.connections_file_remove_title, pending.file.label),
                    stringResource(R.string.connections_file_remove_body),
                    stringResource(R.string.connections_remove),
                )
            }

            is PendingRemoval.Mail -> {
                Triple(
                    stringResource(R.string.mail_disconnect_title, pending.connection.name),
                    stringResource(R.string.mail_disconnect_body),
                    stringResource(R.string.mail_disconnect_confirm),
                )
            }
        }
    // Disconnecting Gmail deletes every bill found in it, so its dialog leads with a calm danger icon and keeps
    // Cancel neutral; the other removals keep the list's own style.
    val mail = pending is PendingRemoval.Mail
    AlertDialog(
        onDismissRequest = actions.onRemoveDismissed,
        properties = DialogProperties(securePolicy = secretSurfacePolicy()),
        icon =
            if (mail) {
                { DangerIcon(ConnectionsIcons.Logout) }
            } else {
                null
            },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = actions.onRemoveConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(confirm, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onRemoveDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    stringResource(R.string.connections_cancel),
                    color = if (mail) MaterialTheme.colorScheme.onSurface else Color.Unspecified,
                )
            }
        },
    )
}

@Composable
private fun DangerIcon(icon: ImageVector) {
    val red = MaterialTheme.colorScheme.error
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clip(CircleShape).background(red.copy(alpha = 0.14f)),
    ) {
        Icon(icon, contentDescription = null, tint = red, modifier = Modifier.size(24.dp).mirrorInRtl())
    }
}

/** Every error says what happened and what to do next. */
@StringRes
internal fun ConnectionsError.messageRes(): Int =
    when (this) {
        ConnectionsError.Network -> R.string.connections_error_network
        ConnectionsError.SignedOut -> R.string.connections_error_signed_out
        ConnectionsError.NotFound -> R.string.connections_error_not_found
        ConnectionsError.Invalid -> R.string.connections_error_invalid
        ConnectionsError.NeverStored -> R.string.connections_error_never_stored
        ConnectionsError.TooLarge -> R.string.connections_error_too_large
        ConnectionsError.UnsupportedType -> R.string.connections_error_type
        ConnectionsError.Full -> R.string.connections_error_unknown
        ConnectionsError.EmptyFile -> R.string.connections_error_empty_file
        ConnectionsError.FileUnreadable -> R.string.connections_error_unreadable
        ConnectionsError.AlreadyConnected -> R.string.connections_error_already_connected
        ConnectionsError.Unavailable -> R.string.connections_error_unavailable
        ConnectionsError.NoBrowser -> R.string.connections_error_no_browser
        ConnectionsError.Unknown -> R.string.connections_error_unknown
    }

@StringRes
private fun ConnectionsNotice.messageRes(): Int =
    when (this) {
        ConnectionsNotice.MailConnected -> R.string.mail_notice_connected
        ConnectionsNotice.MailDenied -> R.string.mail_notice_denied
        ConnectionsNotice.MailExpired -> R.string.mail_notice_expired
        ConnectionsNotice.MailFailed -> R.string.mail_notice_failed
        ConnectionsNotice.MailDisconnected -> R.string.mail_notice_disconnected
    }
