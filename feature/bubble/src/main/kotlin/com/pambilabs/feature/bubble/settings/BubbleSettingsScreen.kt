package com.pambilabs.feature.bubble.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiListDivider
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.PambiTag
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import kotlinx.serialization.Serializable

/** The bubble's own settings page, opened from Settings. */
@Serializable
data object BubbleSettingsDestination

/** What the screen asks the system to do; the route turns these into intents and permission requests. */
class BubbleSettingsActions(
    val onBack: () -> Unit = {},
    val onTurnOn: () -> Unit = {},
    val onOpenOverlaySetting: () -> Unit = {},
    val onOpenXiaomiSetting: () -> Unit = {},
    val onShowBubble: () -> Unit = {},
    val onTurnOff: () -> Unit = {},
)

@Composable
fun BubbleSettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BubbleSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // Asked just in time, right after "Turn on": the bubble's notification is where it can be turned off.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    BubbleSettingsScreen(
        state = state,
        actions =
            BubbleSettingsActions(
                onBack = onBack,
                onTurnOn = {
                    if (needsNotificationPermission(
                            context,
                        )
                    ) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.onTurnOn()
                },
                onOpenOverlaySetting = { context.open(viewModel.overlayIntent()) },
                onOpenXiaomiSetting = { context.open(viewModel.xiaomiIntent()) },
                onShowBubble = viewModel::onShowBubble,
                onTurnOff = viewModel::onTurnOff,
            ),
        modifier = modifier,
    )
}

private fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

private fun Context.open(intent: Intent) {
    // Some phones lack the exact page; the app's own details page is the fallback.
    runCatching { startActivity(intent) }.onFailure {
        runCatching {
            startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.fromParts("package", packageName, null)),
            )
        }
    }
}

@Composable
fun BubbleSettingsScreen(
    state: BubbleSettingsUiState,
    actions: BubbleSettingsActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            IconButton(onClick = actions.onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    BubbleIcons.Back,
                    contentDescription = stringResource(R.string.bubble_back),
                    modifier = Modifier.mirrorInRtl(),
                )
            }
            Text(
                stringResource(R.string.bubble_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
        ) {
            when (state.stage) {
                BubbleStage.Loading -> Unit
                BubbleStage.Notice -> Notice(state, actions)
                BubbleStage.Setup -> Setup(state, actions)
                BubbleStage.On -> On(actions)
            }
        }
    }
}

@Composable
private fun Hero() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        BubblePreview(56.dp)
        Spacer(Modifier.size(16.dp))
        Text(
            stringResource(R.string.bubble_intro_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
    Text(
        stringResource(R.string.bubble_intro_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun Notice(
    state: BubbleSettingsUiState,
    actions: BubbleSettingsActions,
) {
    Hero()
    WhatHappens(Modifier.padding(top = 20.dp))
    Button(
        onClick = actions.onTurnOn,
        enabled = !state.turningOn,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 56.dp),
    ) {
        if (state.turningOn) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp),
            )
            Text(stringResource(R.string.bubble_turning_on), modifier = Modifier.padding(start = 10.dp))
        } else {
            Text(stringResource(R.string.bubble_turn_on), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (state.failed) {
        Text(
            stringResource(R.string.bubble_error_network),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun WhatHappens(modifier: Modifier = Modifier) {
    Column(modifier) {
        PambiSectionHeader(stringResource(R.string.bubble_section_what))
        PambiGroupedCard(Modifier.padding(top = 8.dp)) {
            NoticeRow(BubbleIcons.Eye, R.string.bubble_notice_picture)
            NoticeRow(BubbleIcons.Shield, R.string.bubble_notice_sent)
            NoticeRow(BubbleIcons.Lock, R.string.bubble_notice_secure)
            NoticeRow(BubbleIcons.Touch, R.string.bubble_notice_never, accent = true)
            NoticeRow(BubbleIcons.Close, R.string.bubble_notice_off, last = true)
        }
    }
}

@Composable
private fun NoticeRow(
    icon: ImageVector,
    @StringRes text: Int,
    accent: Boolean = false,
    last: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        PambiIconAvatar(icon, 36.dp, accent = accent)
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = 12.dp, top = 6.dp),
        )
    }
    if (!last) PambiListDivider(startIndent = 62.dp)
}

@Composable
private fun Setup(
    state: BubbleSettingsUiState,
    actions: BubbleSettingsActions,
) {
    Hero()
    PambiSectionHeader(stringResource(R.string.bubble_section_setup), modifier = Modifier.padding(top = 20.dp))
    PambiGroupedCard(Modifier.padding(top = 8.dp)) {
        StepRow(
            number = 1,
            title = R.string.bubble_step_overlay_title,
            body = R.string.bubble_step_overlay_body,
            done = state.overlayAllowed,
            button = R.string.bubble_step_overlay_button,
            onClick = actions.onOpenOverlaySetting,
            last = !state.showXiaomiStep,
        )
        if (state.showXiaomiStep) {
            StepRow(
                number = 2,
                title = R.string.bubble_step_xiaomi_title,
                body = R.string.bubble_step_xiaomi_body,
                done = false,
                button = R.string.bubble_step_xiaomi_button,
                onClick = actions.onOpenXiaomiSetting,
                last = true,
            )
        }
    }
    Button(
        onClick = actions.onShowBubble,
        enabled = state.overlayAllowed,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.bubble_show_bubble), style = MaterialTheme.typography.titleMedium) }
    OutlinedButton(
        onClick = actions.onTurnOff,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.bubble_action_turn_off)) }
}

@Composable
private fun StepRow(
    number: Int,
    @StringRes title: Int,
    @StringRes body: Int,
    done: Boolean,
    @StringRes button: Int,
    onClick: () -> Unit,
    last: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(32.dp),
        ) {
            Canvas(Modifier.size(32.dp)) {
                drawCircle(if (done) PambiPalette.Signal else PambiPalette.Mute.copy(alpha = 0.3f))
            }
            if (done) {
                Icon(
                    BubbleIcons.Check,
                    contentDescription = null,
                    tint = PambiPalette.Ink,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Text(number.toString(), style = MaterialTheme.typography.titleSmall)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (done) {
                PambiTag(
                    stringResource(R.string.bubble_step_overlay_done),
                    accent = true,
                    modifier = Modifier.padding(top = 10.dp),
                )
            } else {
                OutlinedButton(
                    onClick = onClick,
                    shape = CircleShape,
                    modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp),
                ) { Text(stringResource(button)) }
            }
        }
    }
    if (!last) PambiListDivider(startIndent = 58.dp)
}

@Composable
private fun On(actions: BubbleSettingsActions) {
    PambiGroupedCard(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            BubblePreview(48.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    stringResource(R.string.bubble_status_on_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.bubble_status_on_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        PambiListDivider(startIndent = 0.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .toggleable(value = true, role = Role.Switch, onValueChange = { if (!it) actions.onTurnOff() })
                    .padding(horizontal = 16.dp),
        ) {
            Text(
                stringResource(R.string.bubble_switch),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = true, onCheckedChange = null)
        }
    }
    PambiInfoNote(stringResource(R.string.bubble_turn_off_note), modifier = Modifier.padding(top = 12.dp))
    OutlinedButton(
        onClick = actions.onShowBubble,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.bubble_show_bubble)) }
    WhatHappens(Modifier.padding(top = 20.dp))
    Spacer(Modifier.height(8.dp))
}

/** The bubble as it looks over other apps: Pambi's mark on an ink disc with a light rim. Decorative. */
@Composable
internal fun BubblePreview(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val c = Offset(s / 2, s / 2)
        val rim = s * RIM
        drawCircle(PambiPalette.Bone, s / 2, c)
        drawCircle(PambiPalette.Ink, s / 2 - rim, c)
        val k = (s - 2 * rim) / 100f
        val m = 0.8f * k

        fun o(
            x: Float,
            y: Float,
        ) = Offset(rim + (29f + x * 0.8f) * k, rim + (-6f + y * 0.8f) * k)
        drawLine(PambiPalette.Bone, o(5.5f, 65.5f), o(5.5f, 112.5f), strokeWidth = 12f * m, cap = StrokeCap.Round)
        drawCircle(PambiPalette.Bone, 14.5f * m, o(20f, 80f), style = Stroke(12f * m))
        drawCircle(PambiPalette.Signal, 7.8f * m, o(48.5f, 56f))
    }
}

private const val RIM = 0.05f
