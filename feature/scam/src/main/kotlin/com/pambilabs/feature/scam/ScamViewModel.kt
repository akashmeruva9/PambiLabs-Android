package com.pambilabs.feature.scam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.scam.ScamAudio
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamImage
import com.pambilabs.core.data.scam.ScamRepository
import com.pambilabs.core.data.scam.ScamResult
import com.pambilabs.core.data.scam.ScamSource
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.i18n.LocaleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Where the screen is: typing the message, waiting for Pambi, the verdict, or a problem to recover from. */
enum class ScamPhase { Editing, Checking, Result, Failed }

data class ScamUiState(
    val text: String = "",
    val image: ScamImage? = null,
    val readingImage: Boolean = false,
    val phase: ScamPhase = ScamPhase.Editing,
    val check: ScamCheck? = null,
    val error: ScamError? = null,
    /** The spoken summary is playing. */
    val speaking: Boolean = false,
    val blockGuideOpen: Boolean = false,
) {
    val canCheck: Boolean get() = (text.isNotBlank() || image != null) && !readingImage && phase != ScamPhase.Checking
    val canListen: Boolean get() = check?.audioId != null
}

/**
 * Scam Shield. The user shares or pastes a message or screenshot; Pambi answers with a verdict, the reasons and
 * what to do, and reads the summary out loud when the user has spoken replies on. Nothing is kept on the device:
 * the text, picture and audio live only in this screen's memory.
 */
@HiltViewModel
class ScamViewModel
    @Inject
    internal constructor(
        private val repository: ScamRepository,
        private val images: ScamImageReader,
        private val player: AudioPlayer,
        private val speakReplies: SpeakReplies,
        private val locales: LocaleManager,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ScamUiState())
        val uiState: StateFlow<ScamUiState> = _uiState.asStateFlow()

        private var source = ScamSource.Manual
        private var startedShare = false

        // Kept while the same input is retried, so a retry after no answer is the same request to the backend.
        private var idempotencyKey: String? = null
        private var audio: ScamAudio? = null
        private var speech: Job? = null

        fun onTextChanged(text: String) {
            idempotencyKey = null
            _uiState.update { it.copy(text = text) }
        }

        fun onImagePicked(uri: String) {
            idempotencyKey = null
            _uiState.update { it.copy(readingImage = true) }
            viewModelScope.launch {
                val image = images.read(uri)
                _uiState.update {
                    if (image == null) {
                        it.copy(readingImage = false, phase = ScamPhase.Failed, error = ScamError.BadImage)
                    } else {
                        it.copy(readingImage = false, image = image)
                    }
                }
            }
        }

        fun onImageRemoved() {
            idempotencyKey = null
            _uiState.update { it.copy(image = null) }
        }

        /** What another app shared with Pambi. Checked at once: the user already asked by sharing. Once only. */
        fun onShared(
            text: String?,
            imageUri: String?,
        ) {
            if (startedShare) return
            startedShare = true
            source = ScamSource.ShareSheet
            _uiState.update { it.copy(text = text.orEmpty().take(MAX_TEXT)) }
            viewModelScope.launch {
                if (imageUri != null) {
                    _uiState.update { it.copy(readingImage = true) }
                    val image = images.read(imageUri)
                    _uiState.update { it.copy(readingImage = false, image = image) }
                    if (image == null && text.isNullOrBlank()) {
                        _uiState.update { it.copy(phase = ScamPhase.Failed, error = ScamError.BadImage) }
                        return@launch
                    }
                }
                if (_uiState.value.canCheck) check()
            }
        }

        fun onCheck() {
            if (!_uiState.value.canCheck) return
            viewModelScope.launch { check() }
        }

        fun onRetry() = onCheck()

        /** Back to an empty form, for the next message. */
        fun onCheckAnother() {
            stopSpeaking()
            idempotencyKey = null
            audio = null
            source = ScamSource.Manual
            _uiState.value = ScamUiState()
        }

        /** From a problem screen back to the message, to change it. */
        fun onEdit() {
            _uiState.update { it.copy(phase = ScamPhase.Editing, error = null) }
        }

        fun onListen() {
            if (_uiState.value.speaking) {
                stopSpeaking()
                return
            }
            val id = _uiState.value.check?.audioId ?: return
            speech =
                viewModelScope.launch {
                    val clip = audio ?: repository.audio(id)?.also { audio = it } ?: return@launch
                    play(clip)
                }
        }

        fun onBlockGuide(open: Boolean) {
            _uiState.update { it.copy(blockGuideOpen = open) }
        }

        override fun onCleared() {
            player.stop()
        }

        private suspend fun check() {
            val state = _uiState.value
            val key = idempotencyKey ?: UUID.randomUUID().toString().also { idempotencyKey = it }
            stopSpeaking()
            audio = null
            _uiState.update { it.copy(phase = ScamPhase.Checking, error = null, check = null) }
            val speak = runCatching { speakReplies.isEnabled() }.getOrDefault(false)
            val result =
                repository.check(
                    idempotencyKey = key,
                    text = state.text.take(MAX_TEXT),
                    image = state.image,
                    source = source,
                    language = locales.currentLanguage()?.tag,
                    speak = speak,
                )
            when (result) {
                is ScamResult.Success -> {
                    idempotencyKey = null
                    _uiState.update { it.copy(phase = ScamPhase.Result, check = result.value) }
                    // Speak first: the summary plays once by itself, and the Listen button replays it.
                    val id = result.value.audioId
                    if (speak && id != null) {
                        speech =
                            viewModelScope.launch {
                                val clip = repository.audio(id) ?: return@launch
                                audio = clip
                                play(clip)
                            }
                    }
                }

                is ScamResult.Failure -> {
                    // Only a check that may not have reached the server is retried under the same key.
                    if (result.error != ScamError.Network) idempotencyKey = null
                    _uiState.update { it.copy(phase = ScamPhase.Failed, error = result.error) }
                }
            }
        }

        private suspend fun play(clip: ScamAudio) {
            _uiState.update { it.copy(speaking = true) }
            try {
                player.play(clip.bytes, clip.mimeType)
            } finally {
                _uiState.update { it.copy(speaking = false) }
            }
        }

        private fun stopSpeaking() {
            speech?.cancel()
            speech = null
            player.stop()
            _uiState.update { it.copy(speaking = false) }
        }

        private companion object {
            const val MAX_TEXT = 4000
        }
    }
