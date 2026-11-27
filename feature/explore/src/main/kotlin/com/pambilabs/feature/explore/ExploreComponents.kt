package com.pambilabs.feature.explore

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutinesError
import com.pambilabs.core.designsystem.PambiStatusColors

/** A quiet centred message: an icon in a circle, a title and a line, like the Connections tab's empty states. */
@Composable
internal fun EmptyMessage(
    icon: ImageVector,
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
internal fun Loading() {
    val loading = stringResource(R.string.explore_loading)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp).semantics { contentDescription = loading },
    ) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
    }
}

@Composable
internal fun LoadError(
    text: String,
    onRetry: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onRetry, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.explore_retry))
        }
    }
}

/** The colour of a routine's status dot: needs-you orange, running blue, failed red, done green. */
@Composable
internal fun RoutineStatus.dotColor(): Color? =
    when (this) {
        RoutineStatus.NeedsYou -> MaterialTheme.colorScheme.primary
        RoutineStatus.Running -> PambiStatusColors.Active
        RoutineStatus.Done -> PambiStatusColors.Ok
        RoutineStatus.Failed -> MaterialTheme.colorScheme.error
        RoutineStatus.Skipped -> MaterialTheme.colorScheme.outline
        RoutineStatus.Unknown -> null
    }

@StringRes
internal fun RoutineStatus.labelRes(): Int? =
    when (this) {
        RoutineStatus.Running -> R.string.explore_status_running
        RoutineStatus.NeedsYou -> R.string.explore_status_needs_you
        RoutineStatus.Done -> R.string.explore_status_done
        RoutineStatus.Failed -> R.string.explore_status_failed
        RoutineStatus.Skipped -> R.string.explore_status_skipped
        RoutineStatus.Unknown -> null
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
