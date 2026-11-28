package com.pambilabs.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionLimits
import com.pambilabs.core.data.connections.ConnectionLinks
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.connections.LinkOutcome
import com.pambilabs.core.data.connections.LinkResult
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

/** A field of [SecretForm] that must be filled in before saving. */
enum class SecretFormProblem { NoName, NoPassword }

/**
 * Adding a saved password: a name, an optional username (or email or phone) and the password. The username and
 * password are held only while the sheet is open.
 */
data class SecretForm(
    val name: String = "",
    val username: String = "",
    val password: String = "",
    val showPassword: Boolean = false,
    val isSaving: Boolean = false,
    val error: ConnectionsError? = null,
    /** Fields the user left empty, shown once they tap Save. */
    val problems: Set<SecretFormProblem> = emptySet(),
    /** Kept for a retry after no answer, so the backend does not save it twice; new after any other answer. */
    val attemptKey: String = UUID.randomUUID().toString(),
) {
    val canSave: Boolean get() = name.isNotBlank() && password.isNotEmpty() && !isSaving

    /** What is missing, before anything is sent. */
    val missing: Set<SecretFormProblem>
        get() =
            buildSet {
                if (name.isBlank()) add(SecretFormProblem.NoName)
                if (password.isEmpty()) add(SecretFormProblem.NoPassword)
            }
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

    /** Disconnecting a mail account: revokes Pambi's access and deletes every bill found in the mail. */
    data class Mail(
        val connection: Connection,
    ) : PendingRemoval
}

/** Something that went right (or how a sign-in ended), shown once like [ConnectionsUiState.message]. */
enum class ConnectionsNotice { MailConnected, MailDenied, MailExpired, MailFailed, MailDisconnected }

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
    /** Shown once and then cleared with [ConnectionsViewModel.onNoticeShown]. */
    val notice: ConnectionsNotice? = null,
    /** A provider's sign-in page to open in a browser tab, once; cleared with [ConnectionsViewModel.onAuthPageOpened]. */
    val authUrl: String? = null,
    /** The site whose details the screen should open (after a sign-in came back), once. */
    val openSite: String? = null,
)

@HiltViewModel
class ConnectionsViewModel
    @Inject
    constructor(
        private val repository: ConnectionsRepository,
        private val links: ConnectionLinks,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ConnectionsUiState())
        val uiState: StateFlow<ConnectionsUiState> = _uiState.asStateFlow()

        private var loads: List<Job> = emptyList()

        /** A connect attempt's key per site, kept after no answer so a second tap is not a second start. */
        private val connectKeys = mutableMapOf<String, String>()

        init {
            viewModelScope.launch {
                links.result.collect { result -> if (result != null) onLinkResult(result) }
            }
        }

        /** A provider sign-in came back through the App Link: say how it went, open its details, read the list. */
        private fun onLinkResult(result: LinkResult) {
            links.consume(result)
            val notice =
                when (result.outcome) {
                    LinkOutcome.Connected -> ConnectionsNotice.MailConnected
                    LinkOutcome.Denied -> ConnectionsNotice.MailDenied
                    LinkOutcome.Expired -> ConnectionsNotice.MailExpired
                    LinkOutcome.Failed -> ConnectionsNotice.MailFailed
                }
            _uiState.update { it.copy(notice = notice, openSite = result.site) }
            loadConnections()
        }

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

        fun onNoticeShown() = _uiState.update { it.copy(notice = null) }

        fun onOpenSiteHandled() = _uiState.update { it.copy(openSite = null) }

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
            when {
                connection.isMail && connection.isLinked -> {
                    _uiState.update { it.copy(confirming = PendingRemoval.Mail(connection)) }
                }

                connection.isWebSite && connection.hasLogin -> {
                    _uiState.update { it.copy(confirming = PendingRemoval.Login(connection)) }
                }
            }
        }

        // --- mail accounts (Gmail) ---

        /**
         * Asks the backend for the provider's sign-in page and hands it to the screen to open in a browser tab.
         * The user signs in and allows read-only access there, on Google's own page; the result comes back as an
         * App Link, and the list is read again when the app comes back to the front in any case.
         */
        fun onConnectMail(connection: Connection) {
            val site = connection.site
            if (!connection.isMail || site in _uiState.value.busySites) return
            val key = connectKeys.getOrPut(site) { UUID.randomUUID().toString() }
            _uiState.update { it.copy(busySites = it.busySites + site) }
            viewModelScope.launch {
                val r = repository.startConnect(site, key)
                if (r !is ConnectionsResult.Failure || r.error != ConnectionsError.Network) connectKeys.remove(site)
                when (r) {
                    is ConnectionsResult.Success -> {
                        _uiState.update { it.copy(busySites = it.busySites - site, authUrl = r.value) }
                    }

                    is ConnectionsResult.Failure -> {
                        // Already connected (another phone, or a second tap) is not an error: the list catches up.
                        val shown = r.error.takeIf { it != ConnectionsError.AlreadyConnected }
                        _uiState.update { it.copy(busySites = it.busySites - site, message = shown) }
                        if (shown == null) loadConnections()
                    }
                }
            }
        }

        fun onAuthPageOpened() = _uiState.update { it.copy(authUrl = null) }

        /** No browser could open the sign-in page. */
        fun onAuthPageFailed() = _uiState.update { it.copy(authUrl = null, message = ConnectionsError.NoBrowser) }

        /** Turns the daily bill check on or off. The switch moves at once and goes back if the backend refuses. */
        fun onBillWatchChanged(
            connection: Connection,
            on: Boolean,
        ) {
            val site = connection.site
            if (!connection.isLinked || connection.mail == null || site in _uiState.value.busySites) return
            _uiState.update {
                it.copy(
                    busySites = it.busySites + site,
                    connections = it.connections.replace(site) { c -> c.withBillWatch(on) },
                )
            }
            viewModelScope.launch {
                when (val r = repository.setBillWatch(site, on)) {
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
                                connections = it.connections.replace(site) { c -> c.withBillWatch(!on) },
                                message = r.error,
                            )
                        }
                    }
                }
            }
        }

        private fun Connection.withBillWatch(on: Boolean): Connection = copy(mail = mail?.copy(billWatch = on))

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

        fun onSecretNameChanged(v: String) =
            editSecret {
                it.copy(
                    name = v.take(ConnectionLimits.MAX_SECRET_NAME),
                    problems =
                        it.problems - SecretFormProblem.NoName,
                )
            }

        fun onSecretUsernameChanged(v: String) =
            editSecret { it.copy(username = v.take(ConnectionLimits.MAX_SECRET_USERNAME)) }

        fun onSecretPasswordChanged(v: String) =
            editSecret {
                it.copy(
                    password = v.take(ConnectionLimits.MAX_SECRET_PASSWORD),
                    problems = it.problems - SecretFormProblem.NoPassword,
                )
            }

        fun onSecretShowPasswordToggled() = editSecret { it.copy(showPassword = !it.showPassword) }

        fun onSecretDismissed() = _uiState.update { it.copy(secretForm = null) }

        private fun editSecret(change: (SecretForm) -> SecretForm) =
            _uiState.update { s -> s.secretForm?.let { s.copy(secretForm = change(it).copy(error = null)) } ?: s }

        /**
         * Checks the form before the biometric prompt, so the user is not asked to confirm a save that cannot
         * happen. Marks what is missing and returns false; true when the form can be saved.
         */
        fun checkSecretForm(): Boolean {
            val form = _uiState.value.secretForm ?: return false
            if (form.isSaving) return false
            val missing = form.missing
            if (missing.isNotEmpty()) {
                _uiState.update { s -> s.copy(secretForm = s.secretForm?.copy(problems = missing)) }
                return false
            }
            return true
        }

        fun onSecretSave() {
            val form = _uiState.value.secretForm ?: return
            if (!checkSecretForm()) return
            _uiState.update { it.copy(secretForm = form.copy(isSaving = true, error = null, showPassword = false)) }
            viewModelScope.launch {
                when (val r = repository.addSecret(form.attemptKey, form.name, form.username, form.password)) {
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
                is PendingRemoval.Mail -> forgetLogin(pending.connection.site, ConnectionsNotice.MailDisconnected)
                is PendingRemoval.Secret -> remove(repository::deleteSecret, pending.secret.id, ::loadSecrets)
                is PendingRemoval.File -> remove(repository::deleteFile, pending.file.id, ::loadFiles)
            }
        }

        private fun forgetLogin(
            site: String,
            done: ConnectionsNotice? = null,
        ) {
            _uiState.update { it.copy(busySites = it.busySites + site) }
            viewModelScope.launch {
                val r = repository.forgetLogin(site)
                _uiState.update {
                    it.copy(
                        busySites = it.busySites - site,
                        message = (r as? ConnectionsResult.Failure)?.error,
                        notice = if (r is ConnectionsResult.Success) done ?: it.notice else it.notice,
                    )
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
