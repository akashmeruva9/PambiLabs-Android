package com.pambilabs.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Simple mode: the owner's big-text, voice-first screens (docs/family.md). Body text is 20sp or more, buttons are at
// least 64dp tall and tiles 96dp, high contrast, no thin type. Callers pass localized text; nothing here has words.

/** Colours for simple mode's big actions. White text on each is at least 4.5:1. */
object SimpleColors {
    /** "Pay": a deep green, 5.4:1 with white. */
    val Go = Color(0xFF1E7B45)

    /** "Help / SOS": a deep red, 6.5:1 with white. */
    val Urgent = Color(0xFFB3261E)
}

/** The app theme with simple mode's larger type. Wrap simple-mode screens in it (inside PambiTheme). */
@Composable
fun PambiSimpleTheme(content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val simple =
        Typography(
            displayLarge = base.displayLarge,
            displayMedium = base.displayMedium.copy(fontSize = 44.sp, lineHeight = 50.sp),
            displaySmall = base.displaySmall.copy(fontSize = 40.sp, lineHeight = 46.sp),
            headlineLarge = base.headlineLarge.copy(fontSize = 38.sp, lineHeight = 44.sp),
            headlineMedium = base.headlineMedium.copy(fontSize = 34.sp, lineHeight = 40.sp),
            headlineSmall = base.headlineSmall.copy(fontSize = 30.sp, lineHeight = 36.sp),
            titleLarge = base.titleLarge.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontSize = 22.sp, lineHeight = 28.sp),
            titleSmall = base.titleSmall.copy(fontSize = 20.sp, lineHeight = 26.sp),
            bodyLarge = base.bodyLarge.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium),
            bodyMedium = base.bodyMedium.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
            bodySmall = base.bodySmall.copy(fontSize = 20.sp, lineHeight = 26.sp),
            labelLarge = base.labelLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
            labelMedium = base.labelMedium.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
            labelSmall = base.labelSmall.copy(fontSize = 16.sp, lineHeight = 22.sp),
        )
    MaterialTheme(colorScheme = MaterialTheme.colorScheme, shapes = MaterialTheme.shapes, typography = simple) {
        content()
    }
}

/** A plain, big back button and the screen's title, a heading for TalkBack. */
@Composable
fun SimpleTopBar(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.heightIn(min = 56.dp).semantics { role = Role.Button },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 14.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                ) {
                    Icon(PambiIcons.Back, contentDescription = null, modifier = Modifier.size(28.dp).mirrorInRtl())
                    Text(
                        backLabel,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Box(modifier = Modifier.weight(1f))
            actions()
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp, end = 4.dp).semantics { heading() },
        )
    }
}

enum class SimpleButtonTone { Primary, Go, Urgent, Neutral }

/** A big, full-width button with an optional leading icon. At least 72dp tall; the text wraps, never clips. */
@Composable
fun SimpleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: SimpleButtonTone = SimpleButtonTone.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    description: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) =
        when (tone) {
            SimpleButtonTone.Primary -> colors.primary to colors.onPrimary
            SimpleButtonTone.Go -> SimpleColors.Go to Color.White
            SimpleButtonTone.Urgent -> SimpleColors.Urgent to Color.White
            SimpleButtonTone.Neutral -> colors.surfaceContainerHigh to colors.onSurface
        }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = if (enabled) container else colors.surfaceContainerHigh,
        contentColor = if (enabled) content else colors.onSurfaceVariant,
        border = if (tone == SimpleButtonTone.Neutral) BorderStroke(2.dp, colors.outline) else null,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .semantics {
                    role = Role.Button
                    if (description != null) contentDescription = description
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(30.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** A big square-ish tile: an icon over one or two words, at least 96dp tall. [badge] shows a count in orange. */
@Composable
fun SimpleTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
    badge: String? = null,
    tone: SimpleButtonTone = SimpleButtonTone.Neutral,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) =
        when (tone) {
            SimpleButtonTone.Urgent -> SimpleColors.Urgent to Color.White
            SimpleButtonTone.Go -> SimpleColors.Go to Color.White
            SimpleButtonTone.Primary -> colors.primary to colors.onPrimary
            SimpleButtonTone.Neutral -> colors.surfaceContainerHigh to colors.onSurface
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = container,
        contentColor = content,
        border = if (tone == SimpleButtonTone.Neutral) BorderStroke(1.dp, colors.outlineVariant) else null,
        modifier =
            modifier
                .heightIn(min = 112.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = description
                },
    ) {
        Box(modifier = Modifier.padding(14.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            if (badge != null) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimary,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(colors.primary)
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** A calm card for a message that stays until the user acts (never an auto-dismissed toast). */
@Composable
fun SimpleCard(
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (accent) colors.tertiaryContainer else colors.surfaceContainerHigh,
        contentColor = if (accent) colors.onTertiaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (accent) colors.primary.copy(alpha = 0.5f) else colors.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

/** One switch row with a plain-language line, at least 72dp tall; the whole row toggles. */
@Composable
fun SimpleSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 4.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
