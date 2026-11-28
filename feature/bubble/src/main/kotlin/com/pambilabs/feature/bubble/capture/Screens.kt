package com.pambilabs.feature.bubble.capture

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.pambilabs.core.data.screen.ScreenGeometry

/** The default display's real size (system bars and cutouts included) and rotation, right now. */
internal object Screens {
    /**
     * A visual context for overlay windows on the default display. A service is not a visual context: asking it for
     * the WindowManager is flagged on Android 11+ and can give the wrong metrics (One UI, Android 17). Each service
     * creates this once and uses it for its windows and for [geometry].
     */
    fun overlayContext(context: Context): Context {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return context
        val display = defaultDisplay(context)
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.createWindowContext(display, type, null)
            } else {
                context.createDisplayContext(display).createWindowContext(type, null)
            }
        }.getOrDefault(context)
    }

    /**
     * [context] in the language the user picked inside Pambi (per-app language), which a service and its overlay
     * windows do not follow by themselves when it changes while they run. If that language's resources are not on
     * the phone (a bundle split never downloaded), Android falls back to the default strings: English, never missing.
     */
    @android.annotation.SuppressLint("AppBundleLocaleChanges")
    fun localized(context: Context): Context {
        val tags =
            androidx.appcompat.app.AppCompatDelegate
                .getApplicationLocales()
                .toLanguageTags()
        if (tags.isEmpty()) return context
        val config = android.content.res.Configuration(context.resources.configuration)
        config.setLocales(android.os.LocaleList.forLanguageTags(tags))
        return context.createConfigurationContext(config)
    }

    /** [context] should come from [overlayContext] (or be an activity). */
    fun geometry(context: Context): ScreenGeometry {
        val display = defaultDisplay(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            ScreenGeometry(bounds.width(), bounds.height(), display.rotation)
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(m)
            ScreenGeometry(m.widthPixels, m.heightPixels, display.rotation)
        }
    }

    fun densityDpi(context: Context): Int = context.resources.displayMetrics.densityDpi

    private fun defaultDisplay(context: Context): Display =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
}
