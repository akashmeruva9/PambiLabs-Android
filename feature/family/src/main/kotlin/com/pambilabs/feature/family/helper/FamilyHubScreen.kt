package com.pambilabs.feature.family.helper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiListRow
import com.pambilabs.core.designsystem.PambiStatusColors
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.core.designsystem.simpleToneColor
import com.pambilabs.feature.family.FamilyClock
import com.pambilabs.feature.family.FamilyDivider
import com.pambilabs.feature.family.FamilyGroup
import com.pambilabs.feature.family.FamilyNote
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.SectionLabel
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.linkChip
import com.pambilabs.feature.family.message
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class FamilyHubUiState(
    val loading: Boolean = true,
    /** The parents this user helps (role helper), active first, then waiting, then ended. */
    val parents: List<FamilyLink> = emptyList(),
    /** The people who help this user (role owner), live links only. */
    val helpers: List<FamilyLink> = emptyList(),
    /** Unseen alerts per link. */
    val unseen: Map<String, Int> = emptyMap(),
    val problem: UiText? = null,
    val now: Instant = Instant.EPOCH,
)

/** Family, from Settings: both sides of family mode for this person. */
@HiltViewModel
class FamilyHubViewModel
    @Inject
    constructor(
        private val family: FamilyRepository,
        private val events: FamilyEvents,
        private val clock: FamilyClock,
    ) : ViewModel() {
        private val state = MutableStateFlow(FamilyHubUiState(now = clock.now()))
        val uiState: StateFlow<FamilyHubUiState> = state.asStateFlow()

        init {
            refresh()
            viewModelScope.launch { events.changes.collect { refresh() } }
        }

        fun refresh() {
            viewModelScope.launch {
                when (val r = family.links()) {
                    is FamilyResult.Success -> {
                        val order = listOf(LinkState.Active, LinkState.CoolingOff, LinkState.Pending)
                        val parents =
                            r.value
                                .filter { it.role == LinkRole.Helper }
                                .sortedBy { order.indexOf(it.state).let { i -> if (i < 0) order.size else i } }
                        val helpers = r.value.filter { it.role == LinkRole.Owner && it.state.isLive }
                        state.update {
                            it.copy(
                                loading = false,
                                parents = parents,
                                helpers = helpers,
                                problem = null,
                                now = clock.now(),
                            )
                        }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(loading = false, problem = r.error.message()) }
                    }
                }
            }
            viewModelScope.launch {
                val alerts = (family.alerts() as? FamilyResult.Success)?.value ?: return@launch
                state.update { s -> s.copy(unseen = alerts.filter { !it.seen }.groupingBy { it.linkId }.eachCount()) }
            }
        }
    }

class FamilyHubActions(
    val onOpenParent: (String) -> Unit,
    val onAddParent: () -> Unit,
    val onOpenWhoHelpsMe: () -> Unit,
    val onLinkHelper: () -> Unit,
    val onBack: () -> Unit,
)

@Composable
fun FamilyHubRoute(
    actions: FamilyHubActions,
    modifier: Modifier = Modifier,
    viewModel: FamilyHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    FamilyHubScreen(state, actions, modifier)
}

@Composable
internal fun FamilyHubScreen(
    state: FamilyHubUiState,
    actions: FamilyHubActions,
    modifier: Modifier = Modifier,
) {
    val parentFallback = stringResource(R.string.family_parent)
    Column(modifier = modifier.fillMaxSize()) {
        StandardTopBar(null, actions.onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
        ) {
            Text(
                stringResource(R.string.family_title),
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.family_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            state.problem?.let { FamilyNote(it.asString(), PambiIcons.Warning, SimpleTone.Danger) }

            SectionLabel(stringResource(R.string.family_parents_header), modifier = Modifier.padding(top = 12.dp))
            FamilyGroup {
                state.parents.forEach { link ->
                    val name = link.displayName(parentFallback)
                    val unseen = state.unseen[link.id] ?: 0
                    val ended = !link.state.isLive
                    PambiListRow(
                        title = name,
                        subtitle =
                            if (unseen > 0 && !ended) {
                                pluralStringResource(R.plurals.family_new_alerts, unseen, unseen)
                            } else {
                                linkChip(link, name, state.now).asString()
                            },
                        onClick = { actions.onOpenParent(link.id) },
                        leading = { PambiBrandAvatar(name, 44.dp, faded = ended) },
                        dot =
                            when {
                                unseen > 0 && !ended -> MaterialTheme.colorScheme.primary
                                link.state == LinkState.Active -> PambiStatusColors.Ok
                                link.state.isLive -> simpleToneColor(SimpleTone.Caution)
                                else -> null
                            },
                        dotDescription =
                            if (unseen > 0 && !ended) {
                                stringResource(R.string.family_new_alerts_dot)
                            } else {
                                linkChip(link, name, state.now).asString()
                            },
                        muted = ended,
                        last = true,
                    )
                    FamilyDivider(start = 72.dp)
                }
                HubAction(PambiIcons.PersonAdd, stringResource(R.string.family_add_parent), actions.onAddParent)
            }
            if (state.parents.isEmpty() && !state.loading) {
                Text(
                    stringResource(R.string.family_parents_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            SectionLabel(stringResource(R.string.family_helpers_header), modifier = Modifier.padding(top = 12.dp))
            FamilyGroup {
                PambiListRow(
                    title = stringResource(R.string.who_title),
                    subtitle =
                        if (state.helpers.isEmpty()) {
                            stringResource(R.string.family_helpers_none)
                        } else {
                            val someone = stringResource(R.string.family_someone)
                            state.helpers.joinToString(", ") { it.displayName(someone) }
                        },
                    onClick = actions.onOpenWhoHelpsMe,
                    leading = { SimpleIconCircle(PambiIcons.Family, size = 44.dp) },
                    last = true,
                )
                FamilyDivider(start = 72.dp)
                HubAction(PambiIcons.QrScan, stringResource(R.string.family_link_helper), actions.onLinkHelper)
            }
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Icon(
                    PambiIcons.Lock,
                    contentDescription = null,
                    tint = simpleToneColor(SimpleTone.Safe),
                    modifier = Modifier.padding(top = 1.dp).size(18.dp),
                )
                Text(
                    stringResource(R.string.family_never_pay_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}

/** An "add" row at the end of a group: an accent icon in a soft circle and the action in the accent colour. */
@Composable
private fun HubAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        SimpleIconCircle(icon, tone = SimpleTone.Accent, size = 44.dp)
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** The standard (not simple) screen header: a back arrow and a title. */
@Composable
internal fun StandardTopBar(
    title: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                PambiIcons.Back,
                contentDescription = stringResource(R.string.family_back),
                modifier = Modifier.size(24.dp).mirrorInRtl(),
            )
        }
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 4.dp).semantics { heading() },
            )
        }
    }
}
