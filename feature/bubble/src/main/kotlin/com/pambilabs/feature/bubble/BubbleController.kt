package com.pambilabs.feature.bubble

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.feature.bubble.service.BubbleService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** What the phone allows the bubble to do. Kept apart from Android so the settings screen can be tested. */
interface BubbleSystem {
    fun canDrawOverlays(): Boolean

    /** The microphone may be used (the user allowed it). */
    fun micAllowed(): Boolean

    /** Xiaomi, Redmi and POCO (MIUI / HyperOS) need one more switch for the panel to open from the bubble. */
    fun needsXiaomiPopupSwitch(): Boolean

    fun startBubble()

    fun stopBubble()

    /** The system page for "Display over other apps". */
    fun overlaySettingsIntent(): Intent

    /** MIUI's own permission page for the app, where "Display pop-up windows while running in the background" is. */
    fun xiaomiPermissionsIntent(): Intent
}

@Singleton
internal class AndroidBubbleSystem
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : BubbleSystem {
        override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

        override fun micAllowed(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        override fun needsXiaomiPopupSwitch(): Boolean =
            Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

        override fun startBubble() {
            if (!canDrawOverlays()) return
            ContextCompat.startForegroundService(context, Intent(context, BubbleService::class.java))
        }

        override fun stopBubble() {
            context.stopService(Intent(context, BubbleService::class.java))
        }

        override fun overlaySettingsIntent(): Intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null))

        override fun xiaomiPermissionsIntent(): Intent =
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", context.packageName)
    }

/** Turning the bubble on and off, from Settings, the notification or a long press on the bubble. */
@Singleton
class BubbleController
    @Inject
    constructor(
        private val prefs: BubblePrefs,
        private val screens: ScreenHelpRepository,
        private val system: BubbleSystem,
        private val bus: BubbleBus,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        /**
         * Turning off from anywhere also stops a live screen share, and takes back the screen-help consent (DPDP: withdrawing is as easy as giving),
         * so turning on again shows the notice again. The bubble goes away at once; the server is told in the
         * background, and a failure there does not keep the bubble on.
         */
        fun turnOff() {
            bus.stopSharing()
            system.stopBubble()
            bus.minimise(false)
            bus.showGuide(null)
            bus.forgetSession()
            scope.launch {
                prefs.setEnabled(false)
                prefs.setConsentGiven(false)
                screens.withdrawConsent()
            }
        }

        /** Records the user's own "Turn on". */
        suspend fun giveConsent(): Boolean {
            val ok = screens.grantConsent() is ScreenResult.Success
            if (ok) prefs.setConsentGiven(true)
            return ok
        }

        /** Brings the bubble back when the app opens, if the user left it on (after a restart or an update). */
        suspend fun resumeIfEnabled() {
            if (prefs.enabled.first() && prefs.consentGiven.first() && system.canDrawOverlays()) system.startBubble()
        }

        /** Shows the bubble, once consent is given and the overlay is allowed. */
        suspend fun start() {
            prefs.setEnabled(true)
            system.startBubble()
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class BubbleModule {
    @Binds
    abstract fun bindSystem(impl: AndroidBubbleSystem): BubbleSystem

    @Binds
    abstract fun bindPhoneVoice(
        impl: com.pambilabs.feature.bubble.live.AndroidPhoneVoice,
    ): com.pambilabs.feature.bubble.live.PhoneVoice
}
