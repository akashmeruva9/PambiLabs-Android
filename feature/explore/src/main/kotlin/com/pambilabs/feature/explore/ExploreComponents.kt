package com.pambilabs.feature.explore

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutinesError

/** An uppercase DM Mono group title, as on the Connections tab. */
@Composable
internal fun GroupTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp),
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing?.invoke()
    }
}

/** A rounded group with a hairline border, like a settings list. */
@Composable
internal fun Grouped(
    modifier: Modifier = Modifier,
    border: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
internal fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = ExploreIcons.Info,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

/** A pill chip that can be selected; at least 48dp tall to touch. */
@Composable
internal fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .selectable(selected = selected, role = role, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.onSurface else Color.Transparent)
                    .border(1.dp, if (selected) colors.onSurface else colors.outlineVariant, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.surface else colors.onSurface,
            )
        }
    }
}

/** A small uppercase tag: "NEW" in the accent, "NOT YET" in grey. */
@Composable
internal fun Badge(
    text: String,
    accent: Boolean,
) {
    val color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** The first letter of a routine on a calm colour of its own, so the list is easy to scan. */
@Composable
internal fun InitialAvatar(
    name: String,
    size: Dp,
    faded: Boolean = false,
) {
    val color = AvatarColors[Math.floorMod(name.lowercase().hashCode(), AvatarColors.size)]
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (faded) color.copy(alpha = 0.4f) else color),
    ) {
        Text(
            text = name.trim().take(1).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

private val AvatarColors =
    listOf(0xFF3F5E8C, 0xFF6B4F9B, 0xFF2D7D7A, 0xFF8C5A3C, 0xFF5B6B2E, 0xFF8C3F5E).map { Color(it) }

/** An icon on a soft tile, for workflows. */
@Composable
internal fun IconTile(
    icon: ImageVector,
    size: Dp = 40.dp,
    accent: Boolean = false,
    faded: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(if (accent) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHigh),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint =
                when {
                    faded -> colors.onSurfaceVariant.copy(alpha = 0.6f)
                    accent -> colors.primary
                    else -> colors.onSurface
                },
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** How the last run went, as a dot and a word. "Needs you" is the one in orange. */
@Composable
internal fun StatusChip(status: RoutineStatus) {
    val label = status.labelRes() ?: return
    val colors = MaterialTheme.colorScheme
    val (dot, fill, text) =
        when (status) {
            RoutineStatus.NeedsYou -> Triple(colors.primary, colors.primary.copy(alpha = 0.14f), colors.primary)
            RoutineStatus.Running -> Triple(RunningBlue, colors.surfaceContainerHigh, colors.onSurface)
            RoutineStatus.Done -> Triple(DoneGreen, colors.surfaceContainerHigh, colors.onSurface)
            RoutineStatus.Failed -> Triple(colors.error, colors.surfaceContainerHigh, colors.onSurface)
            else -> Triple(colors.onSurfaceVariant, colors.surfaceContainerHigh, colors.onSurfaceVariant)
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
            Modifier
                .clip(CircleShape)
                .background(fill)
                .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = text,
            maxLines = 1,
        )
    }
}

@StringRes
private fun RoutineStatus.labelRes(): Int? =
    when (this) {
        RoutineStatus.Running -> R.string.explore_status_running
        RoutineStatus.NeedsYou -> R.string.explore_status_needs_you
        RoutineStatus.Done -> R.string.explore_status_done
        RoutineStatus.Failed -> R.string.explore_status_failed
        RoutineStatus.Skipped -> R.string.explore_status_skipped
        RoutineStatus.Unknown -> null
    }

private val DoneGreen = Color(0xFF2FB36B)
private val RunningBlue = Color(0xFF4A8CF0)

internal fun Modifier.mirrorInRtl(): Modifier =
    composed {
        if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(scaleX = -1f, scaleY = 1f) else this
    }

@StringRes
internal fun RoutinesError.messageRes(): Int =
    when (this) {
        RoutinesError.Network -> R.string.explore_error_network
        RoutinesError.SignedOut -> R.string.explore_error_signed_out
        RoutinesError.NotFound -> R.string.explore_error_not_found
        RoutinesError.Invalid -> R.string.explore_error_invalid
        RoutinesError.Busy -> R.string.explore_error_busy
        RoutinesError.Full -> R.string.explore_error_full
        RoutinesError.Unknown -> R.string.explore_error_unknown
    }
