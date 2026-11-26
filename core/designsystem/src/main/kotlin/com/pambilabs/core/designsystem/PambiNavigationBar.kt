package com.pambilabs.core.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One tab of [PambiNavigationBar].
 *
 * @param icon the outline icon, shown when the tab is not selected.
 * @param selectedIcon the filled icon on the same silhouette, shown when it is.
 * @param needsYou when not null, an orange dot marks the tab ("something here needs you") and this text is read
 *   out after the label by TalkBack. Null hides the dot.
 */
@Immutable
data class PambiNavItem(
    val label: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
    val needsYou: String? = null,
)

/**
 * The app's bottom bar: flat on the canvas colour with a hairline on top, outline icons that fill in when
 * selected, and a short ink line that slides to the selected tab. Orange appears only as the "needs you" dot.
 *
 * It draws behind the gesture or navigation bar and pads its content above it, so place it at the bottom of
 * the screen without extra insets. Animations follow the system "Remove animations" setting: Compose scales
 * every animation by the system's animator duration scale, so with animations off the changes are instant.
 *
 * @param selectedIndex the selected tab, or -1 for none.
 */
@Composable
fun PambiNavigationBar(
    items: List<PambiNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val position by animateFloatAsState(
        targetValue = selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "selectedLine",
    )
    val lineAlpha by animateFloatAsState(
        targetValue = if (selectedIndex in items.indices) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "selectedLineAlpha",
    )
    Column(modifier.fillMaxWidth().background(colors.background)) {
        HorizontalDivider(thickness = Dp.Hairline, color = colors.outlineVariant)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ).selectedLine({ position }, { lineAlpha }, items.size, colors.onSurface)
                    .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                NavTab(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The short line under the hairline that marks the selected tab. [position] is the (animated) selected index;
 * it is read in the draw phase only, so the slide redraws without recomposing the bar.
 */
private fun Modifier.selectedLine(
    position: () -> Float,
    alpha: () -> Float,
    count: Int,
    color: Color,
): Modifier =
    drawWithContent {
        drawContent()
        val visible = alpha()
        if (count == 0 || visible == 0f) return@drawWithContent
        val tabWidth = size.width / count
        val lineWidth = LineWidth.toPx()
        val lineHeight = LineHeight.toPx()
        val center = tabWidth * (position() + 0.5f)
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - center else center
        drawRoundRect(
            color = color,
            topLeft = Offset(x - lineWidth / 2, 0f),
            size = Size(lineWidth, lineHeight),
            cornerRadius = CornerRadius(lineHeight / 2),
            alpha = visible,
        )
    }

@Composable
private fun NavTab(
    item: PambiNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.88f else 1f, tween(120), label = "press")
    val tint by animateColorAsState(
        targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
        animationSpec = tween(200),
        label = "tint",
    )
    val description = item.needsYou?.let { "${item.label}, $it" }
    Column(
        modifier =
            modifier
                .heightIn(min = BarHeight)
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.Tab,
                    interactionSource = interaction,
                    indication = ripple(bounded = false, radius = 32.dp),
                ).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
                .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.scale(pressScale)) {
            Crossfade(targetState = selected, animationSpec = tween(180), label = "icon") { filled ->
                Icon(
                    painter = painterResource(if (filled) item.selectedIcon else item.icon),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(24.dp),
                )
            }
            if (item.needsYou != null) {
                // The dot sits on the icon's top corner with a ring of the bar's colour, so it reads as cut out.
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(10.dp)
                        .border(2.dp, colors.background, CircleShape)
                        .padding(2.dp)
                        .background(colors.primary, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        // Labels grow with the font size up to 1.5x, so all four stay one size and the bar stays compact; past
        // that, and for a long translation, a label shrinks to fit its tab instead of being cut off.
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_FONT_SCALE)),
        ) {
            Text(
                text = item.label,
                color = tint,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = 8.sp,
                        maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
                        stepSize = 0.5.sp,
                    ),
            )
        }
    }
}

private val BarHeight = 64.dp
private const val MAX_LABEL_FONT_SCALE = 1.5f
private val LineWidth = 20.dp
private val LineHeight = 2.5.dp
