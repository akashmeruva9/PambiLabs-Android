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
