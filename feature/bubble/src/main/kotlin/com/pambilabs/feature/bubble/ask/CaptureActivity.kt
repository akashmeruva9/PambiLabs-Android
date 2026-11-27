package com.pambilabs.feature.bubble.ask

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pambilabs.core.data.screen.AppIntents
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.capture.CaptureService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Opened by a tap on the bubble. It asks Android for one screen capture (the system's own consent dialog, every
 * time), starts the capture service while this activity is visible, and then shows the answer panel over the
 * dimmed app. It draws nothing until the picture is taken, so it is never in the picture itself.
 */
@AndroidEntryPoint
class CaptureActivity : AppCompatActivity() {
    @Inject lateinit var bus: BubbleBus

    private val viewModel: AskViewModel by viewModels()

    private val askForCapture =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                ContextCompat.startForegroundService(this, CaptureService.intent(this, result.resultCode, data))
            } else {
                // The user pressed Cancel in Android's dialog: nothing was captured, nothing to say.
                finish()
            }
        }

    private val askForMic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.startListening() else viewModel.onMicRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        bus.panelOpenedAtMillis = System.currentTimeMillis()
        bus.hideBubble(true)
        if (savedInstanceState == null) {
            bus.clearCapture()
            askForCapture.launch(captureIntent())
        }
        lifecycleScope.launch {
            bus.capture.filterNotNull().collect { outcome ->
                // From here on, this window holds the answer: keep it out of screenshots and the recents list.
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                viewModel.onCapture(outcome, micAllowed = micGranted())
                // The bus does not keep the picture: the view model holds it, in memory, until it is not needed.
                bus.clearCapture()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.effect.collect { effect ->
                    when (effect) {
                        is AskEffect.ShowGuide -> {
                            bus.showGuide(effect.request)
                            finish()
                        }

                        is AskEffect.OpenChat -> {
                            openChat(effect.chatId)
                            finish()
                        }

                        AskEffect.Close -> {
                            finish()
                        }
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this) { viewModel.onClose() }
        setContent {
            PambiTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                AskPanel(
                    state = state,
                    actions =
                        AskActions(
                            onClose = viewModel::onClose,
                            onMinimise = ::onMinimise,
                            onMic = ::onMic,
                            onQuickAction = viewModel::onQuickAction,
                            onDoThisForMe = viewModel::onDoThisForMe,
                            onTypeInstead = viewModel::onTypeInstead,
                            onTypedChanged = viewModel::onTypedChanged,
                            onTypedSent = viewModel::onTypedSent,
                            onReplay = viewModel::onReplay,
                            onStopSpeaking = viewModel::onStopSpeaking,
                            onShowMe = viewModel::onShowMe,
                            onRetry = viewModel::onRetry,
                            onGoalChanged = viewModel::onGoalChanged,
                            onGoalBack = viewModel::onGoalBack,
                            onGoalConfirmed = viewModel::onGoalConfirmed,
                            onScamAction = ::onScamAction,
                        ),
                )
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) bus.hideBubble(false)
        super.onDestroy()
    }

    private fun captureIntent(): Intent {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // Android 14+: offer only "entire screen", so there is no app picker to get lost in. The user wants help
        // with what is in front of them.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
    }

    /** The panel's "–": close it like Close does, and leave only a slim tab on the edge. */
    private fun onMinimise() {
        bus.minimise(true)
        viewModel.onClose()
    }

    private fun micGranted() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun onMic() {
        val listening = viewModel.state.value.phase == AskPhase.Listening
        if (listening || micGranted()) viewModel.onMicTapped() else askForMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun onScamAction(action: ScamAction) {
        val target = action.target ?: return
        val intent =
            when (action.kind) {
                // Dial only: the user presses call themselves.
                ScamActionKind.Call -> Intent(Intent.ACTION_DIAL, target.toUri())

                ScamActionKind.OpenUrl -> Intent(Intent.ACTION_VIEW, target.toUri())

                else -> return
            }
        runCatching { startActivity(intent) }
    }

    private fun openChat(chatId: String) {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppIntents.EXTRA_OPEN_CHAT, chatId)
        runCatching { startActivity(launch) }
    }
}
