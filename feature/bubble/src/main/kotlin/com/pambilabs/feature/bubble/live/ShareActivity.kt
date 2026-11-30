package com.pambilabs.feature.bubble.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pambilabs.core.data.app.NotAnAppScreen
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.capture.LiveScreenService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Starts a live screen share from a tap on the bubble. It draws nothing: it asks for the microphone if needed
 * (Android's dialog, once), then Android's own "Start sharing?" dialog, and starts the share while it is in front
 * (Android lets a microphone service start only then). Cancel in either dialog: nothing happens. It does not count
 * as Pambi being in front, so the bubble's card is not hidden by it.
 */
@AndroidEntryPoint
class ShareActivity :
    AppCompatActivity(),
    NotAnAppScreen {
    @Inject lateinit var bus: BubbleBus

    private val then: LiveStart
        get() =
            intent.getStringExtra(EXTRA_THEN)?.let { runCatching { LiveStart.valueOf(it) }.getOrNull() }
                ?: LiveStart.Listen

    private val askForMic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Refused: the share still works with the buttons on the card.
            askForShare.launch(shareIntent())
        }

    private val askForShare =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                runCatching {
                    ContextCompat.startForegroundService(
                        this,
                        LiveScreenService.intent(this, result.resultCode, data, then),
                    )
                }
            }
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bus.panelOpenedAtMillis = System.currentTimeMillis()
        bus.hideBubble(true)
        if (savedInstanceState != null) return
        val micAllowed =
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (micAllowed) askForShare.launch(shareIntent()) else askForMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun onDestroy() {
        if (isFinishing) bus.hideBubble(false)
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun shareIntent(): Intent {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // Android 14+: offer only "entire screen", so there is no app picker to get lost in. The user wants help
        // with whatever is in front of them, across apps.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
    }

    companion object {
        private const val EXTRA_THEN = "then"

        fun intent(
            context: Context,
            then: LiveStart,
        ): Intent =
            Intent(context, ShareActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_THEN, then.name)
    }
}
