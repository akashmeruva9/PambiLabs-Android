package com.pambilabs.feature.explore

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiFilterPill
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiSearchField
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiTag
import java.time.LocalDate

/** The Discover half: search everything Pambi can do, filter by category, and open one for its details. */
internal fun LazyListScope.discoverTab(
    state: ExploreUiState,
    actions: ExploreActions,
    onOpen: (Workflow) -> Unit,
) {
    item(key = "discover-search") {
        PambiSearchField(
            query = state.catalogueQuery,
            onQuery = actions.onCatalogueQuery,
            placeholder = stringResource(R.string.explore_search_catalogue),
            clearLabel = stringResource(R.string.explore_search_clear),
        )
    }
    item(key = "discover-filters") { CategoryFilters(state.category, actions.onCategory) }
    if (state.category == null && scamMatches(state.catalogueQuery, SCAM_KEYWORDS)) {
        item(key = "discover-safety") { SafetySection(actions.onCheckScam) }
    }
    item(key = "discover-sections") {
        val context = LocalContext.current
        val sections = discoverSections(state.today, state.category, state.catalogueQuery, context::getString)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sections.isEmpty()) NoMatch(state.catalogueQuery, actions.onTry)
            sections.forEach { (section, workflows) ->
                PambiSectionHeader(
                    when (section) {
                        DiscoverSection.New -> stringResource(R.string.explore_group_new)
                        is DiscoverSection.Category -> stringResource(section.category.label)
                    },
                    count = workflows.size,
                )
                PambiGroupedCard {
                    workflows.forEachIndexed { i, w ->
                        WorkflowRow(
                            workflow = w,
                            showNew = section != DiscoverSection.New && w.available && w.isNew(state.today),
                            last = i == workflows.lastIndex,
                            onOpen = onOpen,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryFilters(
    selected: WorkflowCategory?,
    onSelect: (WorkflowCategory?) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
    ) {
        PambiFilterPill(
            stringResource(R.string.explore_filter_all),
            selected == null,
            onClick = { onSelect(null) },
            role = Role.RadioButton,
        )
        WorkflowCategory.entries.forEach { c ->
            PambiFilterPill(
                stringResource(c.label),
                selected == c,
                onClick = { onSelect(if (selected == c) null else c) },
                role = Role.RadioButton,
            )
        }
    }
}

@Composable
private fun WorkflowRow(
    workflow: Workflow,
    showNew: Boolean,
    last: Boolean,
    onOpen: (Workflow) -> Unit,
) {
    PambiListRow(
        title = stringResource(workflow.title),
        subtitle = stringResource(workflow.summary),
        onClick = { onOpen(workflow) },
        leading = { PambiIconAvatar(workflow.icon, size = 40.dp, faded = !workflow.available) },
        muted = !workflow.available,
        last = last,
        titleMaxLines = 2,
    ) {
        when {
            !workflow.available -> PambiTag(stringResource(R.string.explore_badge_not_yet))
            showNew -> PambiTag(stringResource(R.string.explore_badge_new), accent = true)
        }
    }
}

/** Nothing matches: say so, and offer to ask Pambi in a chat in the user's own words. */
@Composable
private fun NoMatch(
    query: String,
    onTry: (String) -> Unit,
) {
    EmptyMessage(
        ExploreIcons.Search,
        stringResource(R.string.explore_catalogue_no_match, query.trim()),
        stringResource(R.string.explore_catalogue_no_match_body),
    )
    if (query.isNotBlank()) {
        PambiGroupedCard {
            PambiListRow(
                title = stringResource(R.string.explore_ask_pambi, query.trim()),
                onClick = { onTry(query.trim()) },
                leading = { PambiIconAvatar(ExploreIcons.Chat, size = 40.dp, accent = true) },
                last = true,
                titleMaxLines = 2,
            )
        }
    }
}

// --- the details of one workflow ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkflowSheet(
    workflow: Workflow,
    today: LocalDate,
    onDismiss: () -> Unit,
    onTry: (prompt: String) -> Unit,
    onMakeRoutine: (title: String, prompt: String) -> Unit,
) {
    val title = stringResource(workflow.title)
    val example = workflow.example?.let { stringResource(it) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PambiIconAvatar(workflow.icon, size = 52.dp, accent = workflow.available, faded = !workflow.available)
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(workflow.category.label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!workflow.available) {
                            PambiTag(stringResource(R.string.explore_badge_not_yet))
                        } else if (workflow.isNew(today)) {
                            PambiTag(stringResource(R.string.explore_badge_new), accent = true)
                        }
                    }
                }
            }
            PambiGroupedCard {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text(
                        stringResource(R.string.explore_workflow_what).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stringResource(workflow.details), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(workflow.summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (!workflow.available || example == null) {
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.explore_close))
                }
                return@Column
            }
            PambiGroupedCard {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text(
                        stringResource(R.string.explore_example_label).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stringResource(R.string.explore_quoted, example), style = MaterialTheme.typography.titleMedium)
                }
            }
            PambiInfoNote(stringResource(R.string.explore_workflow_review_note))
            if (workflow.isRoutines) {
                Button(
                    onClick = { onMakeRoutine("", example) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(ExploreIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.explore_new_routine), modifier = Modifier.padding(start = 8.dp))
                }
            } else {
                Button(
                    onClick = { onTry(example) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(ExploreIcons.Chat, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.explore_try_it), modifier = Modifier.padding(start = 8.dp))
                }
                PambiGroupedCard {
                    PambiActionRow(
                        icon = ExploreIcons.Repeat,
                        label = stringResource(R.string.explore_make_routine),
                        onClick = { onMakeRoutine(title, example) },
                    )
                }
            }
        }
    }
}

/** Words that find Scam Shield in the Discover search, besides its title. */
private const val SCAM_KEYWORDS = "scam fraud fake spam otp safe safety cyber"

private fun scamMatches(
    query: String,
    keywords: String,
): Boolean {
    val q = query.trim().lowercase()
    return q.isEmpty() || keywords.split(' ').any { it.startsWith(q) || q.contains(it) }
}

/** Scam Shield: check a message, link or screenshot before clicking or paying. Always first in Discover. */
@Composable
private fun SafetySection(onCheckScam: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PambiSectionHeader(stringResource(R.string.explore_group_safety))
        PambiGroupedCard {
            PambiListRow(
                title = stringResource(R.string.explore_scam_title),
                subtitle = stringResource(R.string.explore_scam_subtitle),
                onClick = onCheckScam,
                leading = { PambiIconAvatar(ExploreIcons.Shield, size = 40.dp, accent = true) },
                last = true,
            )
        }
    }
}
