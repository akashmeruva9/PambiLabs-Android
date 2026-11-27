package com.pambilabs.feature.chat.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pambilabs.feature.chat.R

/**
 * The places Pambi compared, side by side: the picked one first, marked with why (cheapest, fastest, best value), the
 * others by price, and the ones it could not use dimmed with the reason. Prices are the merchants' own text.
 */
@Composable
internal fun Comparison(
    rows: List<OptionRow>,
    modifier: Modifier = Modifier,
) {
    // No box of its own: a label and plain rows on the block's surface. The picked place is softly tinted.
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.compare_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp).semantics { heading() },
        )
        rows.forEach { OptionLine(it) }
    }
}

@Composable
private fun OptionLine(row: OptionRow) {
    val name = siteName(row.site)
    val skipped = row.skipped != null
    val success = successColor()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(if (row.picked) Modifier.background(success.copy(alpha = PICKED_TINT)) else Modifier)
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) {},
    ) {
        BrandAvatar(name, 34.dp, faded = skipped)
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color =
                    if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.picked) {
                Text(
                    text = ruleText(row.rule),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = success,
                )
            } else if (skipped) {
                Text(
                    text = skipLabel(row.skipped),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!skipped) {
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                row.price?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (row.picked) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                row.etaMinutes?.let {
                    Text(
                        text = minutes(it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private const val PICKED_TINT = 0.10f
