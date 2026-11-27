package com.pambilabs.feature.family.helper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.HelperTask
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.message
import com.pambilabs.feature.family.noun
import com.pambilabs.feature.family.taskStatePhrase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HelpTaskUiState(
    val loading: Boolean = true,
    val parent: String = "",
    val task: HelperTask? = null,
    val problem: UiText? = null,
)

/** The one task a help request is about, read-only: there is nothing here a helper could approve or sign. */
@HiltViewModel
class HelpTaskViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val family: FamilyRepository,
    ) : ViewModel() {
        private val linkId: String = checkNotNull(savedStateHandle["linkId"])
        private val taskId: String = checkNotNull(savedStateHandle["taskId"])
        private val state = MutableStateFlow(HelpTaskUiState())
        val uiState: StateFlow<HelpTaskUiState> = state.asStateFlow()

        init {
            viewModelScope.launch {
                val link = (family.link(linkId) as? FamilyResult.Success)?.value
                val parent = link?.label?.ifBlank { link.other.name }.orEmpty()
                when (val r = family.helperTask(linkId, taskId)) {
                    is FamilyResult.Success -> {
                        state.update { HelpTaskUiState(loading = false, parent = parent, task = r.value) }
                    }

                    is FamilyResult.Failure -> {
                        state.update { HelpTaskUiState(loading = false, parent = parent, problem = r.error.message()) }
                    }
                }
            }
        }
    }

@Composable
fun HelpTaskRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HelpTaskViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HelpTaskScreen(state, onBack, modifier)
}

@Composable
internal fun HelpTaskScreen(
    state: HelpTaskUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val parent = state.parent.ifBlank { stringResource(R.string.family_parent) }
    Column(modifier = modifier.fillMaxSize()) {
        StandardTopBar(stringResource(R.string.help_task_title, parent), onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            state.problem?.let { PambiInfoNote(it.asString(), accent = true) }
            if (state.loading) {
                Text(
                    stringResource(R.string.family_loading),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val task = state.task ?: return@Column
            PambiInfoNote(
                stringResource(R.string.help_task_only_parent, parent),
                accent = true,
                icon = PambiIcons.Shield,
            )
            PambiGroupedCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        task.category.noun().asString(),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        taskStatePhrase(task.state, parent, null).asString(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    task.goal?.let { goal ->
                        Text(
                            stringResource(R.string.parent_goal_quoted, goal),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    task.site?.let { Detail(stringResource(R.string.help_task_site), it) }
                    task.quote?.let { q ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        if (q.title.isNotBlank()) Text(q.title, style = MaterialTheme.typography.titleMedium)
                        if (q.seller.isNotBlank()) Detail(stringResource(R.string.help_task_seller), q.seller)
                        if (q.total.isNotBlank()) Detail(stringResource(R.string.help_task_total), q.total)
                        if (q.details.isNotBlank()) Detail(stringResource(R.string.help_task_details), q.details)
                        if (q.payment.isNotBlank()) Detail(stringResource(R.string.help_task_payment), q.payment)
                        if (q.cancellation.isNotBlank()) {
                            Detail(stringResource(R.string.help_task_cancellation), q.cancellation)
                        }
                    }
                }
            }
            // Deliberately no Approve or Pay button: only the parent can approve, in their own app.
            Text(stringResource(R.string.help_task_reply_hint, parent), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Detail(
    label: String,
    value: String,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
