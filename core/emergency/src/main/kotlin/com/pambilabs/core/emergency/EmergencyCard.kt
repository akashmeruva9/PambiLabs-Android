package com.pambilabs.core.emergency

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.pambilabs.core.data.health.EmergencyReason

/**
 * The emergency card, full screen over whatever is open. Every number opens the dialler with the number filled in
 * (ACTION_DIAL): the user presses call. Pambi never calls for them and never needs the CALL_PHONE permission.
 * "Nearest hospital" opens the maps app; the location never goes to Pambi.
 */
@Composable
fun EmergencyDialog(
    reason: EmergencyReason,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        val context = LocalContext.current
        var failed by remember { mutableStateOf(false) }
        EmergencyCard(
            reason = reason,
            failed = failed,
            onDial = { number -> failed = !open(context, Intent(Intent.ACTION_DIAL, "tel:$number".toUri())) },
            onHospital = { query ->
                failed = !open(context, Intent(Intent.ACTION_VIEW, ("geo:0,0?q=" + Uri.encode(query)).toUri()))
            },
            onClose = onClose,
        )
    }
}

private fun open(
    context: Context,
    intent: Intent,
): Boolean =
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/** The card itself, stateless, for the dialog and for screenshots. */
@Composable
fun EmergencyCard(
    reason: EmergencyReason,
    onDial: (number: String) -> Unit,
    onHospital: (query: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    failed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val distress = reason == EmergencyReason.Distress
    Surface(color = colors.surface, modifier = modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (distress) EmergencyIcons.Heart else EmergencyIcons.Alert,
                    contentDescription = null,
                    tint = emergencyRedOn(colors.surface),
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    stringResource(if (distress) R.string.emergency_title_distress else R.string.emergency_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f).padding(start = 12.dp).semantics { heading() },
                )
            }
            Text(
                stringResource(if (distress) R.string.emergency_text_distress else R.string.emergency_text_medical),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
            EmergencyNumbers.forReason(reason).forEachIndexed { index, entry ->
                DialButton(entry, primary = index == 0, onClick = { onDial(entry.number) })
            }
            val query = stringResource(R.string.emergency_hospital_query)
            OutlinedButton(
                onClick = { onHospital(query) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) {
                Icon(EmergencyIcons.Hospital, contentDescription = null, modifier = Modifier.size(24.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
                    Text(stringResource(R.string.emergency_hospital), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.emergency_hospital_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(if (failed) R.string.emergency_no_app else R.string.emergency_dialer_note),
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.semantics { if (failed) liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.emergency_close), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun DialButton(
    entry: EmergencyNumber,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(entry.label)
    val a11y = stringResource(R.string.emergency_call_a11y, label, entry.number.toCharArray().joinToString(" "))
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors =
            if (primary) {
                // The same strong red in light and dark: white on it is 6.5:1.
                ButtonDefaults.buttonColors(containerColor = EmergencyRed, contentColor = Color.White)
            } else {
                ButtonDefaults.buttonColors(
                    containerColor = colors.surfaceContainerHighest,
                    contentColor = colors.onSurface,
                )
            },
        border = if (primary) null else BorderStroke(2.dp, EmergencyRed),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .clearAndSetSemantics {
                    contentDescription = a11y
                    role = androidx.compose.ui.semantics.Role.Button
                },
    ) {
        Icon(
            EmergencyIcons.Phone,
            contentDescription = null,
            tint = if (primary) Color.White else emergencyRedOn(colors.surface),
            modifier = Modifier.size(28.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp, top = 6.dp, bottom = 6.dp)) {
            Text(
                stringResource(R.string.emergency_call_number, entry.number),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private val EmergencyRed = Color(0xFFB3261E)

/** The red for icons on the card's background: the strong red on light, a lighter one on dark for contrast. */
private fun emergencyRedOn(background: Color): Color =
    if (background.luminance() <
        HALF
    ) {
        Color(0xFFFF6B5E)
    } else {
        EmergencyRed
    }

private const val HALF = 0.5f

/** Material icon path data (Apache 2.0), so the module does not pull in the icon library. */
internal object EmergencyIcons {
    val Phone =
        icon(
            "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
        )
    val Alert =
        icon(
            "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z",
        )
    val Heart =
        icon(
            "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z",
        )
    val Hospital =
        icon(
            "M19 3H5c-1.1 0-1.99.9-1.99 2L3 19c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-1 11h-4v4h-4v-4H6v-4h4V6h4v4h4v4z",
        )

    private fun icon(path: String): ImageVector =
        ImageVector
            .Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()
}
