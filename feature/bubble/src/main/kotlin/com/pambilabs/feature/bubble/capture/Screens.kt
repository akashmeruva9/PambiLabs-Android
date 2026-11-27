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
    fun geometry(context: Context): ScreenGeometry {
        val wm = context.getSystemService(WindowManager::class.java)
        val display = defaultDisplay(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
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
