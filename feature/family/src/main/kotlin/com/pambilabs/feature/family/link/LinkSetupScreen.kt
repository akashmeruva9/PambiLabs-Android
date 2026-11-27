package com.pambilabs.feature.family.link

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.RedeemedInvite
import com.pambilabs.core.designsystem.PambiBrandAvatar
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleIconCircle
import com.pambilabs.core.designsystem.SimpleNote
import com.pambilabs.core.designsystem.SimpleScreen
import com.pambilabs.core.designsystem.SimpleSectionLabel
import com.pambilabs.core.designsystem.SimpleTone
import com.pambilabs.core.designsystem.SimpleTopBar
import com.pambilabs.core.designsystem.simpleToneContainer
import com.pambilabs.feature.family.Busy
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.ScopeChecklist
import com.pambilabs.feature.family.SignPrompt
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.qr.QrScanner
import com.pambilabs.feature.family.scopeLine
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun LinkSetupRoute(
    onFinished: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LinkSetupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val locale = LocalConfiguration.current.locales[0]
    var cameraAllowed by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraRefused by remember { mutableStateOf(false) }
    val askCamera =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            cameraAllowed = granted
            cameraRefused = !granted
        }
    val promptTitle = stringResource(R.string.link_sign_title)
    val promptSubtitle = stringResource(R.string.link_sign_subtitle)

    val spoken = spokenFor(state, locale)
    LaunchedEffect(state.step, state.onCall, state.linked, state.declined) {
        if (spoken != null) viewModel.speak(spoken, locale) else viewModel.stopSpeaking()
    }
    LaunchedEffect(state.declined) { if (state.declined) onFinished() }
    BackHandler(enabled = state.step == SetupStep.CodeEntry || state.step == SetupStep.CodeWarning) {
        if (state.step == SetupStep.CodeEntry || state.step == SetupStep.CodeWarning) viewModel.onUseCamera()
    }

    PambiSimpleTheme {
        LinkSetupScreen(
            state = state,
            cameraAllowed = cameraAllowed,
            cameraRefused = cameraRefused,
            onAllowCamera = { askCamera.launch(Manifest.permission.CAMERA) },
            camera = { QrScanner(onValue = viewModel::onScanned, modifier = Modifier.fillMaxSize()) },
            onUseCode = viewModel::onUseCode,
            onUseCamera = viewModel::onUseCamera,
            onCallAnswer = viewModel::onCallAnswer,
            onCodeChanged = viewModel::onCodeChanged,
            onSubmitCode = viewModel::onSubmitCode,
            onToggleScope = viewModel::onToggleScope,
            onAccept = { activity?.let { viewModel.onAccept(SignPrompt(it, promptTitle, promptSubtitle)) } },
            onDecline = viewModel::onDecline,
            onReadAgain = { spoken?.let { viewModel.speak(it, locale) } },
            onFinished = onFinished,
            onBack = onBack,
            modifier = modifier,
        )
    }
}

/** What is said aloud at each step: the same words as on screen. */
@Composable
private fun spokenFor(
    state: LinkSetupUiState,
    locale: Locale,
): String? =
    when (state.step) {
        SetupStep.CodeWarning -> {
            if (state.onCall) stringResource(R.string.link_on_call) else stringResource(R.string.link_code_warning)
        }

        SetupStep.Consent -> {
            state.redeemed?.let { consentSpeech(it, state.scopes, locale) }
        }

        SetupStep.Done -> {
            state.linked?.let { doneText(it.displayName(stringResource(R.string.family_someone)), it.state) }
        }

        else -> {
            null
        }
    }

@Composable
private fun consentSpeech(
    redeemed: RedeemedInvite,
    scopes: Set<String>,
    locale: Locale,
): String {
    val name = redeemed.link.displayName(stringResource(R.string.family_someone))
    val lines =
        redeemed.consent.available
            .filter { it in scopes }
            .mapNotNull { scopeLine(it, name)?.asString() }
    val promises =
        listOf(stringResource(R.string.link_promise_never_pay, name), stringResource(R.string.link_promise_stop, name))
    return (listOf(whoText(redeemed, locale)) + lines + promises).joinToString(" ")
}

@Composable
private fun whoText(
    redeemed: RedeemedInvite,
    locale: Locale,
): String {
    val other = redeemed.link.other
    val name = redeemed.link.displayName(stringResource(R.string.family_someone))
    val since = other.memberSince?.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
    return when {
        other.phoneLast4 != null && since != null -> {
            stringResource(
                R.string.link_who_phone_since,
                name,
                other.phoneLast4!!,
                since,
            )
        }

        other.phoneLast4 != null -> {
            stringResource(R.string.link_who_phone, name, other.phoneLast4!!)
        }

        else -> {
            stringResource(R.string.link_who, name)
        }
    }
}

@Composable
private fun doneText(
    name: String,
    state: LinkState,
): String =
    if (state == LinkState.CoolingOff) {
        stringResource(R.string.link_done_cooling, name)
    } else {
        stringResource(R.string.link_done_active, name)
    }

@Composable
internal fun LinkSetupScreen(
    state: LinkSetupUiState,
    cameraAllowed: Boolean,
    cameraRefused: Boolean,
    onAllowCamera: () -> Unit,
    camera: @Composable () -> Unit,
    onUseCode: () -> Unit,
    onUseCamera: () -> Unit,
    onCallAnswer: (Boolean) -> Unit,
    onCodeChanged: (String) -> Unit,
    onSubmitCode: () -> Unit,
    onToggleScope: (String, Boolean) -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onReadAgain: () -> Unit,
    onFinished: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val someone = stringResource(R.string.family_someone)
    val title =
        when (state.step) {
            SetupStep.Scan, SetupStep.Redeeming -> {
                stringResource(R.string.link_scan_title)
            }

            SetupStep.CodeWarning, SetupStep.CodeEntry -> {
                stringResource(R.string.link_code_title)
            }

            SetupStep.Consent, SetupStep.Signing -> {
                stringResource(R.string.link_consent_title, state.redeemed?.link?.displayName(someone) ?: someone)
            }

            SetupStep.Done -> {
                stringResource(R.string.link_done_title)
            }
        }
    val redeemed = state.redeemed
    val signing = state.step == SetupStep.Signing
    val bottom: (@Composable ColumnScope.() -> Unit)? =
        when (state.step) {
            SetupStep.Scan -> {
                { ScanActions(cameraAllowed, onAllowCamera, onUseCode) }
            }

            SetupStep.CodeWarning -> {
                { CodeWarningActions(state.onCall, onCallAnswer, onUseCamera) }
            }

            SetupStep.CodeEntry -> {
                {
                    SimpleButton(
                        stringResource(R.string.link_code_submit),
                        onClick = onSubmitCode,
                        enabled = state.canSubmitCode,
                    )
                    SimpleButton(
                        stringResource(R.string.link_use_camera),
                        onClick = onUseCamera,
                        tone = SimpleButtonTone.Quiet,
                        icon = PambiIcons.QrScan,
                    )
                }
            }

            SetupStep.Consent, SetupStep.Signing -> {
                redeemed?.let { r -> { ConsentActions(r, signing, onAccept, onDecline) } }
            }

            SetupStep.Done -> {
                state.linked?.let { { SimpleButton(stringResource(R.string.family_done), onClick = onFinished) } }
            }

            SetupStep.Redeeming -> {
                null
            }
        }
    SimpleScreen(
        modifier = modifier,
        top = { SimpleTopBar(title = title, backLabel = stringResource(R.string.family_back), onBack = onBack) },
        bottom = bottom,
    ) {
        state.problem?.let {
            SimpleNote(
                it.asString(),
                icon = PambiIcons.Warning,
                tone = SimpleTone.Danger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        when (state.step) {
            SetupStep.Scan -> {
                ScanStep(state, cameraAllowed, cameraRefused, camera)
            }

            SetupStep.Redeeming -> {
                Busy(stringResource(R.string.link_checking), icon = PambiIcons.QrScan)
            }

            SetupStep.CodeWarning -> {
                CodeWarningStep(state.onCall)
            }

            SetupStep.CodeEntry -> {
                CodeEntryStep(state, onCodeChanged)
            }

            SetupStep.Consent, SetupStep.Signing -> {
                redeemed?.let { ConsentStep(it, state.scopes, signing, onToggleScope, onReadAgain) }
            }

            SetupStep.Done -> {
                state.linked?.let { DoneStep(doneText(it.displayName(someone), it.state), it.state) }
            }
        }
    }
}

@Composable
private fun ScanStep(
    state: LinkSetupUiState,
    cameraAllowed: Boolean,
    cameraRefused: Boolean,
    camera: @Composable () -> Unit,
) {
    Text(
        stringResource(R.string.link_scan_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (cameraAllowed) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color.Black),
        ) {
            camera()
            ViewfinderCorners(Modifier.fillMaxSize().padding(28.dp))
        }
        if (state.scanNotFamily) {
            SimpleNote(
                stringResource(R.string.link_scan_not_family),
                icon = PambiIcons.Info,
                tone = SimpleTone.Caution,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        ) {
            SimpleIconCircle(PambiIcons.QrScan, tone = SimpleTone.Accent, size = 112.dp)
            Text(
                stringResource(R.string.link_camera_why),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            if (cameraRefused) {
                Text(
                    stringResource(R.string.link_camera_refused),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Four soft corner brackets over the camera, so it is clear where the code goes. */
@Composable
private fun ViewfinderCorners(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val arm = size.minDimension * CORNER_ARM
        val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
        val c = Color.White.copy(alpha = 0.9f)
        val w = size.width
        val h = size.height
        listOf(
            Offset(0f, 0f) to Offset(1f, 1f),
            Offset(w, 0f) to Offset(-1f, 1f),
            Offset(0f, h) to Offset(1f, -1f),
            Offset(w, h) to Offset(-1f, -1f),
        ).forEach { (o, d) ->
            val path =
                Path().apply {
                    moveTo(o.x, o.y + d.y * arm)
                    lineTo(o.x, o.y)
                    lineTo(o.x + d.x * arm, o.y)
                }
            drawPath(path, c, style = stroke)
        }
    }
}

private const val CORNER_ARM = 0.16f

@Composable
private fun ScanActions(
    cameraAllowed: Boolean,
    onAllowCamera: () -> Unit,
    onUseCode: () -> Unit,
) {
    if (!cameraAllowed) {
        SimpleButton(stringResource(R.string.link_camera_allow), onClick = onAllowCamera, icon = PambiIcons.QrScan)
    }
    SimpleButton(
        stringResource(R.string.link_use_code),
        onClick = onUseCode,
        tone = if (cameraAllowed) SimpleButtonTone.Neutral else SimpleButtonTone.Quiet,
        icon = PambiIcons.Dialpad,
    )
}

@Composable
private fun CodeWarningStep(onCall: Boolean) {
    SimpleCard(tone = SimpleTone.Caution) {
        SimpleIconCircle(
            PambiIcons.Shield,
            tone = SimpleTone.Caution,
            container = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
        )
        Text(stringResource(R.string.link_code_warning), style = MaterialTheme.typography.bodyLarge)
    }
    if (onCall) {
        SimpleNote(
            stringResource(R.string.link_on_call),
            icon = PambiIcons.Call,
            tone = SimpleTone.Danger,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
    } else {
        Text(
            stringResource(R.string.link_on_call_question),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun CodeWarningActions(
    onCall: Boolean,
    onCallAnswer: (Boolean) -> Unit,
    onUseCamera: () -> Unit,
) {
    if (onCall) {
        SimpleButton(stringResource(R.string.link_call_ended), onClick = { onCallAnswer(false) })
    } else {
        SimpleButton(stringResource(R.string.link_on_call_no), onClick = { onCallAnswer(false) })
        SimpleButton(
            stringResource(R.string.link_on_call_yes),
            onClick = { onCallAnswer(true) },
            tone = SimpleButtonTone.Neutral,
        )
    }
    SimpleButton(
        stringResource(R.string.link_use_camera),
        onClick = onUseCamera,
        tone = SimpleButtonTone.Quiet,
        icon = PambiIcons.QrScan,
    )
}

@Composable
private fun CodeEntryStep(
    state: LinkSetupUiState,
    onCodeChanged: (String) -> Unit,
) {
    Text(
        stringResource(R.string.link_code_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextField(
        value = state.code,
        onValueChange = onCodeChanged,
        singleLine = true,
        label = { Text(stringResource(R.string.link_code_label)) },
        textStyle =
            MaterialTheme.typography.headlineLarge.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = 6.sp,
                textAlign = TextAlign.Center,
            ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        shape = RoundedCornerShape(24.dp),
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = simpleToneContainer(SimpleTone.Neutral),
                unfocusedContainerColor = simpleToneContainer(SimpleTone.Neutral),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ConsentStep(
    redeemed: RedeemedInvite,
    scopes: Set<String>,
    signing: Boolean,
    onToggleScope: (String, Boolean) -> Unit,
    onReadAgain: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = redeemed.link.displayName(stringResource(R.string.family_someone))
    val whoSpoken = whoText(redeemed, locale)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = whoSpoken },
    ) {
        PambiBrandAvatar(name, 64.dp)
        Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
            Text(name, style = MaterialTheme.typography.titleLarge)
            whoDetail(redeemed, locale)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    SimpleButton(
        stringResource(R.string.link_read_again),
        onClick = onReadAgain,
        tone = SimpleButtonTone.Neutral,
        icon = PambiIcons.Replay,
        compact = true,
    )
    SimpleSectionLabel(stringResource(R.string.link_consent_what, name), modifier = Modifier.padding(top = 8.dp))
    ScopeChecklist(
        scopes = redeemed.consent.available,
        checked = scopes,
        helper = name,
        enabled = !signing,
        onToggle = onToggleScope,
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
        SimpleNote(
            stringResource(R.string.link_promise_never_pay, name),
            icon = PambiIcons.Lock,
            tone = SimpleTone.Safe,
            tinted = false,
        )
        SimpleNote(
            stringResource(R.string.link_promise_stop, name),
            icon = PambiIcons.Check,
            tone = SimpleTone.Safe,
            tinted = false,
        )
        if (redeemed.link.isCodePath) {
            SimpleNote(
                stringResource(R.string.link_code_cooling_note, name),
                icon = PambiIcons.Schedule,
                tone = SimpleTone.Caution,
                tinted = false,
            )
        }
    }
}

@Composable
private fun ConsentActions(
    redeemed: RedeemedInvite,
    signing: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val name = redeemed.link.displayName(stringResource(R.string.family_someone))
    SimpleButton(
        text = if (signing) stringResource(R.string.link_signing) else stringResource(R.string.link_accept, name),
        onClick = onAccept,
        enabled = !signing,
        tone = SimpleButtonTone.Go,
        icon = PambiIcons.Check,
    )
    Text(
        stringResource(R.string.link_accept_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    SimpleButton(
        stringResource(R.string.link_decline, name),
        onClick = onDecline,
        enabled = !signing,
        tone = SimpleButtonTone.Quiet,
    )
}

@Composable
private fun DoneStep(
    message: String,
    state: LinkState,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
    ) {
        SimpleIconCircle(
            if (state == LinkState.CoolingOff) PambiIcons.Schedule else PambiIcons.Check,
            tone = SimpleTone.Safe,
            size = 112.dp,
        )
        Text(
            message,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** The other person's phone and how long they have used Pambi, as one short muted line. */
@Composable
private fun whoDetail(
    redeemed: RedeemedInvite,
    locale: Locale,
): String? {
    val other = redeemed.link.other
    val last4 = other.phoneLast4 ?: return null
    val since = other.memberSince?.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
    return if (since != null) {
        stringResource(R.string.link_who_detail_since, last4, since)
    } else {
        stringResource(R.string.who_phone_ending, last4)
    }
}
