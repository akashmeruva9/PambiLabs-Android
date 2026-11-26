package com.pambilabs.feature.vault

import android.icu.text.ListFormatter
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionHow
import com.pambilabs.core.data.connections.ConnectionKind
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.SavedFile
import com.pambilabs.core.data.connections.SavedSecret
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the screen can ask the view model to do. */
internal class ConnectionsActions(
    val onEnabledChanged: (Connection, Boolean) -> Unit,
    val onAddLogin: (Connection) -> Unit,
    val onForgetLogin: (Connection) -> Unit,
    val onLoginUsername: (String) -> Unit,
    val onLoginPassword: (String) -> Unit,
    val onLoginSave: () -> Unit,
    val onLoginDismissed: () -> Unit,
    val onAddSecret: () -> Unit,
    val onSecretLabel: (String) -> Unit,
    val onSecretValue: (String) -> Unit,
    val onSecretHint: (String) -> Unit,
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
                onSecretLabel = vm::onSecretLabelChanged,
                onSecretValue = vm::onSecretValueChanged,
                onSecretHint = vm::onSecretHintChanged,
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
    val dates = rememberDateFormatter()
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            item(key = "intro") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                    Text(
                        text = stringResource(R.string.vault_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.vault_unlocked_body),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            appsSection(state, actions, dates)
            secretsSection(state, actions, dates)
            filesSection(state, actions, dates, onPickFile)
            item(key = "end") { Box(Modifier.padding(bottom = 24.dp)) }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
    Sheets(state, actions)
    state.confirming?.let { ConfirmRemoval(it, actions) }
}

// --- apps and sites ---

private fun LazyListScope.appsSection(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    dates: DateTimeFormatter,
) {
    item(key = "apps-title") {
        SectionTitle(R.string.connections_apps_title, R.string.connections_apps_intro)
    }
    sectionStatus("apps", state.connections, R.string.connections_apps_empty, actions.onRetryConnections)
    items(state.connections.items, key = { "app:" + it.site.ifEmpty { "~" + it.name } }) { connection ->
        ConnectionCard(
            connection = connection,
            busy = connection.site in state.busySites,
            dates = dates,
            actions = actions,
        )
    }
}

@Composable
private fun ConnectionCard(
    connection: Connection,
    busy: Boolean,
    dates: DateTimeFormatter,
    actions: ConnectionsActions,
) {
    val dim = if (connection.enabled) 1f else DIMMED
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .let {
                            if (connection.isWebSite) {
                                it.toggleable(
                                    value = connection.enabled,
                                    enabled = !busy,
                                    role = Role.Switch,
                                    onValueChange = { on -> actions.onEnabledChanged(connection, on) },
                                )
                            } else {
                                it
                            }
                        },
            ) {
                Column(modifier = Modifier.weight(1f).alpha(dim)) {
                    Text(text = connection.name, style = MaterialTheme.typography.titleMedium)
                    kindsText(connection.kinds)?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (connection.isWebSite) {
                    Switch(
                        checked = connection.enabled,
                        onCheckedChange = null,
                        enabled = !busy,
                    )
                }
            }
            Column(modifier = Modifier.alpha(dim)) {
                statusLines(connection, dates).forEach {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium)
                }
                if (connection.officialComingSoon) {
                    Text(
                        text = stringResource(R.string.connections_official_soon),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!connection.enabled) {
                Text(
                    text = stringResource(R.string.connections_disabled),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (connection.isWebSite) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { actions.onAddLogin(connection) },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(
                                if (connection.passwordSaved) {
                                    R.string.connections_change_password
                                } else {
                                    R.string.connections_add_password
                                },
                            ),
                        )
                    }
                    if (connection.hasLogin) {
                        TextButton(
                            onClick = { actions.onForgetLogin(connection) },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                stringResource(R.string.connections_forget_login),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusLines(
    connection: Connection,
    dates: DateTimeFormatter,
): List<String> =
    when (connection.how) {
        ConnectionHow.AppOnly -> {
            listOf(stringResource(R.string.connections_status_app_only))
        }

        ConnectionHow.Unknown -> {
            listOf(stringResource(R.string.connections_status_unknown))
        }

        ConnectionHow.Web -> {
            buildList {
                if (connection.sessionSaved) {
                    val until = connection.sessionExpiresAt
                    add(
                        if (until != null) {
                            stringResource(R.string.connections_status_session_until, dates.format(until))
                        } else {
                            stringResource(R.string.connections_status_session)
                        },
                    )
                }
                if (connection.passwordSaved) add(stringResource(R.string.connections_status_password))
                if (isEmpty()) add(stringResource(R.string.connections_status_none))
            }
        }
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
        ConnectionKind.Other -> R.string.connections_kind_other
    }

// --- saved passwords and details ---

private fun LazyListScope.secretsSection(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    dates: DateTimeFormatter,
) {
    item(key = "secrets-title") {
        SectionTitle(R.string.connections_secrets_title, R.string.connections_secrets_intro)
    }
    sectionStatus("secrets", state.secrets, R.string.connections_secrets_empty, actions.onRetrySecrets)
    items(state.secrets.items, key = { "secret:" + it.id }) { secret ->
        ItemCard(
            title = secret.label,
            lines =
                listOfNotNull(
                    secret.hint.ifBlank { null },
                    secret.createdAt?.let { stringResource(R.string.connections_secret_added, dates.format(it)) },
                ),
            onRemove = { actions.onRemoveSecret(secret) },
        )
    }
    item(key = "secrets-add") {
        Button(onClick = actions.onAddSecret, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.connections_secrets_add))
        }
    }
}

// --- files ---

private fun LazyListScope.filesSection(
    state: ConnectionsUiState,
    actions: ConnectionsActions,
    dates: DateTimeFormatter,
    onPickFile: () -> Unit,
) {
    item(key = "files-title") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(R.string.connections_files_title, R.string.connections_files_intro)
            Text(
                text = stringResource(R.string.connections_files_aadhaar),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    sectionStatus("files", state.files, R.string.connections_files_empty, actions.onRetryFiles)
    items(state.files.items, key = { "file:" + it.id }) { file ->
        val context = LocalContext.current
        val size = Formatter.formatShortFileSize(context, file.sizeBytes)
        val added = file.createdAt?.let { dates.format(it) }
        ItemCard(
            title = file.label,
            lines =
                listOf(
                    if (added != null) {
                        stringResource(R.string.connections_file_details, file.name, size, added)
                    } else {
                        stringResource(R.string.connections_file_name_size, file.name, size)
                    },
                ),
            onRemove = { actions.onRemoveFile(file) },
        )
    }
    item(key = "files-add") {
        Button(
            onClick = onPickFile,
            enabled = !state.isCheckingFile,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            if (state.isCheckingFile) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.connections_files_checking))
            } else {
                Text(stringResource(R.string.connections_files_add))
            }
        }
    }
}

// --- shared pieces ---

@Composable
private fun SectionTitle(
    @StringRes title: Int,
    @StringRes intro: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Loading the first time, could not load (with Try again), or nothing there yet. */
private fun <T> LazyListScope.sectionStatus(
    key: String,
    section: Section<T>,
    @StringRes empty: Int,
    onRetry: () -> Unit,
) {
    val error = section.error
    when {
        error != null -> {
            item(key = "$key-error") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        text = stringResource(error.messageRes()),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.connections_retry))
                    }
                }
            }
        }

        !section.loaded -> {
            item(key = "$key-loading") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(24.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.connections_loading),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        section.items.isEmpty() -> {
            item(key = "$key-empty") {
                Text(text = stringResource(empty), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ItemCard(
    title: String,
    lines: List<String>,
    onRemove: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            lines.forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.connections_remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun rememberDateFormatter(): DateTimeFormatter {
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
                form.label,
                actions.onSecretLabel,
                R.string.connections_secret_label,
                capitalization = KeyboardCapitalization.Sentences,
            )
            Field(
                form.value,
                actions.onSecretValue,
                R.string.connections_secret_value,
                KeyboardType.Password,
                secret = true,
            )
            Field(
                form.hint,
                actions.onSecretHint,
                R.string.connections_secret_hint,
                capitalization = KeyboardCapitalization.Sentences,
                onDone = actions.onSecretSave,
            )
            Text(
                stringResource(R.string.connections_secret_never),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FormError(form.error, R.string.connections_error_secrets_full)
            SaveButtons(
                R.string.connections_save,
                form.canSave,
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
private fun SecureSheet(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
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
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
                autoCorrectEnabled = !secret && keyboardType == KeyboardType.Text,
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
                    stringResource(R.string.connections_secret_remove_title, pending.secret.label),
                    stringResource(R.string.connections_secret_remove_body),
                    stringResource(R.string.connections_remove),
                )
            }

            is PendingRemoval.File -> {
                Triple(
                    stringResource(R.string.connections_file_remove_title, pending.file.label),
                    stringResource(R.string.connections_file_remove_body),
                    stringResource(R.string.connections_remove),
                )
            }
        }
    AlertDialog(
        onDismissRequest = actions.onRemoveDismissed,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = actions.onRemoveConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(confirm, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onRemoveDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.connections_cancel))
            }
        },
    )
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
        ConnectionsError.Unknown -> R.string.connections_error_unknown
    }

private const val DIMMED = 0.6f
