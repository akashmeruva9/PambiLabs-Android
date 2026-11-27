package com.pambilabs.feature.family.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.AcceptedProposal
import com.pambilabs.core.data.family.FamilyProposal
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleNote
import com.pambilabs.core.designsystem.SimpleScreen
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.SimpleTopBar
import com.pambilabs.feature.family.Busy
import com.pambilabs.feature.family.EmptyState
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.message
import com.pambilabs.feature.family.scheduleText
import com.pambilabs.feature.family.text
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class SuggestionUiState(
    val loading: Boolean = true,
    val pending: List<FamilyProposal> = emptyList(),
    val busy: Boolean = false,
    /** What happened to the last answer, shown until the next one. */
    val result: UiText? = null,
    val problem: UiText? = null,
    /** A suggested job started in this chat; open it once. */
    val openChat: String? = null,
) {
    val current: FamilyProposal? get() = pending.firstOrNull()
}

/** A job a helper suggested, read aloud. Yes makes it the owner's own; each run still stops for the owner to check. */
@HiltViewModel
class SuggestionViewModel
    @Inject
    constructor(
        private val family: FamilyRepository,
        private val speaker: LocalSpeaker,
    ) : ViewModel() {
        private val state = MutableStateFlow(SuggestionUiState())
        val uiState: StateFlow<SuggestionUiState> = state.asStateFlow()

        init {
            viewModelScope.launch {
                when (val r = family.pendingProposals()) {
                    is FamilyResult.Success -> state.update { it.copy(loading = false, pending = r.value) }
                    is FamilyResult.Failure -> state.update { it.copy(loading = false, problem = r.error.message()) }
                }
            }
        }

        fun onYes() = answer(yes = true)

        fun onNo() = answer(yes = false)

        private fun answer(yes: Boolean) {
            val p = state.value.current ?: return
            if (state.value.busy) return
            speaker.stop()
            state.update { it.copy(busy = true, problem = null) }
            viewModelScope.launch {
                if (yes) {
                    when (val r = family.acceptProposal(p.id)) {
                        is FamilyResult.Success -> {
                            val chat = (r.value as? AcceptedProposal.TaskStarted)?.chatId
                            state.update {
                                it.copy(
                                    busy = false,
                                    pending = it.pending.drop(1),
                                    result = text(R.string.suggest_yes_done),
                                    openChat = chat,
                                )
                            }
                        }

                        is FamilyResult.Failure -> {
                            state.update { it.copy(busy = false, problem = r.error.message()) }
                        }
                    }
                } else {
                    when (val r = family.declineProposal(p.id)) {
                        is FamilyResult.Success -> {
                            state.update {
                                it.copy(
                                    busy = false,
                                    pending = it.pending.drop(1),
                                    result = text(R.string.suggest_no_done),
                                )
                            }
                        }

                        is FamilyResult.Failure -> {
                            state.update { it.copy(busy = false, problem = r.error.message()) }
                        }
                    }
                }
            }
        }

        fun onChatOpened() = state.update { it.copy(openChat = null) }

        fun speak(
            words: String,
            locale: Locale,
        ) = speaker.speak(words, locale)

        override fun onCleared() = speaker.stop()
    }

@Composable
fun SuggestionRoute(
    onOpenChat: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SuggestionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val spoken = state.current?.let { suggestionSpeech(it) }
    LaunchedEffect(state.current?.id) { spoken?.let { viewModel.speak(it, locale) } }
    LaunchedEffect(state.openChat) {
        state.openChat?.let {
            viewModel.onChatOpened()
            onOpenChat(it)
        }
    }
    PambiSimpleTheme {
        SuggestionScreen(
            state = state,
            onYes = viewModel::onYes,
            onNo = viewModel::onNo,
            onReadAgain = { spoken?.let { viewModel.speak(it, locale) } },
            onBack = onBack,
            modifier = modifier,
        )
    }
}

@Composable
private fun suggestionSpeech(p: FamilyProposal): String {
    val from = p.from.ifBlank { stringResource(R.string.family_someone) }
    val schedule = p.schedule?.let { scheduleText(it).asString() }
    return listOfNotNull(
        stringResource(R.string.suggest_says, from, p.title),
        p.prompt,
        schedule,
        stringResource(R.string.suggest_promise),
    ).joinToString(" ")
}

@Composable
internal fun SuggestionScreen(
    state: SuggestionUiState,
    onYes: () -> Unit,
    onNo: () -> Unit,
    onReadAgain: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = state.current
    val bottom: (@Composable ColumnScope.() -> Unit)? =
        when {
            state.loading -> {
                null
            }

            p == null -> {
                { SimpleButton(stringResource(R.string.family_done), onClick = onBack) }
            }

            else -> {
                {
                    SimpleButton(
                        stringResource(R.string.suggest_yes),
                        onClick = onYes,
                        enabled = !state.busy,
                        tone = SimpleButtonTone.Go,
                        icon = PambiIcons.Check,
                    )
                    SimpleButton(
                        stringResource(R.string.suggest_no),
                        onClick = onNo,
                        enabled = !state.busy,
                        tone = SimpleButtonTone.Neutral,
                        icon = PambiIcons.Close,
                    )
                }
            }
        }
    SimpleScreen(
        modifier = modifier,
        top = {
            SimpleTopBar(
                title = stringResource(R.string.suggest_title),
                backLabel = stringResource(R.string.family_back),
                onBack = onBack,
            )
        },
        bottom = bottom,
    ) {
        state.result?.let {
            SimpleNote(
                it.asString(),
                icon = PambiIcons.Check,
                tone = SimpleTone.Safe,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        state.problem?.let {
            SimpleNote(
                it.asString(),
                icon = PambiIcons.Warning,
                tone = SimpleTone.Danger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        when {
            state.loading -> {
                Busy(stringResource(R.string.family_loading), icon = PambiIcons.Idea)
            }

            p == null -> {
                EmptyState(stringResource(R.string.suggest_none), icon = PambiIcons.Idea)
            }

            else -> {
                val from = p.from.ifBlank { stringResource(R.string.family_someone) }
                SimpleCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SimpleIconCircle(PambiIcons.Idea, tone = SimpleTone.Accent)
                        Text(
                            stringResource(R.string.suggest_from, from),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                    Text(
                        p.title,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(p.prompt, style = MaterialTheme.typography.bodyLarge)
                    p.schedule?.let {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                PambiIcons.Repeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp).size(26.dp),
                            )
                            Text(
                                scheduleText(it).asString(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                    SimpleButton(
                        stringResource(R.string.link_read_again),
                        onClick = onReadAgain,
                        tone = SimpleButtonTone.Neutral,
                        icon = PambiIcons.Replay,
                        compact = true,
                    )
                }
                SimpleNote(
                    stringResource(R.string.suggest_promise),
                    icon = PambiIcons.Shield,
                    tone = SimpleTone.Safe,
                )
            }
        }
    }
}
