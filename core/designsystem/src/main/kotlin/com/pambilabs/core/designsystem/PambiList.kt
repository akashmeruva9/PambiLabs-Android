package com.pambilabs.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

// The calm, list-first pieces the Connections and Explore tabs are built from: a segmented tab bar, a rounded
// search field, filter pills, small-caps section headers and rounded groups of rows with hairline dividers.
// Callers pass localized text; nothing here has words of its own.

/** Colours for a row's status dot. Needs-you uses the theme's primary and failed its error colour. */
object PambiStatusColors {
    /** Saved, connected, done. */
    val Ok = Color(0xFF2FB36B)

    /** Going on now. */
    val Active = Color(0xFF4A8CF0)
}

/** A segmented control: one pill per tab, each with a count of what it holds (hidden at 0). */
@Composable
fun PambiSegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    counts: List<Int> = emptyList(),
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp)
                .selectableGroup(),
    ) {
        labels.forEachIndexed { i, label ->
            val isSelected = i == selected
            val count = counts.getOrElse(i) { 0 }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(i) }),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color =
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
            }
        }
    }
}

/**
 * A rounded search field. [placeholder] is also what TalkBack reads. With [clearLabel], a clear button shows
 * while there is text.
 */
@Composable
fun PambiSearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    clearLabel: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 16.dp, end = if (clearLabel != null && query.isNotEmpty()) 0.dp else 16.dp),
    ) {
        Icon(
            ListIcons.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Box(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            if (query.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder },
            )
        }
        if (clearLabel != null && query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }) {
                Icon(
                    ListIcons.Close,
                    contentDescription = clearLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * A filter pill: outlined, filled in when selected. [count] shows after the label. The pill is 36dp tall;
 * [touchHeight] is the height that answers a tap, 48dp by default.
 */
@Composable
fun PambiFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    role: Role = Role.Checkbox,
    touchHeight: Dp = 48.dp,
) {
    val colors = MaterialTheme.colorScheme
    val select = Modifier.selectable(selected = selected, role = role, onClick = onClick)
    // With a touch height above the pill's own, the taller box around it takes the tap.
    val outerTaps = touchHeight > PILL_HEIGHT
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .heightIn(min = touchHeight)
                .then(if (outerTaps) Modifier.clip(CircleShape).then(select) else Modifier),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .heightIn(min = PILL_HEIGHT)
                    .clip(CircleShape)
                    .background(if (selected) colors.onSurface else Color.Transparent)
                    .border(1.dp, if (selected) colors.onSurface else colors.outlineVariant, CircleShape)
                    .then(if (outerTaps) Modifier else select)
                    .padding(horizontal = 14.dp),
        ) {
            if (count == null) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) colors.surface else colors.onSurface,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) colors.surface else colors.onSurface,
                    )
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.surface.copy(alpha = 0.7f) else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private val PILL_HEIGHT = 36.dp

/** A small-caps DM Mono section title, "CONNECTED · 3". It is a heading for TalkBack. */
@Composable
fun PambiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    Text(
        text = if (count != null) "${title.uppercase()} · $count" else title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
    )
}

/** A rounded group with a hairline border that holds rows, like a settings list. */
@Composable
fun PambiGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

/** The hairline between rows of a group, starting after the leading avatar. */
@Composable
fun PambiListDivider(startIndent: Dp = 66.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * One row of a group: a leading avatar, a title, one muted line with an optional coloured [dot], whatever
 * [trailing] adds, and a chevron. The whole row opens [onClick]. A [muted] row is greyed. [dotDescription]
 * is what TalkBack says for the dot, so its colour is never the only signal.
 */
@Composable
fun PambiListRow(
    title: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    dot: Color? = null,
    dotDescription: String? = null,
    muted: Boolean = false,
    last: Boolean = false,
    titleMaxLines: Int = 1,
    subtitleMaxLines: Int = 2,
    chevron: Boolean = true,
    endPadding: Dp = 14.dp,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(start = 14.dp, end = endPadding, top = 10.dp, bottom = 10.dp),
        ) {
            leading()
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    color =
                        if (muted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
                if (subtitle != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (dot != null) PambiStatusDot(dot, Modifier.padding(end = 6.dp), dotDescription)
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = subtitleMaxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            trailing()
            if (chevron) {
                Icon(
                    ListIcons.Chevron,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).size(20.dp).mirrorInRtl(),
                )
            }
        }
        if (!last) PambiListDivider()
    }
}

/** A small round status dot. With [description], TalkBack reads it. */
@Composable
fun PambiStatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Box(
        modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(color)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
    )
}

/** A small outlined uppercase tag: "OFF", "NOT YET"; in the accent colour with [accent]. */
@Composable
fun PambiTag(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier =
            modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** The first letter of a name on the company's own colour (or a calm one of its own). Not a logo. */
@Composable
fun PambiBrandAvatar(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    faded: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .alpha(if (faded) 0.45f else 1f)
                .clip(CircleShape)
                .background(brandColor(name)),
    ) {
        Text(
            text = name.trim().take(1).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

/** An icon in a soft circle, for rows that are not a company: a kind of task, a suggestion. */
@Composable
fun PambiIconAvatar(
    icon: ImageVector,
    size: Dp,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    faded: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .alpha(if (faded) 0.45f else 1f)
                .clip(CircleShape)
                .background(if (accent) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHighest),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (accent) colors.primary else colors.onSurface,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** A row in a details sheet that does something: an icon, a label, and a chevron unless it is [danger]. */
@Composable
fun PambiActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    accent: Boolean = false,
) {
    val color =
        when {
            danger -> MaterialTheme.colorScheme.error
            accent -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp)
                .alpha(if (enabled) 1f else 0.5f),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = color,
            modifier = Modifier.weight(1f).padding(start = 14.dp),
        )
        if (!danger) {
            Icon(
                ListIcons.Chevron,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).mirrorInRtl(),
            )
        }
    }
}

/** A grey note with an info icon; the icon is in the accent colour with [accent]. */
@Composable
fun PambiInfoNote(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    icon: ImageVector = ListIcons.Info,
) {
    val tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Flips an arrow-like icon in right-to-left layouts. */
fun Modifier.mirrorInRtl(): Modifier =
    composed {
        if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(scaleX = -1f, scaleY = 1f) else this
    }

private val BrandColors =
    mapOf(
        "zepto" to 0xFF5A1E96,
        "swiggy" to 0xFFFC8019,
        "swiggy instamart" to 0xFFFC8019,
        "zomato" to 0xFFE23744,
        "blinkit" to 0xFFE6A700,
        "bigbasket" to 0xFF84C225,
        "amazon" to 0xFF232F3E,
        "flipkart" to 0xFF2874F0,
        "redbus" to 0xFFD84E55,
        "irctc" to 0xFF1E3A8A,
        "ixigo" to 0xFFEC5B24,
        "makemytrip" to 0xFFE7282A,
        "uber" to 0xFF111111,
        "ola" to 0xFF2E7D32,
        "rapido" to 0xFFE5B800,
        "magicpin" to 0xFFD81B60,
        "tata 1mg" to 0xFFFF6F61,
        "pharmeasy" to 0xFF10847E,
        "bookmyshow" to 0xFFCC2D45,
    )

private val Fallbacks = listOf(0xFF3F5E8C, 0xFF6B4F9B, 0xFF2D7D7A, 0xFF8C5A3C, 0xFF5B6B2E, 0xFF8C3F5E)

private fun brandColor(name: String): Color {
    val known = BrandColors[name.trim().lowercase()]
    return Color(known ?: Fallbacks[Math.floorMod(name.lowercase().hashCode(), Fallbacks.size)])
}

/** The few icons these pieces draw, from Material icon path data (Apache 2.0). */
private object ListIcons {
    val Search =
        icon(
            "search",
            "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
        )
    val Chevron = icon("chevron", "M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z")
    val Close =
        icon(
            "close",
            "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z",
        )
    val Info =
        icon(
            "info",
            "M11 7h2v2h-2zm0 4h2v6h-2zm1-9C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z",
        )

    private fun icon(
        name: String,
        path: String,
    ): ImageVector =
        ImageVector
            .Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()
}
