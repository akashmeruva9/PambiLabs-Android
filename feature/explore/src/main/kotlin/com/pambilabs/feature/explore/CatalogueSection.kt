package com.pambilabs.feature.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** "What Pambi can do": the new ones first, then category chips and a grid of everything. */
internal fun LazyListScope.catalogue(
    today: LocalDate,
    category: WorkflowCategory?,
    onCategory: (WorkflowCategory?) -> Unit,
    onOpen: (Workflow) -> Unit,
) {
    item(key = "catalogue-title") {
        Column {
            GroupTitle(stringResource(R.string.explore_catalogue_title), modifier = Modifier.padding(top = 12.dp))
        }
    }
    val fresh = CATALOGUE.filter { it.available && it.isNew(today) }.sortedByDescending { it.addedOn }
    if (fresh.isNotEmpty()) {
        item(key = "catalogue-new") { NewStrip(fresh, onOpen) }
    }
    item(key = "catalogue-filters") { CategoryChips(category, onCategory) }
    // Available ones first within the chosen category; app-only ones at the end, greyed.
    val shown =
        CATALOGUE
            .filter { category == null || it.category == category }
            .sortedBy { !it.available }
    item(key = "catalogue-grid-${category?.name ?: "all"}") { WorkflowGrid(shown, today, onOpen) }
}

@Composable
private fun NewStrip(
    workflows: List<Workflow>,
    onOpen: (Workflow) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .horizontalScroll(rememberScrollState()),
    ) {
        workflows.forEach { w ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier =
                    Modifier
                        .width(228.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClick = { onOpen(w) }),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(w.icon, size = 36.dp, accent = true)
                        Spacer(Modifier.weight(1f))
                        Badge(stringResource(R.string.explore_badge_new), accent = true)
                    }
                    Text(
                        stringResource(w.title),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        stringResource(w.summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryChips(
    selected: WorkflowCategory?,
    onSelect: (WorkflowCategory?) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
    ) {
        ChoicePill(stringResource(R.string.explore_filter_all), selected == null, onClick = { onSelect(null) })
        WorkflowCategory.entries.forEach { c ->
            ChoicePill(stringResource(c.label), selected == c, onClick = { onSelect(if (selected == c) null else c) })
        }
    }
}

/** Two columns; one at very large font sizes, so titles are never cut to a word. */
@Composable
private fun WorkflowGrid(
    workflows: List<Workflow>,
    today: LocalDate,
    onOpen: (Workflow) -> Unit,
) {
    val columns = if (LocalDensity.current.fontScale >= LARGE_FONT) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        workflows.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            ) {
                row.forEach { w ->
                    WorkflowCard(w, w.isNew(today), onOpen, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private const val LARGE_FONT = 1.5f

@Composable
private fun WorkflowCard(
    workflow: Workflow,
    isNew: Boolean,
    onOpen: (Workflow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val available = workflow.available
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (available) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = { onOpen(workflow) }),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(workflow.icon, size = 36.dp, faded = !available)
                Spacer(Modifier.weight(1f))
                when {
                    !available -> Badge(stringResource(R.string.explore_badge_not_yet), accent = false)
                    isNew -> Badge(stringResource(R.string.explore_badge_new), accent = true)
                }
            }
            Text(
                stringResource(workflow.title),
                style = MaterialTheme.typography.titleSmall,
                color =
                    if (available) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                stringResource(workflow.summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(workflow.icon, size = 52.dp, accent = workflow.available, faded = !workflow.available)
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(workflow.category.label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!workflow.available) {
                            Badge(stringResource(R.string.explore_badge_not_yet), accent = false)
                        } else if (workflow.isNew(today)) {
                            Badge(stringResource(R.string.explore_badge_new), accent = true)
                        }
                    }
                }
            }
            Text(stringResource(workflow.details), style = MaterialTheme.typography.bodyLarge)
            if (!workflow.available || example == null) {
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.explore_close))
                }
                return@Column
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    stringResource(R.string.explore_example_label).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("“$example”", style = MaterialTheme.typography.titleMedium)
            }
            InfoNote(stringResource(R.string.explore_workflow_review_note))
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
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(ExploreIcons.Chat, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.explore_try_now), modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = { onMakeRoutine(title, example) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(ExploreIcons.Repeat, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.explore_make_routine), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
