package com.pambilabs.core.designsystem

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Simple mode: the owner's big-text, voice-first screens (docs/family.md). Body text is 20sp or more, every target
// is at least 64dp tall and tiles 112dp, high contrast, no thin type. Callers pass localized text; nothing here has
// words. The look follows docs/DESIGN-POLISH.md: tonal surfaces instead of borders, one filled action per screen,
// and colour only where it means something.

/** Colours for simple mode's big actions. White text on each is at least 4.5:1. */
object SimpleColors {
    /** "Pay": a deep green, 5.4:1 with white. */
    val Go = Color(0xFF1E7B45)

    /** "Help / SOS": a deep red, 6.5:1 with white. */
    val Urgent = Color(0xFFB3261E)
}

/**
 * What a soft surface means. [Neutral] is plain; [Accent] is Pambi's orange (live state, the one thing to do);
 * [Caution] is amber ("check this"); [Danger] is red (scam, emergency, removing); [Safe] is green (done, protected).
 */
enum class SimpleTone { Neutral, Accent, Caution, Danger, Safe }

@Composable
@ReadOnlyComposable
private fun isDark(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * The strong colour of a tone, for icons and short coloured text. Each is at least 4.5:1 on the canvas and on its
 * own tint ([simpleToneContainer]): amber #8A5300 and red #B3261E and green #1E7B45 on bone; #FFC56B, #FFB4AB and
 * #7EDBA4 on obsidian.
 */
@Composable
@ReadOnlyComposable
fun simpleToneColor(tone: SimpleTone): Color {
    val dark = isDark()
    return when (tone) {
        SimpleTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        SimpleTone.Accent -> MaterialTheme.colorScheme.primary
        SimpleTone.Caution -> if (dark) Color(0xFFFFC56B) else Color(0xFF8A5300)
        SimpleTone.Danger -> if (dark) Color(0xFFFFB4AB) else SimpleColors.Urgent
        SimpleTone.Safe -> if (dark) Color(0xFF7EDBA4) else SimpleColors.Go
    }
}

/** A soft tint (8–14% alpha) of a tone, for cards, notes and icon circles. Body text on it stays onSurface. */
@Composable
@ReadOnlyComposable
fun simpleToneContainer(tone: SimpleTone): Color {
    val dark = isDark()
    return when (tone) {
        SimpleTone.Neutral -> MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.10f else 0.06f)
        SimpleTone.Accent -> MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.16f else 0.10f)
        SimpleTone.Caution -> Color(0xFFF5A524).copy(alpha = if (dark) 0.16f else 0.18f)
        SimpleTone.Danger -> Color(0xFFE5484D).copy(alpha = if (dark) 0.18f else 0.12f)
        SimpleTone.Safe -> Color(0xFF2FB36B).copy(alpha = if (dark) 0.16f else 0.14f)
    }
}

/** True when the phone's "Remove animations" is on: skip pulses and decorative motion. */
@Composable
fun rememberReducedMotion(): Boolean = remember { !ValueAnimator.areAnimatorsEnabled() }

/** At this font scale or more, bottom actions scroll with the page instead of being pinned (they'd fill it). */
private const val PIN_MAX_FONT_SCALE = 1.5f

private const val DISABLED_ALPHA = 0.45f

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

/**
 * A simple-mode page: [top] (usually [SimpleTopBar]), the scrolling [content], and [bottom] actions pinned under a
 * soft fade so they are always in reach. At very large text the actions scroll with the page instead, so they never
 * cover most of the screen.
 */
@Composable
fun SimpleScreen(
    modifier: Modifier = Modifier,
    top: @Composable () -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    contentSpacing: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pinned = bottom != null && LocalDensity.current.fontScale < PIN_MAX_FONT_SCALE
    Column(modifier = modifier.fillMaxSize()) {
        top()
        Column(
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 24.dp),
        ) {
            content()
            if (bottom != null && !pinned) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 4.dp),
                    content = bottom,
                )
            }
        }
        if (bottom != null && pinned) {
            val canvas = MaterialTheme.colorScheme.background
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .background(Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas))),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(canvas)
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                content = bottom,
            )
        }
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
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = simpleToneContainer(SimpleTone.Neutral),
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.heightIn(min = 64.dp).semantics { role = Role.Button },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 12.dp),
                ) {
                    Icon(PambiIcons.Back, contentDescription = null, modifier = Modifier.size(26.dp).mirrorInRtl())
                    Text(
                        backLabel,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
            Box(modifier = Modifier.weight(1f))
            actions()
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 4.dp, top = 20.dp, end = 4.dp).semantics { heading() },
        )
    }
}

/**
 * How a [SimpleButton] looks. [Primary], [Go] and [Urgent] are filled (use one per screen); [Neutral] is tonal;
 * [Danger] is tonal red for removing something; [Quiet] has no container at all.
 */
enum class SimpleButtonTone { Primary, Go, Urgent, Neutral, Danger, Quiet }

/**
 * A big button with an optional leading icon. Full width and at least 72dp tall; with [compact] it wraps its content
 * and is at least 64dp tall. The text wraps, never clips.
 */
@Composable
fun SimpleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: SimpleButtonTone = SimpleButtonTone.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    description: String? = null,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) =
        when (tone) {
            SimpleButtonTone.Primary -> colors.primary to colors.onPrimary
            SimpleButtonTone.Go -> SimpleColors.Go to Color.White
            SimpleButtonTone.Urgent -> SimpleColors.Urgent to Color.White
            SimpleButtonTone.Neutral -> simpleToneContainer(SimpleTone.Neutral) to colors.onSurface
            SimpleButtonTone.Danger -> simpleToneContainer(SimpleTone.Danger) to simpleToneColor(SimpleTone.Danger)
            SimpleButtonTone.Quiet -> Color.Transparent to colors.onSurface
        }
    val disabledContainer =
        if (tone == SimpleButtonTone.Quiet) Color.Transparent else colors.onSurface.copy(alpha = 0.07f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(if (compact) 32.dp else 22.dp),
        color = if (enabled) container else disabledContainer,
        contentColor = if (enabled) content else colors.onSurface.copy(alpha = 0.45f),
        modifier =
            modifier
                .then(if (compact) Modifier else Modifier.fillMaxWidth())
                .heightIn(min = if (compact) 64.dp else 72.dp)
                .semantics {
                    role = Role.Button
                    if (description != null) contentDescription = description
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (compact) 22.dp else 20.dp, vertical = 14.dp),
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 12.dp).size(if (compact) 26.dp else 28.dp),
                )
            }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** An icon in a soft circle of its tone's tint: the leading element of rows, notes and tiles. */
@Composable
fun SimpleIconCircle(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: SimpleTone = SimpleTone.Neutral,
    size: Dp = 48.dp,
    container: Color = simpleToneContainer(tone),
    tint: Color = if (tone == SimpleTone.Neutral) MaterialTheme.colorScheme.onSurface else simpleToneColor(tone),
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(container),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * A big tile: an icon in a soft circle above one or two words, at least 112dp tall. Tiles are tonal; one tile at a
 * time can be [highlighted] in the accent colour (the thing waiting for the user). [tone] [SimpleTone.Danger] gives
 * a soft red tile for Help. [badge] shows a count.
 */
@Composable
fun SimpleTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
    badge: String? = null,
    highlighted: Boolean = false,
    tone: SimpleTone = SimpleTone.Neutral,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (highlighted) colors.primary else simpleToneContainer(tone)
    val content = if (highlighted) colors.onPrimary else colors.onSurface
    val iconTint =
        when {
            highlighted -> colors.onPrimary
            tone == SimpleTone.Neutral -> colors.onSurface
            else -> simpleToneColor(tone)
        }
    val circle =
        when {
            highlighted -> colors.onPrimary.copy(alpha = 0.16f)
            tone == SimpleTone.Neutral -> colors.onSurface.copy(alpha = if (isDark()) 0.10f else 0.07f)
            else -> simpleToneContainer(tone)
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
        modifier =
            modifier
                .heightIn(min = 128.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = description
                },
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                SimpleIconCircle(icon, size = 52.dp, container = circle, tint = iconTint)
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            if (badge != null) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (highlighted) colors.primary else colors.onPrimary,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(if (highlighted) colors.onPrimary else colors.primary)
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * A calm card for a message that stays until the user acts (never an auto-dismissed toast). No border: a plain card
 * is one step off the canvas, and a toned one is a soft tint of its colour.
 */
@Composable
fun SimpleCard(
    modifier: Modifier = Modifier,
    tone: SimpleTone = SimpleTone.Neutral,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = if (tone == SimpleTone.Neutral) colors.surfaceContainerHigh else simpleToneContainer(tone),
        contentColor = colors.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

/** A short inline note: a toned icon and one or two sentences on a soft tint. Lighter than a card. */
@Composable
fun SimpleNote(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: SimpleTone = SimpleTone.Neutral,
    tinted: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (tinted) {
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(simpleToneContainer(tone))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    } else {
                        Modifier
                    },
                ).semantics(mergeDescendants = true) {},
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
            modifier = Modifier.padding(top = 2.dp).size(26.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 14.dp))
    }
}

/** A section label: sentence case, muted, a heading for TalkBack. */
@Composable
fun SimpleSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
    )
}

/** A group of rows on one plain card, with hairlines between them. */
@Composable
fun SimpleGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) { content() }
    }
}

/** The hairline between two rows of a [SimpleGroup], starting after the icon. */
@Composable
fun SimpleDivider(startIndent: Dp = 80.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    )
}

/**
 * One tappable row: an icon in a soft circle, a title, an optional muted [detail], and a chevron. At least 80dp
 * tall; the whole row is the target. Put it in a [SimpleGroup], or pass [standalone] for a row on its own card.
 */
@Composable
fun SimpleRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    detail: String? = null,
    tone: SimpleTone = SimpleTone.Neutral,
    standalone: Boolean = false,
    chevron: Boolean = true,
    enabled: Boolean = true,
) {
    val row =
        @Composable {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SimpleIconCircle(icon, tone = tone)
                Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    if (detail != null) {
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (chevron) {
                    Icon(
                        PambiIcons.Chevron,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp).mirrorInRtl(),
                    )
                }
            }
        }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(if (standalone) 28.dp else 0.dp),
        color = if (standalone) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .semantics(mergeDescendants = true) { role = Role.Button },
    ) { row() }
}

/**
 * One switch row with a plain-language title and an optional [detail], at least 80dp tall; the whole row toggles.
 * With [icon], the row leads with it in a soft circle, like a checklist.
 */
@Composable
fun SimpleSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // At very large text the words need the width more than the icon does.
        if (icon != null && LocalDensity.current.fontScale < PIN_MAX_FONT_SCALE) {
            SimpleIconCircle(
                icon,
                tone = if (checked) SimpleTone.Accent else SimpleTone.Neutral,
                modifier = Modifier.padding(end = 16.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
