package com.pambilabs.feature.family

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.SimpleDivider
import com.pambilabs.core.designsystem.SimpleGroup
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleSwitchRow
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.simpleToneColor
import com.pambilabs.core.designsystem.simpleToneContainer

// Small pieces shared by the family screens, so every screen reads the same: sentence-case section labels, soft
// status chips, one icon per scope and the owner's checklist of what is shared.

/** The icon for a scope, the same on every screen. */
fun scopeIcon(scope: String): ImageVector =
    when (scope) {
        FamilyScopes.DIGEST -> PambiIcons.Article
        FamilyScopes.ALERTS_SCAM -> PambiIcons.Shield
        FamilyScopes.ALERTS_TASK_FAILED -> PambiIcons.Warning
        FamilyScopes.ALERTS_HELP -> PambiIcons.Help
        FamilyScopes.SUGGEST -> PambiIcons.Idea
        FamilyScopes.TASK_DETAILS -> PambiIcons.Eye
        FamilyScopes.INACTIVITY -> PambiIcons.Schedule
        FamilyScopes.SHARE_ADDRESSES -> PambiIcons.Place
        FamilyScopes.SOS -> PambiIcons.Call
        else -> PambiIcons.Check
    }

/**
 * The owner's checklist of what [helper] can see: one row per scope, each with its own switch. Emergency (SOS) is
 * always last and always on. Rows the app cannot turn on yet are greyed with a note.
 */
@Composable
internal fun ScopeChecklist(
    scopes: List<String>,
    checked: Set<String>,
    helper: String,
    enabled: Boolean,
    onToggle: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = scopes.filter { it != FamilyScopes.SOS && scopeItem(it, helper) != null }
    SimpleGroup(modifier = modifier) {
        shown.forEach { scope ->
            val item = scopeItem(scope, helper) ?: return@forEach
            val notYet = scope in FamilyScopes.NOT_YET
            SimpleSwitchRow(
                title = item.title.asString(),
                detail = if (notYet) stringResource(R.string.link_scope_not_yet) else item.detail.asString(),
                checked = scope in checked,
                enabled = enabled && !notYet,
                onCheckedChange = { onToggle(scope, it) },
                icon = scopeIcon(scope),
            )
            SimpleDivider()
        }
        val sos = scopeItem(FamilyScopes.SOS, helper)
        if (sos != null) {
            SimpleSwitchRow(
                title = sos.title.asString(),
                detail = sos.detail.asString(),
                checked = true,
                enabled = false,
                onCheckedChange = {},
                icon = scopeIcon(FamilyScopes.SOS),
            )
        }
    }
}

/** A section label for the standard (helper) screens: sentence case, muted, a heading for TalkBack. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A soft status chip: a dot of the tone's colour and a short phrase on its tint. Colour is never the only signal. */
@Composable
internal fun StatusChip(
    text: String,
    tone: SimpleTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val color = simpleToneColor(tone)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .clip(RoundedCornerShape(50))
                .background(simpleToneContainer(tone))
                .padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        } else {
            Row(Modifier.size(7.dp).clip(CircleShape).background(color)) {}
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** A designed wait: an icon in a soft circle, one line, and a slim progress bar instead of a bare spinner. */
@Composable
internal fun Busy(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = PambiIcons.Schedule,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 40.dp),
    ) {
        SimpleIconCircle(icon, tone = SimpleTone.Accent, size = 72.dp)
        Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(0.5f).clip(RoundedCornerShape(50)),
            trackColor = simpleToneContainer(SimpleTone.Neutral),
        )
    }
}

/** A designed empty state: an icon in a soft circle and one sentence. */
@Composable
internal fun EmptyState(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
    ) {
        SimpleIconCircle(icon, size = 72.dp)
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** One plain card that groups rows. The only container level on these screens. */
@Composable
internal fun FamilyGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
internal fun FamilyDivider(start: Dp = 68.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = start, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/** A short line with a toned icon on a soft tint: problems, notices, states. */
@Composable
internal fun FamilyNote(
    text: String,
    icon: ImageVector,
    tone: SimpleTone,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(simpleToneContainer(tone))
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint =
                if (tone ==
                    SimpleTone.Neutral
                ) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    simpleToneColor(tone)
                },
            modifier = Modifier.padding(top = 1.dp).size(20.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}
