package com.pambilabs.feature.family.link

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleSwitchRow
import com.pambilabs.core.designsystem.SimpleTopBar
import com.pambilabs.feature.family.R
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
    Column(modifier = modifier.fillMaxSize()) {
        SimpleTopBar(title = title, backLabel = stringResource(R.string.family_back), onBack = onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            state.problem?.let {
                SimpleCard(accent = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                    Text(it.asString(), style = MaterialTheme.typography.bodyLarge)
                }
            }
            when (state.step) {
                SetupStep.Scan -> {
                    ScanStep(state, cameraAllowed, cameraRefused, onAllowCamera, camera, onUseCode)
                }

                SetupStep.Redeeming -> {
                    Busy(stringResource(R.string.link_checking))
                }

                SetupStep.CodeWarning -> {
                    CodeWarningStep(state.onCall, onCallAnswer, onUseCamera)
                }

                SetupStep.CodeEntry -> {
                    CodeEntryStep(state, onCodeChanged, onSubmitCode, onUseCamera)
                }

                SetupStep.Consent, SetupStep.Signing -> {
                    state.redeemed?.let {
                        ConsentStep(
                            it,
                            state.scopes,
                            state.step == SetupStep.Signing,
                            onToggleScope,
                            onAccept,
                            onDecline,
                            onReadAgain,
                        )
                    }
                }

                SetupStep.Done -> {
                    state.linked?.let { DoneStep(doneText(it.displayName(someone), it.state), onFinished) }
                }
            }
        }
    }
}

@Composable
private fun ScanStep(
    state: LinkSetupUiState,
    cameraAllowed: Boolean,
    cameraRefused: Boolean,
    onAllowCamera: () -> Unit,
    camera: @Composable () -> Unit,
    onUseCode: () -> Unit,
) {
    Text(stringResource(R.string.link_scan_body), style = MaterialTheme.typography.bodyLarge)
    if (cameraAllowed) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black),
        ) {
            camera()
        }
        if (state.scanNotFamily) {
            Text(
                stringResource(R.string.link_scan_not_family),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    } else {
        SimpleCard {
            Icon(PambiIcons.QrScan, contentDescription = null, modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.link_camera_why), style = MaterialTheme.typography.bodyLarge)
            if (cameraRefused) {
                Text(
                    stringResource(R.string.link_camera_refused),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SimpleButton(stringResource(R.string.link_camera_allow), onClick = onAllowCamera, icon = PambiIcons.QrScan)
        }
    }
    SimpleButton(
        stringResource(R.string.link_use_code),
        onClick = onUseCode,
        tone = SimpleButtonTone.Neutral,
        icon = PambiIcons.Dialpad,
    )
}

@Composable
private fun CodeWarningStep(
    onCall: Boolean,
    onCallAnswer: (Boolean) -> Unit,
    onUseCamera: () -> Unit,
) {
    SimpleCard(accent = true) {
        Icon(PambiIcons.Shield, contentDescription = null, modifier = Modifier.size(40.dp))
        Text(stringResource(R.string.link_code_warning), style = MaterialTheme.typography.bodyLarge)
    }
    if (onCall) {
        SimpleCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
            Text(stringResource(R.string.link_on_call), style = MaterialTheme.typography.bodyLarge)
        }
        SimpleButton(stringResource(R.string.link_call_ended), onClick = { onCallAnswer(false) })
    } else {
        Text(stringResource(R.string.link_on_call_question), style = MaterialTheme.typography.titleLarge)
        SimpleButton(stringResource(R.string.link_on_call_yes), onClick = {
            onCallAnswer(true)
        }, tone = SimpleButtonTone.Neutral)
        SimpleButton(stringResource(R.string.link_on_call_no), onClick = { onCallAnswer(false) })
    }
    SimpleButton(
        stringResource(R.string.link_use_camera),
        onClick = onUseCamera,
        tone = SimpleButtonTone.Neutral,
        icon = PambiIcons.QrScan,
    )
}

@Composable
private fun CodeEntryStep(
    state: LinkSetupUiState,
    onCodeChanged: (String) -> Unit,
    onSubmitCode: () -> Unit,
    onUseCamera: () -> Unit,
) {
    Text(stringResource(R.string.link_code_body), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = state.code,
        onValueChange = onCodeChanged,
        singleLine = true,
        label = { Text(stringResource(R.string.link_code_label)) },
        textStyle = TextStyle(fontSize = 34.sp, letterSpacing = 6.sp, textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
    SimpleButton(stringResource(R.string.link_code_submit), onClick = onSubmitCode, enabled = state.canSubmitCode)
    SimpleButton(stringResource(R.string.link_use_camera), onClick = onUseCamera, tone = SimpleButtonTone.Neutral)
}

@Composable
internal fun ConsentStep(
    redeemed: RedeemedInvite,
    scopes: Set<String>,
    signing: Boolean,
    onToggleScope: (String, Boolean) -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onReadAgain: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = redeemed.link.displayName(stringResource(R.string.family_someone))
    SimpleCard {
        Text(whoText(redeemed, locale), style = MaterialTheme.typography.bodyLarge)
        SimpleButton(
            stringResource(R.string.link_read_again),
            onClick = onReadAgain,
            tone = SimpleButtonTone.Neutral,
            icon = PambiIcons.Replay,
        )
    }
    Text(stringResource(R.string.link_consent_what, name), style = MaterialTheme.typography.titleLarge)
    SimpleCard {
        val shown = redeemed.consent.available.filter { scopeLine(it, name) != null }
        shown.forEachIndexed { i, scope ->
            val notYet = scope in FamilyScopes.NOT_YET
            SimpleSwitchRow(
                title = scopeLine(scope, name)!!.asString(),
                detail = if (notYet) stringResource(R.string.link_scope_not_yet) else null,
                checked = scope in scopes,
                enabled = !notYet && !signing,
                onCheckedChange = { onToggleScope(scope, it) },
            )
            if (i < shown.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SimpleSwitchRow(
            title = scopeLine(FamilyScopes.SOS, name)!!.asString(),
            detail = stringResource(R.string.link_scope_always),
            checked = true,
            enabled = false,
            onCheckedChange = {},
        )
    }
    SimpleCard(accent = true) {
        Icon(PambiIcons.Shield, contentDescription = null, modifier = Modifier.size(36.dp))
        Text(stringResource(R.string.link_promise_never_pay, name), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.link_promise_stop, name), style = MaterialTheme.typography.bodyLarge)
    }
    if (redeemed.link.isCodePath) {
        Text(stringResource(R.string.link_code_cooling_note, name), style = MaterialTheme.typography.bodyMedium)
    }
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
    )
    SimpleButton(
        stringResource(R.string.link_decline, name),
        onClick = onDecline,
        enabled = !signing,
        tone = SimpleButtonTone.Neutral,
    )
}

@Composable
private fun DoneStep(
    message: String,
    onFinished: () -> Unit,
) {
    SimpleCard {
        Icon(PambiIcons.Check, contentDescription = null, modifier = Modifier.size(48.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            modifier =
                Modifier.semantics {
                    liveRegion =
                        LiveRegionMode.Polite
                },
        )
    }
    SimpleButton(stringResource(R.string.family_done), onClick = onFinished)
}

@Composable
internal fun Busy(label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(56.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}
