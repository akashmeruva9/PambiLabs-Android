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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.PambiPalette
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import com.pambilabs.feature.bubble.ui.SectionLabel
import com.pambilabs.feature.bubble.ui.SoftIcon
import com.pambilabs.feature.bubble.ui.Tone
import com.pambilabs.feature.bubble.ui.toneColors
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
        val scroll = rememberScrollState()
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
        ) {
            when (state.stage) {
                BubbleStage.Loading -> Unit
                BubbleStage.Notice -> Notice()
                BubbleStage.Setup -> Setup(state, actions)
                BubbleStage.On -> On(actions)
            }
        }
        when (state.stage) {
            BubbleStage.Notice -> {
                BottomBar(scroll) {
                    Button(
                        onClick = actions.onTurnOn,
                        enabled = !state.turningOn,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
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
                            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }

            BubbleStage.Setup -> {
                BottomBar(scroll) {
                    Button(
                        onClick = actions.onShowBubble,
                        enabled = state.overlayAllowed,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Text(stringResource(R.string.bubble_show_bubble), style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(
                        onClick = actions.onTurnOff,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.bubble_action_turn_off)) }
                }
            }

            else -> {
                Unit
            }
        }
    }
}

/** The actions pinned under the page, with a soft fade over the content when it scrolls beneath them. */
@Composable
private fun BottomBar(
    scroll: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = MaterialTheme.colorScheme.background
    Box {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            content = content,
        )
        if (scroll.canScrollForward) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = -FADE)
                    .fillMaxWidth()
                    .height(FADE)
                    .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))),
            )
        }
    }
}

private val FADE = 24.dp

@Composable
private fun Hero() {
    BubblePreview(56.dp, Modifier.padding(top = 12.dp))
    Text(
        stringResource(R.string.bubble_intro_title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(top = 20.dp).semantics { heading() },
    )
    Text(
        stringResource(R.string.bubble_intro_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Notice() {
    Hero()
    WhatHappens(Modifier.padding(top = 32.dp))
}

/** What the bubble does and does not do: plain rows, each an icon in a soft circle and one sentence. */
@Composable
private fun WhatHappens(modifier: Modifier = Modifier) {
    Column(modifier) {
        SectionLabel(stringResource(R.string.bubble_section_what))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 16.dp)) {
            NoticeRow(BubbleIcons.Eye, R.string.bubble_notice_picture)
            NoticeRow(BubbleIcons.Shield, R.string.bubble_notice_sent)
            NoticeRow(BubbleIcons.Lock, R.string.bubble_notice_secure)
            NoticeRow(BubbleIcons.Touch, R.string.bubble_notice_never)
            NoticeRow(BubbleIcons.Close, R.string.bubble_notice_off)
        }
    }
}

@Composable
private fun NoticeRow(
    icon: ImageVector,
    @StringRes text: Int,
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        SoftIcon(icon)
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = 16.dp, top = 8.dp),
        )
    }
}

@Composable
private fun Setup(
    state: BubbleSettingsUiState,
    actions: BubbleSettingsActions,
) {
    Hero()
    SectionLabel(stringResource(R.string.bubble_section_setup), Modifier.padding(top = 32.dp))
    Column(Modifier.padding(top = 16.dp)) {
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
}

/** One setup step in a vertical stepper: a numbered dot (a green tick once done) joined to the next by a line. */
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
    val colors = MaterialTheme.colorScheme
    val safe = toneColors(Tone.Safe)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (done) safe.surface else colors.secondaryContainer),
            ) {
                if (done) {
                    Icon(
                        BubbleIcons.Check,
                        contentDescription = null,
                        tint = safe.content,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(number.toString(), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (!last) {
                Box(
                    Modifier
                        .padding(vertical = 6.dp)
                        .width(2.dp)
                        .weight(1f)
                        .clip(CircleShape)
                        .background(colors.outlineVariant),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, bottom = if (last) 0.dp else 28.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                stringResource(body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (done) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .padding(top = 12.dp)
                            .clip(CircleShape)
                            .background(safe.surface)
                            .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Icon(
                        BubbleIcons.Check,
                        contentDescription = null,
                        tint = safe.content,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        stringResource(R.string.bubble_step_overlay_done),
                        style = MaterialTheme.typography.labelLarge,
                        color = safe.content,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onClick,
                    shape = CircleShape,
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp),
                ) { Text(stringResource(button)) }
            }
        }
    }
}

@Composable
private fun On(actions: BubbleSettingsActions) {
    BubblePreview(56.dp, Modifier.padding(top = 12.dp))
    Text(
        stringResource(R.string.bubble_status_on_title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.padding(top = 20.dp).semantics { heading() },
    )
    Text(
        stringResource(R.string.bubble_status_on_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    // The one card on the page: the switch, with what turning it off means right under it.
    Column(
        modifier =
            Modifier
                .padding(top = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .toggleable(value = true, role = Role.Switch, onValueChange = { if (!it) actions.onTurnOff() })
                    .padding(horizontal = 18.dp),
        ) {
            Text(
                stringResource(R.string.bubble_switch),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = true, onCheckedChange = null)
        }
        Text(
            stringResource(R.string.bubble_turn_off_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
        )
    }
    FilledTonalButton(
        onClick = actions.onShowBubble,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.bubble_show_bubble)) }
    WhatHappens(Modifier.padding(top = 32.dp))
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
