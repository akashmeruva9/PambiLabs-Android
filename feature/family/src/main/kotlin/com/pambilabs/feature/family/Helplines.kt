package com.pambilabs.feature.family

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.SimpleDivider
import com.pambilabs.core.designsystem.SimpleGroup
import com.pambilabs.core.designsystem.SimpleRow
import com.pambilabs.core.designsystem.SimpleSectionLabel

/** Opens the dialler on [number]; the user presses call. Needs no permission. */
fun Context.dial(number: String) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } catch (_: ActivityNotFoundException) {
        // No dialler on this device: the number is on screen.
    }
}

/** Elderline 14567 (help for older people, including abuse and neglect) and the cyber-fraud helpline 1930. */
@Composable
fun Helplines(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val elderline = stringResource(R.string.family_elderline_number)
    val cyber = stringResource(R.string.family_cyber_number)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        SimpleSectionLabel(stringResource(R.string.family_helplines_title))
        Text(
            stringResource(R.string.family_helplines_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        SimpleGroup {
            SimpleRow(
                title = stringResource(R.string.family_elderline, elderline),
                onClick = { context.dial(elderline) },
                icon = PambiIcons.Call,
            )
            SimpleDivider()
            SimpleRow(
                title = stringResource(R.string.family_cyber_helpline, cyber),
                onClick = { context.dial(cyber) },
                icon = PambiIcons.Call,
            )
        }
    }
}
