package com.pambilabs.core.data.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An activity that is only a see-through step for something drawn over other apps (the bubble's share prompt). It
 * does not count as Pambi's own screens being in front.
 */
interface NotAnAppScreen

/**
 * Counts Pambi's own screens on display. Kept apart from Android so it can be tested. A screen recreated for a
 * rotation or a language change is stopped and started again: the app stays in front through it.
 */
class ScreenCount {
    private var started = 0

    /** A screen came on display; returns whether the app is in front. */
    fun started(): Boolean {
        started++
        return true
    }

    /** A screen left the display; returns whether the app is still in front. */
    fun stopped(recreating: Boolean): Boolean {
        started = (started - 1).coerceAtLeast(0)
        return started > 0 || recreating
    }
}

/**
 * Whether one of Pambi's own screens is on display (the app is in the foreground). The bubble hides itself and keeps
 * quiet while it is, so the app and the bubble never both speak; the app keeps quiet while it is not and the bubble
 * is on. Registered once by the Application.
 */
@Singleton
class AppForeground
    @Inject
    constructor() : Application.ActivityLifecycleCallbacks {
        private val count = ScreenCount()
        private val _inFront = MutableStateFlow(false)

        /** True while any of Pambi's own screens is started. */
        val inFront: StateFlow<Boolean> = _inFront.asStateFlow()

        fun start(app: Application) {
            app.registerActivityLifecycleCallbacks(this)
        }

        override fun onActivityStarted(activity: Activity) {
            if (activity is NotAnAppScreen) return
            _inFront.value = count.started()
        }

        override fun onActivityStopped(activity: Activity) {
            if (activity is NotAnAppScreen) return
            _inFront.value = count.stopped(recreating = activity.isChangingConfigurations)
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }

/**
 * Who says it out loud when a task needs the user, or a reply comes: exactly one of Pambi's app and the bubble, never
 * both. While the app is in front, the app (its chat, its review screens) speaks and the bubble keeps quiet and out
 * of sight. While it is not, the bubble speaks if it is on, and the app keeps quiet; with the bubble off, the app
 * speaks as before.
 */
object WhoSpeaks {
    fun app(
        appInFront: Boolean,
        bubbleOn: Boolean,
    ): Boolean = appInFront || !bubbleOn

    fun bubble(appInFront: Boolean): Boolean = !appInFront
}
