package com.pambilabs.feature.family.owner

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleDivider
import com.pambilabs.core.designsystem.SimpleGroup
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleNote
import com.pambilabs.core.designsystem.SimpleScreen
import com.pambilabs.core.designsystem.SimpleSectionLabel
import com.pambilabs.core.designsystem.SimpleSwitchRow
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.SimpleTopBar
import com.pambilabs.core.designsystem.simpleToneColor
import com.pambilabs.feature.family.Busy
import com.pambilabs.feature.family.EmptyState
import com.pambilabs.feature.family.Helplines
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.ScopeChecklist
import com.pambilabs.feature.family.SignPrompt
import com.pambilabs.feature.family.accessLine
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.rememberDateFormat
import com.pambilabs.feature.family.rememberDateTimeFormat
import com.pambilabs.feature.family.scopeIcon
import com.pambilabs.feature.family.scopeItem
import com.pambilabs.feature.family.scopeLine

/** What the screen does with a helper; the prompt is made by the route, which has the activity. */
class WhoHelpsMeActions(
    val onToggle: (FamilyLink, String, Boolean) -> Unit,
    val onAllow: (FamilyLink, String) -> Unit,
    val onIgnore: (FamilyLink, String) -> Unit,
    val onConfirm: (FamilyLink) -> Unit,
    val onKeep: (FamilyLink) -> Unit,
    val onReconsent: (FamilyLink, Boolean) -> Unit,
    val onRemove: (FamilyLink) -> Unit,
    val onAddHelper: () -> Unit,
    val onBack: () -> Unit,
)

@Composable
fun WhoHelpsMeRoute(
    onAddHelper: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WhoHelpsMeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val title = stringResource(R.string.who_sign_title)
    val subtitle = stringResource(R.string.who_sign_subtitle)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val prompt = { activity?.let { SignPrompt(it, title, subtitle) } }
    PambiSimpleTheme {
        WhoHelpsMeScreen(
            state = state,
            actions =
                WhoHelpsMeActions(
                    onToggle = { link, scope, on -> prompt()?.let { viewModel.onToggle(link, scope, on, it) } },
                    onAllow = { link, scope -> prompt()?.let { viewModel.onAllowRequest(link, scope, it) } },
                    onIgnore = viewModel::onIgnoreRequest,
                    onConfirm = { link -> prompt()?.let { viewModel.onConfirm(link, it) } },
                    onKeep = viewModel::onKeep,
                    onReconsent = viewModel::onReconsent,
                    onRemove = viewModel::onAskRemove,
                    onAddHelper = onAddHelper,
                    onBack = onBack,
                ),
            modifier = modifier,
        )
        state.removing?.let { link ->
            RemoveDialog(
                name = link.displayName(stringResource(R.string.family_someone)),
                tell = state.tellHelper,
                onTell = viewModel::onTellHelperChanged,
                onConfirm = viewModel::onRemoveConfirmed,
                onDismiss = viewModel::onRemoveDismissed,
            )
        }
    }
}

@Composable
internal fun WhoHelpsMeScreen(
    state: WhoHelpsMeUiState,
    actions: WhoHelpsMeActions,
    modifier: Modifier = Modifier,
) {
    SimpleScreen(
        modifier = modifier,
        top = {
            SimpleTopBar(
                title = stringResource(R.string.who_title),
                backLabel = stringResource(R.string.family_back),
                onBack = actions.onBack,
            )
        },
        contentSpacing = 24.dp,
    ) {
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
                Busy(stringResource(R.string.family_loading), icon = PambiIcons.Family)
            }

            state.helpers.isEmpty() -> {
                EmptyState(stringResource(R.string.who_none), icon = PambiIcons.Family)
            }

            else -> {
                state.helpers.forEach { HelperSection(it, state, actions) }
            }
        }
        SimpleButton(
            stringResource(R.string.who_add),
            onClick = actions.onAddHelper,
            tone = SimpleButtonTone.Neutral,
            icon = PambiIcons.PersonAdd,
        )
        Text(
            stringResource(R.string.who_stop_any_time),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Helplines()
    }
}

@Composable
private fun HelperSection(
    link: FamilyLink,
    state: WhoHelpsMeUiState,
    actions: WhoHelpsMeActions,
) {
    val name = link.displayName(stringResource(R.string.family_someone))
    val busy = state.busy == link.id
    val date = rememberDateFormat()
    val dateTime = rememberDateTimeFormat()
    val status =
        when (link.state) {
            LinkState.Active -> {
                link.acceptedAt?.let { stringResource(R.string.who_since, date(it)) }
                    ?: stringResource(R.string.who_active)
            }

            LinkState.Pending -> {
                stringResource(R.string.who_pending)
            }

            LinkState.CoolingOff -> {
                if (link.confirmDue(state.now)) {
                    stringResource(R.string.who_confirm_due, name)
                } else {
                    link.coolingUntil?.let { stringResource(R.string.who_cooling_until, name, date(it)) }
                        ?: stringResource(R.string.who_cooling, name)
                }
            }

            else -> {
                stringResource(R.string.who_pending)
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            PambiBrandAvatar(name, 64.dp)
            Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                link.other.phoneLast4?.let {
                    Text(
                        stringResource(R.string.who_phone_ending, it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        StatusLine(status, if (link.state == LinkState.Active) SimpleTone.Safe else SimpleTone.Caution)

        if (link.undoOpen(state.now)) {
            SimpleCard {
                Text(stringResource(R.string.simple_undo_title, name), style = MaterialTheme.typography.bodyLarge)
                SimpleButton(
                    stringResource(R.string.simple_undo_keep),
                    onClick = { actions.onKeep(link) },
                    enabled = !busy,
                    tone = SimpleButtonTone.Neutral,
                    icon = PambiIcons.Check,
                )
                SimpleButton(
                    stringResource(R.string.simple_undo_remove, name),
                    onClick = { actions.onRemove(link) },
                    enabled = !busy,
                    tone = SimpleButtonTone.Quiet,
                )
            }
        }
        if (link.reconsentIsDue(state.now)) {
            SimpleCard(tone = SimpleTone.Caution) {
                Text(stringResource(R.string.who_reconsent, name), style = MaterialTheme.typography.bodyLarge)
                SimpleButton(
                    stringResource(R.string.who_reconsent_keep),
                    onClick = { actions.onReconsent(link, true) },
                    enabled = !busy,
                )
                SimpleButton(
                    stringResource(R.string.who_reconsent_stop, name),
                    onClick = { actions.onReconsent(link, false) },
                    enabled = !busy,
                    tone = SimpleButtonTone.Quiet,
                )
            }
        }
        if (link.confirmDue(state.now)) {
            SimpleButton(
                stringResource(R.string.who_confirm, name),
                onClick = { actions.onConfirm(link) },
                enabled = !busy,
                tone = SimpleButtonTone.Go,
                icon = PambiIcons.Check,
            )
        }

        state.requestsFor(link).forEach { scope ->
            val item = scopeItem(scope, name) ?: return@forEach
            SimpleCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SimpleIconCircle(scopeIcon(scope), tone = SimpleTone.Accent)
                    Text(
                        stringResource(R.string.who_request_short, name, item.title.asString()),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                Text(
                    item.detail.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SimpleButton(
                    stringResource(R.string.who_request_allow),
                    onClick = { actions.onAllow(link, scope) },
                    enabled = !busy,
                    tone = SimpleButtonTone.Neutral,
                    icon = PambiIcons.Check,
                )
                SimpleButton(
                    stringResource(R.string.who_request_ignore),
                    onClick = { actions.onIgnore(link, scope) },
                    tone = SimpleButtonTone.Quiet,
                )
            }
        }

        if (link.state == LinkState.Active) {
            SimpleSectionLabel(stringResource(R.string.who_sees, name), modifier = Modifier.padding(top = 8.dp))
            ScopeChecklist(
                scopes = FamilyScopes.ORDER,
                checked = link.scopes,
                helper = name,
                enabled = !busy,
                onToggle = { scope, on -> actions.onToggle(link, scope, on) },
            )
            SimpleNote(
                stringResource(R.string.who_widen_note),
                icon = PambiIcons.Lock,
                tinted = false,
            )

            SimpleSectionLabel(stringResource(R.string.who_looked_title, name), modifier = Modifier.padding(top = 8.dp))
            val entries = state.access[link.id].orEmpty().take(MAX_ACCESS)
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.who_looked_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            } else {
                SimpleGroup {
                    entries.forEachIndexed { i, e ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics(mergeDescendants = true) {},
                        ) {
                            SimpleIconCircle(PambiIcons.Eye)
                            Column(modifier = Modifier.padding(start = 16.dp)) {
                                Text(accessLine(e).asString(), style = MaterialTheme.typography.bodyLarge)
                                e.at?.let {
                                    Text(
                                        dateTime(it),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (i < entries.lastIndex) SimpleDivider()
                    }
                }
            }
        }
        SimpleButton(
            if (link.state == LinkState.Active) {
                stringResource(R.string.who_remove, name)
            } else {
                stringResource(R.string.who_decline, name)
            },
            onClick = { actions.onRemove(link) },
            enabled = !busy,
            tone = SimpleButtonTone.Danger,
            icon = PambiIcons.Close,
        )
    }
}

/** A status phrase with a small coloured dot; the words carry the meaning, the dot only echoes it. */
@Composable
private fun StatusLine(
    text: String,
    tone: SimpleTone,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(simpleToneColor(tone)),
        )
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

private const val MAX_ACCESS = 5

@Composable
private fun RemoveDialog(
    name: String,
    tell: Boolean,
    onTell: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.who_remove_title, name),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(stringResource(R.string.who_remove_body, name), style = MaterialTheme.typography.bodyLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .toggleable(value = tell, role = Role.Checkbox, onValueChange = onTell),
                ) {
                    Checkbox(checked = tell, onCheckedChange = null)
                    Text(
                        stringResource(R.string.who_remove_tell, name),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                SimpleButton(
                    stringResource(R.string.who_remove_yes, name),
                    onClick = onConfirm,
                    tone = SimpleButtonTone.Urgent,
                )
                SimpleButton(
                    stringResource(R.string.family_cancel),
                    onClick = onDismiss,
                    tone = SimpleButtonTone.Neutral,
                )
            }
        },
        confirmButton = {},
    )
}
