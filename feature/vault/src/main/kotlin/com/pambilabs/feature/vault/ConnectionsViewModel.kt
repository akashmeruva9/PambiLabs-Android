package com.pambilabs.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionLimits
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.connections.PickedFile
import com.pambilabs.core.data.connections.SavedFile
import com.pambilabs.core.data.connections.SavedSecret
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** One list on the screen: its items, and whether it is loading or could not be read. */
data class Section<T>(
    val items: List<T> = emptyList(),
    val isLoading: Boolean = false,
    val error: ConnectionsError? = null,
    /** True once the list was read at least once, so "empty" can be told apart from "not loaded yet". */
    val loaded: Boolean = false,
)

/** Adding a username and password for a web site. The password is held only while the sheet is open. */
data class LoginForm(
    val site: String,
    val name: String,
    val username: String = "",
    val password: String = "",
    val isSaving: Boolean = false,
    val error: ConnectionsError? = null,
) {
    val canSave: Boolean get() = username.isNotBlank() && password.isNotEmpty() && !isSaving
}

/** Adding a saved password or detail. The value is held only while the sheet is open. */
data class SecretForm(
    val label: String = "",
    val value: String = "",
    val hint: String = "",
    val isSaving: Boolean = false,
    val error: ConnectionsError? = null,
    /** Kept for a retry after no answer, so the backend does not save it twice; new after any other answer. */
    val attemptKey: String = UUID.randomUUID().toString(),
) {
    val canSave: Boolean get() = label.isNotBlank() && value.isNotEmpty() && !isSaving
}

/** Naming a picked document before it is uploaded. */
data class FileForm(
    val file: PickedFile,
    val label: String,
    val isSaving: Boolean = false,
    val error: ConnectionsError? = null,
    val attemptKey: String = UUID.randomUUID().toString(),
) {
    val canSave: Boolean get() = label.isNotBlank() && !isSaving
}

/** Something the user asked to remove, waiting for them to confirm. */
sealed interface PendingRemoval {
    data class Login(
        val connection: Connection,
    ) : PendingRemoval

    data class Secret(
        val secret: SavedSecret,
    ) : PendingRemoval

    data class File(
        val file: SavedFile,
    ) : PendingRemoval
}

data class ConnectionsUiState(
    val connections: Section<Connection> = Section(),
    val secrets: Section<SavedSecret> = Section(),
    val files: Section<SavedFile> = Section(),
    /** Sites with a switch or "forget" call in flight. */
    val busySites: Set<String> = emptySet(),
    val loginForm: LoginForm? = null,
    val secretForm: SecretForm? = null,
    val fileForm: FileForm? = null,
    /** Reading a picked file's name and size. */
    val isCheckingFile: Boolean = false,
    val confirming: PendingRemoval? = null,
    /** A failed action outside any form, shown once and then cleared with [ConnectionsViewModel.onMessageShown]. */
    val message: ConnectionsError? = null,
)

@HiltViewModel
class ConnectionsViewModel
    @Inject
    constructor(
        private val repository: ConnectionsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ConnectionsUiState())
        val uiState: StateFlow<ConnectionsUiState> = _uiState.asStateFlow()

        private var loads: List<Job> = emptyList()

        /** Reads all three lists again. Called each time the screen is unlocked, and by Retry. */
        fun refresh() {
            loads.forEach { it.cancel() }
            loads = listOf(loadConnections(), loadSecrets(), loadFiles())
        }

        fun retryConnections() {
            loadConnections()
        }

        fun retrySecrets() {
            loadSecrets()
        }

        fun retryFiles() {
            loadFiles()
        }

        /** The screen locked: drop anything typed, close every sheet and dialog. */
        fun onLocked() {
            loads.forEach { it.cancel() }
            _uiState.update {
                it.copy(
                    loginForm = null,
                    secretForm = null,
                    fileForm = null,
                    confirming = null,
                    isCheckingFile = false,
                    message = null,
                )
            }
        }

        fun onMessageShown() = _uiState.update { it.copy(message = null) }

        private fun loadConnections(): Job {
            _uiState.update { it.copy(connections = it.connections.copy(isLoading = true, error = null)) }
            return viewModelScope.launch {
                val r = repository.connections()
                _uiState.update { it.copy(connections = it.connections.with(r)) }
            }
        }

        private fun loadSecrets(): Job {
            _uiState.update { it.copy(secrets = it.secrets.copy(isLoading = true, error = null)) }
            return viewModelScope.launch {
                val r = repository.secrets()
                _uiState.update { it.copy(secrets = it.secrets.with(r)) }
            }
        }

        private fun loadFiles(): Job {
            _uiState.update { it.copy(files = it.files.copy(isLoading = true, error = null)) }
            return viewModelScope.launch {
                val r = repository.files()
                _uiState.update { it.copy(files = it.files.with(r)) }
            }
        }

        private fun <T> Section<T>.with(r: ConnectionsResult<List<T>>): Section<T> =
            when (r) {
                is ConnectionsResult.Success -> Section(items = r.value, loaded = true)
                is ConnectionsResult.Failure -> copy(isLoading = false, error = r.error)
            }

        // --- apps and sites ---

        /** Switches a web site on or off. The switch moves at once and goes back if the backend refuses. */
        fun onEnabledChanged(
            connection: Connection,
            enabled: Boolean,
        ) {
            val site = connection.site
            if (!connection.isWebSite || site in _uiState.value.busySites) return
            _uiState.update {
                it.copy(
                    busySites = it.busySites + site,
                    connections = it.connections.replace(site) { c -> c.copy(enabled = enabled) },
                )
            }
            viewModelScope.launch {
                when (val r = repository.setEnabled(site, enabled)) {
                    is ConnectionsResult.Success -> {
                        _uiState.update {
                            it.copy(
                                busySites = it.busySites - site,
                                connections = it.connections.replace(site) { r.value },
                            )
                        }
                    }

                    is ConnectionsResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                busySites = it.busySites - site,
                                connections = it.connections.replace(site) { c -> c.copy(enabled = !enabled) },
                                message = r.error,
                            )
                        }
                    }
                }
            }
        }

        private fun Section<Connection>.replace(
            site: String,
            change: (Connection) -> Connection,
        ): Section<Connection> = copy(items = items.map { if (it.site == site) change(it) else it })

        fun onForgetLoginClicked(connection: Connection) {
            if (connection.isWebSite && connection.hasLogin) {
                _uiState.update { it.copy(confirming = PendingRemoval.Login(connection)) }
            }
        }

        fun onAddLoginClicked(connection: Connection) {
            if (connection.isWebSite) {
                _uiState.update { it.copy(loginForm = LoginForm(site = connection.site, name = connection.name)) }
            }
        }

        fun onLoginUsernameChanged(v: String) = editLogin { it.copy(username = v.take(ConnectionLimits.MAX_USERNAME)) }

        fun onLoginPasswordChanged(v: String) = editLogin { it.copy(password = v.take(ConnectionLimits.MAX_PASSWORD)) }

        fun onLoginDismissed() = _uiState.update { it.copy(loginForm = null) }

        private fun editLogin(change: (LoginForm) -> LoginForm) =
            _uiState.update { s -> s.loginForm?.let { s.copy(loginForm = change(it).copy(error = null)) } ?: s }

        fun onLoginSave() {
            val form = _uiState.value.loginForm ?: return
            if (!form.canSave) return
            _uiState.update { it.copy(loginForm = form.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                when (val r = repository.saveLogin(form.site, form.username, form.password)) {
                    is ConnectionsResult.Success -> {
                        _uiState.update { it.copy(loginForm = null) }
                        loadConnections()
                    }

                    is ConnectionsResult.Failure -> {
                        _uiState.update { s ->
                            s.copy(loginForm = s.loginForm?.copy(isSaving = false, error = r.error))
                        }
                    }
                }
            }
        }

        // --- saved passwords and details ---

        fun onAddSecretClicked() = _uiState.update { it.copy(secretForm = SecretForm()) }

        fun onSecretLabelChanged(v: String) = editSecret { it.copy(label = v.take(ConnectionLimits.MAX_SECRET_LABEL)) }

        fun onSecretValueChanged(v: String) = editSecret { it.copy(value = v.take(ConnectionLimits.MAX_SECRET_VALUE)) }

        fun onSecretHintChanged(v: String) = editSecret { it.copy(hint = v.take(ConnectionLimits.MAX_SECRET_HINT)) }

        fun onSecretDismissed() = _uiState.update { it.copy(secretForm = null) }

        private fun editSecret(change: (SecretForm) -> SecretForm) =
            _uiState.update { s -> s.secretForm?.let { s.copy(secretForm = change(it).copy(error = null)) } ?: s }

        fun onSecretSave() {
            val form = _uiState.value.secretForm ?: return
            if (!form.canSave) return
            _uiState.update { it.copy(secretForm = form.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                when (val r = repository.addSecret(form.attemptKey, form.label, form.value, form.hint)) {
                    is ConnectionsResult.Success -> {
                        _uiState.update { it.copy(secretForm = null) }
                        loadSecrets()
                    }

                    is ConnectionsResult.Failure -> {
                        _uiState.update { s ->
                            s.copy(secretForm = s.secretForm?.failed(r.error))
                        }
                    }
                }
            }
        }

        private fun SecretForm.failed(error: ConnectionsError): SecretForm =
            copy(
                isSaving = false,
                error = error,
                attemptKey = if (error == ConnectionsError.Network) attemptKey else UUID.randomUUID().toString(),
            )

        fun onRemoveSecretClicked(secret: SavedSecret) =
            _uiState.update { it.copy(confirming = PendingRemoval.Secret(secret)) }

        // --- files ---

        /** The user picked a document with the system picker. Its name and size are checked before asking for a label. */
        fun onFilePicked(uri: String) {
            _uiState.update { it.copy(isCheckingFile = true) }
            viewModelScope.launch {
                when (val r = repository.describeFile(uri)) {
                    is ConnectionsResult.Success -> {
                        val label =
                            r.value.name
                                .substringBeforeLast('.')
                                .trim()
                                .take(ConnectionLimits.MAX_FILE_LABEL)
                        _uiState.update { it.copy(isCheckingFile = false, fileForm = FileForm(r.value, label)) }
                    }

                    is ConnectionsResult.Failure -> {
                        _uiState.update { it.copy(isCheckingFile = false, message = r.error) }
                    }
                }
            }
        }

        /** The phone has no document picker (rare, some locked-down devices). */
        fun onPickerUnavailable() = _uiState.update { it.copy(message = ConnectionsError.Unknown) }

        fun onFileLabelChanged(v: String) =
            _uiState.update { s ->
                s.fileForm?.let {
                    s.copy(
                        fileForm = it.copy(label = v.take(ConnectionLimits.MAX_FILE_LABEL), error = null),
                    )
                }
                    ?: s
            }

        fun onFileDismissed() = _uiState.update { it.copy(fileForm = null) }

        fun onFileSave() {
            val form = _uiState.value.fileForm ?: return
            if (!form.canSave) return
            _uiState.update { it.copy(fileForm = form.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                when (val r = repository.uploadFile(form.attemptKey, form.file, form.label)) {
                    is ConnectionsResult.Success -> {
                        _uiState.update { it.copy(fileForm = null) }
                        loadFiles()
                    }

                    is ConnectionsResult.Failure -> {
                        _uiState.update { s ->
                            s.copy(
                                fileForm =
                                    s.fileForm?.copy(
                                        isSaving = false,
                                        error = r.error,
                                        attemptKey =
                                            if (r.error == ConnectionsError.Network) {
                                                form.attemptKey
                                            } else {
                                                UUID.randomUUID().toString()
                                            },
                                    ),
                            )
                        }
                    }
                }
            }
        }

        fun onRemoveFileClicked(file: SavedFile) = _uiState.update { it.copy(confirming = PendingRemoval.File(file)) }

        // --- confirming a removal ---

        fun onRemoveDismissed() = _uiState.update { it.copy(confirming = null) }

        fun onRemoveConfirmed() {
            val pending = _uiState.value.confirming ?: return
            _uiState.update { it.copy(confirming = null) }
            when (pending) {
                is PendingRemoval.Login -> forgetLogin(pending.connection.site)
                is PendingRemoval.Secret -> remove(repository::deleteSecret, pending.secret.id, ::loadSecrets)
                is PendingRemoval.File -> remove(repository::deleteFile, pending.file.id, ::loadFiles)
            }
        }

        private fun forgetLogin(site: String) {
            _uiState.update { it.copy(busySites = it.busySites + site) }
            viewModelScope.launch {
                val r = repository.forgetLogin(site)
                _uiState.update {
                    it.copy(busySites = it.busySites - site, message = (r as? ConnectionsResult.Failure)?.error)
                }
                loadConnections()
            }
        }

        /** Removes one item, then reads the list again. "Already gone" is not an error: the list just catches up. */
        private fun remove(
            call: suspend (String) -> ConnectionsResult<Unit>,
            id: String,
            reload: () -> Job,
        ) {
            viewModelScope.launch {
                val r = call(id)
                if (r is ConnectionsResult.Failure && r.error != ConnectionsError.NotFound) {
                    _uiState.update { it.copy(message = r.error) }
                }
                reload()
            }
        }
    }
