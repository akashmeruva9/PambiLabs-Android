package com.pambilabs.feature.family.helper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyTaskState
import com.pambilabs.core.data.family.HelperTask
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.feature.family.FamilyDivider
import com.pambilabs.feature.family.FamilyGroup
import com.pambilabs.feature.family.FamilyNote
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.StatusChip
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 32.dp),
        ) {
            state.problem?.let { FamilyNote(it.asString(), PambiIcons.Warning, SimpleTone.Danger) }
            if (state.loading) {
                Text(
                    stringResource(R.string.family_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val task = state.task ?: return@Column
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    task.category.noun().asString(),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                StatusChip(
                    taskStatePhrase(task.state, parent, null).asString(),
                    when (task.state) {
                        FamilyTaskState.Succeeded -> SimpleTone.Safe
                        FamilyTaskState.Failed -> SimpleTone.Danger
                        FamilyTaskState.WaitingApproval, FamilyTaskState.WaitingUser -> SimpleTone.Caution
                        else -> SimpleTone.Neutral
                    },
                )
                task.goal?.let { goal ->
                    Text(
                        stringResource(R.string.parent_goal_quoted, goal),
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            val quote = task.quote
            FamilyGroup {
                if (quote != null && quote.total.isNotBlank()) {
                    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
                        Text(
                            stringResource(R.string.help_task_total),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(quote.total, style = MaterialTheme.typography.displaySmall)
                        if (quote.title.isNotBlank()) {
                            Text(quote.title, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    FamilyDivider(start = 16.dp)
                } else if (quote != null && quote.title.isNotBlank()) {
                    Text(
                        quote.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                    FamilyDivider(start = 16.dp)
                }
                val rows =
                    buildList {
                        task.site?.let { add(R.string.help_task_site to it) }
                        quote?.let { q ->
                            if (q.seller.isNotBlank()) add(R.string.help_task_seller to q.seller)
                            if (q.details.isNotBlank()) add(R.string.help_task_details to q.details)
                            if (q.payment.isNotBlank()) add(R.string.help_task_payment to q.payment)
                            if (q.cancellation.isNotBlank()) add(R.string.help_task_cancellation to q.cancellation)
                        }
                    }
                rows.forEachIndexed { i, (label, value) ->
                    if (i > 0) FamilyDivider(start = 16.dp)
                    Detail(stringResource(label), value)
                }
            }
            // Deliberately no Approve or Pay button: only the parent can approve, in their own app.
            FamilyNote(stringResource(R.string.help_task_only_parent, parent), PambiIcons.Lock, SimpleTone.Neutral)
            Text(
                stringResource(R.string.help_task_reply_hint, parent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** One fact as a row: the label muted at the start, the value at the end. */
@Composable
private fun Detail(
    label: String,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f).padding(start = 12.dp),
        )
    }
}
