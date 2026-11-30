package com.pambilabs.core.designsystem

import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.SecureFlagPolicy

/**
 * Test (debuggable) builds, such as the staging build used for demos and screen recordings, never block
 * screenshots. Release builds always do.
 */
fun Context.allowsScreenCapture(): Boolean = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/**
 * Blocks screenshots and hides the screen in recents while this composable is in the tree (FLAG_SECURE), in release
 * builds. Test builds leave the screen capturable (see [allowsScreenCapture]).
 */
@Composable
fun SecureWindowEffect() {
    if (LocalContext.current.allowsScreenCapture()) return
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** The secure policy for a dialog or sheet holding secrets: SecureOn in release builds, capturable in test builds. */
@Composable
fun secretSurfacePolicy(): SecureFlagPolicy =
    if (LocalContext.current.allowsScreenCapture()) SecureFlagPolicy.Inherit else SecureFlagPolicy.SecureOn
