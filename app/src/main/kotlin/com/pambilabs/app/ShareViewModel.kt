package com.pambilabs.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.connections.ConnectionLimits
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** What a share turns into: a message typed into a new chat, which the user reads and sends with one tap. */
sealed interface SharePrompt {
    data class Text(
        val text: String,
    ) : SharePrompt

    data class File(
        val label: String,
    ) : SharePrompt
}

data class ShareUiState(
    /** The file being sent to Pambi; empty while its name is still being read. Null when nothing is uploading. */
    val uploading: String? = null,
    /** A share that could not be used, shown once; cleared with [ShareViewModel.onErrorShown]. */
    val error: ConnectionsError? = null,
    /** Ready to open in a chat; cleared with [ShareViewModel.onPromptOpened]. */
    val prompt: SharePrompt? = null,
)

/**
 * "Ask Pambi about this" from another app. Text becomes a message in a new chat. A PDF or photo is first saved to
 * the user's files (Connections > Files, removable there) so Pambi can read it, then the chat asks about it.
 * Nothing is sent to Pambi in a chat until the user taps Send. Shared content is never logged.
 */
@HiltViewModel
class ShareViewModel
    @Inject
    constructor(
        private val connections: ConnectionsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ShareUiState())
        val uiState: StateFlow<ShareUiState> = _uiState.asStateFlow()

        private var upload: Job? = null

        fun onTextShared(text: String) {
            val body = text.trim().take(MAX_TEXT)
            _uiState.update {
                if (body.isEmpty()) {
                    it.copy(error = ConnectionsError.UnsupportedType)
                } else {
                    it.copy(prompt = SharePrompt.Text(body))
                }
            }
        }

        fun onUnsupportedShared() = _uiState.update { it.copy(error = ConnectionsError.UnsupportedType) }

        /**
         * Checks the file's type and size, then uploads it with a label made from [labelFormat] ("Shared: %1$s")
         * and its name, at most 40 characters.
         */
        fun onFileShared(
            uri: String,
            labelFormat: String,
        ) {
            if (_uiState.value.uploading != null) return
            _uiState.update { it.copy(uploading = "", error = null) }
            upload =
                viewModelScope.launch {
                    val file =
                        when (val r = connections.describeFile(uri)) {
                            is ConnectionsResult.Success -> r.value
                            is ConnectionsResult.Failure -> return@launch fail(r.error)
                        }
                    _uiState.update { it.copy(uploading = file.name) }
                    val label = labelFor(labelFormat, file.name.substringBeforeLast('.').ifBlank { file.name })
                    when (val r = connections.uploadFile(UUID.randomUUID().toString(), file, label)) {
                        is ConnectionsResult.Success -> {
                            val saved = r.value.label.ifBlank { label }
                            _uiState.update { it.copy(uploading = null, prompt = SharePrompt.File(saved)) }
                        }

                        is ConnectionsResult.Failure -> {
                            fail(r.error)
                        }
                    }
                }
        }

        /** Stops an upload the user no longer wants. */
        fun onCancel() {
            upload?.cancel()
            _uiState.update { it.copy(uploading = null) }
        }

        fun onPromptOpened() = _uiState.update { it.copy(prompt = null) }

        fun onErrorShown() = _uiState.update { it.copy(error = null) }

        private fun fail(error: ConnectionsError) = _uiState.update { it.copy(uploading = null, error = error) }

        internal companion object {
            /** The longest shared text put into a message. */
            const val MAX_TEXT = 3500

            /** [format] with [name], shortened with "…" so the whole label fits the backend's 40 characters. */
            fun labelFor(
                format: String,
                name: String,
            ): String {
                val max = ConnectionLimits.MAX_FILE_LABEL
                val full = format.format(name.trim())
                if (full.length <= max) return full
                val room = (max - (full.length - name.trim().length) - 1).coerceAtLeast(1)
                return format.format(name.trim().take(room).trimEnd() + "…").take(max)
            }
        }
    }
