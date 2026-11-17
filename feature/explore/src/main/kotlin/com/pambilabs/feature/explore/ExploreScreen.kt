package com.pambilabs.feature.explore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** [onTry] receives the prompt text to prefill in the chat. */
@Composable
fun ExploreRoute(
    onTry: (prompt: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    text = stringResource(R.string.explore_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(R.string.explore_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        CAPABILITY_GROUPS.forEach { group ->
            item(key = "header-${group.title}") {
                Text(
                    text = stringResource(group.title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(group.items, key = { it.title }) { capability ->
                CapabilityCard(capability, onTry)
            }
        }
    }
}

@Composable
private fun CapabilityCard(
    capability: Capability,
    onTry: (String) -> Unit,
) {
    val prompt = stringResource(capability.prompt)
    val clickModifier =
        if (capability.isAvailable) {
            Modifier.clickable(role = Role.Button) { onTry(prompt) }
        } else {
            Modifier
        }
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (capability.isAvailable) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
            ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).then(clickModifier),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(capability.title), style = MaterialTheme.typography.titleMedium)
            Text(text = stringResource(capability.description), style = MaterialTheme.typography.bodyMedium)
            Text(
                text =
                    if (capability.isAvailable) {
                        stringResource(R.string.explore_try_prompt, prompt)
                    } else {
                        stringResource(R.string.explore_coming_soon)
                    },
                style = MaterialTheme.typography.labelLarge,
                color =
                    if (capability.isAvailable) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}
