package com.pambilabs.core.emergency

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.designsystem.mirrorInRtl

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
    val red = emergencyRedOn(colors.surface)
    Surface(color = colors.surface, modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    // A soft red glow at the top: the one screen where red fills the room.
                    .background(
                        Brush.verticalGradient(
                            0f to red.copy(alpha = GLOW_ALPHA),
                            GLOW_END to Color.Transparent,
                        ),
                    ).safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Halo(if (distress) EmergencyIcons.Heart else EmergencyIcons.Alert, red)
            Text(
                stringResource(if (distress) R.string.emergency_title_distress else R.string.emergency_title),
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(top = 20.dp).semantics { heading() },
            )
            Text(
                stringResource(if (distress) R.string.emergency_text_distress else R.string.emergency_text_medical),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Assertive },
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 24.dp),
            ) {
                EmergencyNumbers.forReason(reason).forEachIndexed { index, entry ->
                    DialButton(entry, primary = index == 0, onClick = { onDial(entry.number) })
                }
            }
            val query = stringResource(R.string.emergency_hospital_query)
            HospitalRow(onClick = { onHospital(query) }, modifier = Modifier.padding(top = 10.dp))
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 20.dp, start = 4.dp, end = 4.dp)) {
                Icon(
                    if (failed) EmergencyIcons.Alert else EmergencyIcons.Info,
                    contentDescription = null,
                    tint = if (failed) red else colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp).size(16.dp),
                )
                Text(
                    stringResource(if (failed) R.string.emergency_no_app else R.string.emergency_dialer_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) red else colors.onSurfaceVariant,
                    modifier =
                        Modifier
                            .padding(start = 10.dp)
                            .semantics { if (failed) liveRegion = LiveRegionMode.Polite },
                )
            }
            Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(
                    stringResource(R.string.emergency_close),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
            }
        }
    }
}

private const val GLOW_ALPHA = 0.16f
private const val GLOW_END = 0.38f

/** The icon in two soft red rings, so the card reads as urgent at a glance without shouting. */
@Composable
private fun Halo(
    icon: ImageVector,
    red: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .padding(top = 12.dp)
                .size(88.dp)
                .clip(CircleShape)
                .background(red.copy(alpha = RING_OUTER)),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(64.dp).clip(CircleShape).background(red.copy(alpha = RING_INNER)),
        ) {
            Icon(icon, contentDescription = null, tint = red, modifier = Modifier.size(32.dp))
        }
    }
}

private const val RING_OUTER = 0.10f
private const val RING_INNER = 0.18f

@Composable
private fun DialButton(
    entry: EmergencyNumber,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(entry.label)
    val a11y = stringResource(R.string.emergency_call_a11y, label, entry.number.toCharArray().joinToString(" "))
    val colors = MaterialTheme.colorScheme
    val red = emergencyRedOn(colors.surface)
    // The first number is the strong red block (white on it is 6.5:1, in light and dark); the others are a soft
    // red tint with the theme's own text, so the order of what to call is clear at a glance.
    val container = if (primary) EmergencyRed else red.copy(alpha = SOFT_RED)
    val content = if (primary) Color.White else colors.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = container,
        contentColor = content,
        shadowElevation = if (primary) 6.dp else 0.dp,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (primary) 96.dp else 76.dp)
                .clearAndSetSemantics {
                    contentDescription = a11y
                    role = Role.Button
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(if (primary) 52.dp else 44.dp)
                        .clip(CircleShape)
                        .background(
                            if (primary) Color.White.copy(alpha = ON_RED_CIRCLE) else red.copy(alpha = SOFT_RED),
                        ),
            ) {
                Icon(
                    EmergencyIcons.Phone,
                    contentDescription = null,
                    tint = if (primary) Color.White else red,
                    modifier = Modifier.size(if (primary) 26.dp else 22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    stringResource(R.string.emergency_call_number, entry.number),
                    // The number is the thing to read: bold, and larger on the first one.
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = if (primary) PRIMARY_NUMBER else MaterialTheme.typography.titleLarge.fontSize,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (primary) Color.White.copy(alpha = ON_RED_SUB) else colors.onSurfaceVariant,
                )
            }
        }
    }
}

private val PRIMARY_NUMBER = 26.sp
private const val SOFT_RED = 0.12f
private const val ON_RED_CIRCLE = 0.18f
private const val ON_RED_SUB = 0.88f

@Composable
private fun HospitalRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.surfaceContainerHighest),
            ) {
                Icon(EmergencyIcons.Hospital, contentDescription = null, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.emergency_hospital), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.emergency_hospital_sub),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(
                EmergencyIcons.Chevron,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp).mirrorInRtl(),
            )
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

    val Info =
        icon(
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z",
        )
    val Chevron = icon("M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z")

    private fun icon(path: String): ImageVector =
        ImageVector
            .Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()
}
