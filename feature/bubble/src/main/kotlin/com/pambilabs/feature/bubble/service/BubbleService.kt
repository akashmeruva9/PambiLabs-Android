package com.pambilabs.feature.bubble.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.BubbleController
import com.pambilabs.feature.bubble.BubbleSystem
import com.pambilabs.feature.bubble.GuideRequest
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ask.AskViewModel
import com.pambilabs.feature.bubble.ask.CaptureActivity
import com.pambilabs.feature.bubble.capture.BoxMapper
import com.pambilabs.feature.bubble.capture.GuideFreshness
import com.pambilabs.feature.bubble.capture.Screens
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the bubble on screen while it is switched on, and draws the guide over other apps.
 *
 * A foreground service (type specialUse) only so that phone makers' battery savers don't remove the bubble. While
 * idle it does nothing at all: no polling, no capture, no timers. A picture is taken only when the user taps.
 */
@AndroidEntryPoint
class BubbleService : Service() {
    @Inject lateinit var bus: BubbleBus

    @Inject lateinit var controller: BubbleController

    @Inject lateinit var system: BubbleSystem

    @Inject lateinit var screens: ScreenHelpRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager

    private val ui: Context by lazy { Screens.overlayContext(this) }

    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var tab: EdgeTabView? = null
    private var tabParams: WindowManager.LayoutParams? = null
    private var dismiss: DismissTargetView? = null
    private var hiddenNow = false
    private var minimisedNow = false
    private var menuOpen = false

    /** What a touch outside the pill does (close the menu, keep the bubble); null for the guide's pill. */
    private var pillOutside: (() -> Unit)? = null
    private var layer: GuideLayerView? = null
    private var pill: GuidePillView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var guide: GuideRequest? = null
    private var confirmingOff = false
    private var speaker: StepSpeaker? = null
    private var snap: ValueAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = ui.getSystemService(WindowManager::class.java)
        startInForeground()
        scope.launch {
            combine(bus.bubbleHidden, bus.guide, bus.minimised) { hidden, g, min -> Triple(hidden, g, min) }
                .collect { (hidden, g, min) ->
                    guide = g
                    hiddenNow = hidden
                    if (minimisedNow && !min) restoreFromTab()
                    minimisedNow = min
                    if (g != null) renderGuide() else removeGuide()
                    renderBubble()
                }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            controller.turnOff()
            return START_NOT_STICKY
        }
        if (!system.canDrawOverlays()) {
            // The permission was taken away in the phone's settings: nothing can be shown.
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubbleParams?.let { snapToEdge(it, animate = false) }
        placeTab()
        if (guide != null) renderGuide()
    }

    override fun onDestroy() {
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        snap?.cancel()
        main.removeCallbacks(dockLater)
        removeGuide()
        removePill()
        removeDismissTarget()
        removeTab()
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
        super.onDestroy()
    }

    // --- the notification ---

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.bubble_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.bubble_channel_description)
                setShowBadge(false)
            },
        )
        val turnOff =
            PendingIntent.getService(
                this,
                0,
                Intent(this, BubbleService::class.java).setAction(ACTION_TURN_OFF),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val openApp = open?.let { PendingIntent.getActivity(this, 1, it, PendingIntent.FLAG_IMMUTABLE) }
        val notification: Notification =
            NotificationCompat
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_bubble_notification)
                .setContentTitle(getString(R.string.bubble_notification_title))
                .setContentText(getString(R.string.bubble_notification_text))
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openApp)
                .addAction(0, getString(R.string.bubble_notification_turn_off), turnOff)
                .build()
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    // --- the bubble ---

    private fun renderBubble() {
        val show = !hiddenNow && guide == null && !confirmingOff && !menuOpen
        if (minimisedNow) {
            bubble?.visibility = View.GONE
            if (show && tab == null) addTab()
            tab?.visibility = if (show) View.VISIBLE else View.GONE
        } else {
            tab?.visibility = View.GONE
            if (show && bubble == null) addBubble()
            val wasShown = bubble?.visibility == View.VISIBLE
            bubble?.visibility = if (show) View.VISIBLE else View.GONE
            if (show && !wasShown) {
                bubble?.undock()
                scheduleDock()
            }
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun addBubble() {
        val size = dp(BubbleView.WINDOW_DP)
        val screen = Screens.geometry(ui)
        val params =
            overlayParams(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
                gravity = Gravity.TOP or Gravity.START
                x = BubbleLayout.edgeX(Edge.Right, size, screen.widthPx)
                y = (screen.heightPx * START_HEIGHT).toInt()
            }
        val view =
            BubbleView(
                ui,
                object : BubbleView.Listener {
                    override fun onTouchStart() = main.removeCallbacks(dockLater)

                    override fun onTap() = openPanel(followUp = false)

                    override fun onLongPress() = showMenu()

                    override fun onDragStart() = showDismissTarget()

                    override fun onDrag(
                        dx: Int,
                        dy: Int,
                    ) {
                        snap?.cancel()
                        params.x += dx
                        params.y += dy
                        bubble?.let { runCatching { wm.updateViewLayout(it, params) } }
                        dismiss?.hot = overDismissTarget(params)
                    }

                    override fun onDragEnd() {
                        val drop = overDismissTarget(params)
                        removeDismissTarget()
                        if (drop) controller.turnOff() else snapToEdge(params, animate = true)
                    }

                    override fun onMinimise() = bus.minimise(true)

                    override fun onTurnOff() = confirmTurnOff()
                },
            )
        runCatching { wm.addView(view, params) }.onSuccess {
            bubble = view
            bubbleParams = params
            scheduleDock()
        }
    }

    /** Docks the bubble a few seconds after it was last touched or moved. */
    private fun scheduleDock() {
        main.removeCallbacks(dockLater)
        main.postDelayed(dockLater, DOCK_AFTER_MILLIS)
    }

    private val dockLater = Runnable { bubble?.dock() }

    private fun snapToEdge(
        params: WindowManager.LayoutParams,
        animate: Boolean,
    ) {
        val screen = Screens.geometry(ui)
        val edge = BubbleLayout.nearestEdge(params.x, params.width, screen.widthPx)
        val target = BubbleLayout.edgeX(edge, params.width, screen.widthPx)
        params.y = BubbleLayout.clampY(params.y, params.height, screen.heightPx)
        bubble?.edge = edge
        snap?.cancel()
        if (!animate) {
            params.x = target
            bubble?.let { runCatching { wm.updateViewLayout(it, params) } }
            scheduleDock()
            return
        }
        snap =
            ValueAnimator.ofInt(params.x, target).apply {
                duration = SNAP_MILLIS
                addUpdateListener {
                    params.x = it.animatedValue as Int
                    bubble?.let { v -> runCatching { wm.updateViewLayout(v, params) } }
                }
                start()
            }
        scheduleDock()
    }

    // --- drag to the "×" to turn off ---

    private fun showDismissTarget() {
        if (dismiss != null) return
        val size = dp(DismissTargetView.WINDOW_DP)
        val params =
            overlayParams(
                size,
                size,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(DismissTargetView.BOTTOM_MARGIN_DP) - size / 2
            }
        val v = DismissTargetView(ui)
        runCatching { wm.addView(v, params) }.onSuccess {
            dismiss = v
            v.announceForAccessibility(v.contentDescription)
        }
    }

    private fun overDismissTarget(params: WindowManager.LayoutParams): Boolean {
        if (dismiss == null) return false
        val screen = Screens.geometry(ui)
        val (tx, ty) =
            BubbleLayout.dismissCenter(
                screen.widthPx,
                screen.heightPx,
                dp(DismissTargetView.BOTTOM_MARGIN_DP),
            )
        return BubbleLayout.inDismissZone(
            params.x + params.width / 2,
            params.y + params.height / 2,
            tx,
            ty,
            dp(DismissTargetView.CATCH_RADIUS_DP),
        )
    }

    private fun removeDismissTarget() {
        dismiss?.let { runCatching { wm.removeView(it) } }
        dismiss = null
    }

    // --- minimised: a slim tab on the edge ---

    private fun addTab() {
        val screen = Screens.geometry(ui)
        val w = dp(EdgeTabView.WINDOW_WIDTH_DP)
        val h = dp(EdgeTabView.WINDOW_HEIGHT_DP)
        val from = bubbleParams
        val edge =
            if (from != null) BubbleLayout.nearestEdge(from.x, from.width, screen.widthPx) else Edge.Right
        val params =
            overlayParams(w, h, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
                gravity = Gravity.TOP or Gravity.START
                x = BubbleLayout.edgeX(edge, w, screen.widthPx)
                val centreY = from?.let { it.y + it.height / 2 } ?: (screen.heightPx * START_HEIGHT).toInt()
                y = BubbleLayout.clampY(centreY - h / 2, h, screen.heightPx)
            }
        val v = EdgeTabView(ui, onRestore = { bus.minimise(false) }, onTurnOff = { confirmTurnOff() })
        v.edge = edge
        runCatching { wm.addView(v, params) }.onSuccess {
            tab = v
            tabParams = params
        }
    }

    private fun removeTab() {
        tab?.let { runCatching { wm.removeView(it) } }
        tab = null
        tabParams = null
    }

    private fun placeTab() {
        val v = tab ?: return
        val params = tabParams ?: return
        val screen = Screens.geometry(ui)
        val edge = BubbleLayout.nearestEdge(params.x, params.width, screen.widthPx)
        params.x = BubbleLayout.edgeX(edge, params.width, screen.widthPx)
        params.y = BubbleLayout.clampY(params.y, params.height, screen.heightPx)
        runCatching { wm.updateViewLayout(v, params) }
    }

    private fun openPanel(followUp: Boolean) {
        val launchedAt = System.currentTimeMillis()
        bus.hideBubble(true)
        val intent =
            Intent(this, CaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(AskViewModel.EXTRA_FOLLOW_UP, followUp)
        runCatching { startActivity(intent) }
        // MIUI / HyperOS silently refuses to open an activity from the background without its own pop-up switch.
        // If the panel did not come up, bring the bubble back and say which switch to turn on.
        main.postDelayed({
            if (bus.panelOpenedAtMillis < launchedAt) {
                bus.hideBubble(false)
                if (system.needsXiaomiPopupSwitch()) showXiaomiHint()
            }
        }, LAUNCH_WATCH_MILLIS)
    }

    private fun showXiaomiHint() {
        val open =
            PendingIntent.getActivity(
                this,
                2,
                system.xiaomiPermissionsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val n =
            NotificationCompat
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_bubble_notification)
                .setContentTitle(getString(R.string.bubble_xiaomi_hint_title))
                .setContentText(getString(R.string.bubble_xiaomi_hint_text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.bubble_xiaomi_hint_text)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(HINT_ID, n) }
    }

    /** Long press: tuck the bubble away (Minimise) or turn it off. A touch anywhere else keeps it as it is. */
    private fun showMenu() {
        menuOpen = true
        renderBubble()
        val p = ensurePill()
        p.counter.visibility = View.GONE
        p.text.text = getString(R.string.bubble_menu_title)
        p.secondary.text = getString(R.string.bubble_notification_turn_off)
        p.primary.text = getString(R.string.bubble_action_minimise)
        pillOutside = { closeMenu() }
        p.secondary.setOnClickListener {
            menuOpen = false
            confirmTurnOff()
        }
        p.primary.setOnClickListener {
            closeMenu()
            bus.minimise(true)
        }
        placePill(atTop = false)
        p.announceForAccessibility(p.text.text)
    }

    private fun closeMenu() {
        menuOpen = false
        pillOutside = null
        removePill()
        renderBubble()
    }

    /** Back from the tab: the bubble comes back where the tab was. */
    private fun restoreFromTab() {
        val from = tabParams
        val to = bubbleParams
        if (from != null && to != null) {
            to.y = from.y + from.height / 2 - to.height / 2
            to.x = from.x
            bubble?.let { snapToEdge(to, animate = false) }
        }
        removeTab()
    }

    private fun confirmTurnOff() {
        confirmingOff = true
        menuOpen = false
        renderBubble()
        val p = ensurePill()
        p.counter.visibility = View.GONE
        p.text.text = getString(R.string.bubble_confirm_off)
        p.secondary.text = getString(R.string.bubble_confirm_keep)
        p.primary.text = getString(R.string.bubble_notification_turn_off)
        val keep = {
            confirmingOff = false
            pillOutside = null
            removePill()
            renderBubble()
        }
        pillOutside = keep
        p.secondary.setOnClickListener { keep() }
        p.primary.setOnClickListener {
            confirmingOff = false
            pillOutside = null
            removePill()
            controller.turnOff()
        }
        placePill(atTop = false)
        p.announceForAccessibility(p.text.text)
    }

    // --- the guide ---

    private fun renderGuide() {
        val g = guide ?: return
        val step = g.steps.getOrNull(g.index) ?: return
        val l =
            layer ?: GuideLayerView(ui).also { v ->
                val params =
                    overlayParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    ).apply {
                        // Android 12+ lets touches pass through another app's window only at this opacity or less.
                        alpha = MAX_GUIDE_ALPHA
                        // Same origin as the picture: the whole screen, cutout included.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            layoutInDisplayCutoutMode =
                                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                    }
                runCatching { wm.addView(v, params) }
                layer = v
                v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> mapTarget() }
            }
        val now = Screens.geometry(ui)
        val stale = GuideFreshness.isStale(g.capturedAtMillis, System.currentTimeMillis(), g.captured, now)
        mapTarget()
        val last = g.index == g.steps.lastIndex
        val p = ensurePill()
        p.counter.visibility = View.VISIBLE
        pillOutside = null
        val words = if (stale) getString(R.string.guide_stale) else step.say
        p.text.text = words
        p.counter.text = getString(R.string.guide_step_count, g.index + 1, g.steps.size)
        p.secondary.text = getString(R.string.guide_stop)
        p.secondary.setOnClickListener { stopGuide() }
        when {
            stale || (last && g.moreSteps) -> {
                p.primary.text = getString(R.string.guide_look_again)
                p.primary.setOnClickListener { lookAgain() }
            }

            last -> {
                p.primary.text = getString(R.string.guide_done)
                p.primary.setOnClickListener { stopGuide() }
            }

            else -> {
                p.primary.text = getString(R.string.guide_next)
                p.primary.setOnClickListener { bus.showGuide(g.copy(index = g.index + 1)) }
            }
        }
        val target = l.target
        placePill(atTop = target != null && target.centerY > now.heightPx / 2)
        val spoken = getString(R.string.guide_step_announce, g.index + 1, g.steps.size, words)
        p.announceForAccessibility(spoken)
        speaker().speak(words, g.language)
        // One check when the ring would go stale, then the user is told to look again. No polling.
        main.removeCallbacksAndMessages(STALE_TOKEN)
        if (!stale) {
            val wait = (g.capturedAtMillis + GuideFreshness.MAX_AGE_MILLIS + 50) - System.currentTimeMillis()
            main.postAtTime({
                if (guide ==
                    g
                ) {
                    renderGuide()
                }
            }, STALE_TOKEN, android.os.SystemClock.uptimeMillis() + wait.coerceAtLeast(0))
        }
    }

    private fun mapTarget() {
        val g = guide ?: return
        val l = layer ?: return
        val step = g.steps.getOrNull(g.index)
        val now = Screens.geometry(ui)
        val stale = GuideFreshness.isStale(g.capturedAtMillis, System.currentTimeMillis(), g.captured, now)
        val origin = IntArray(2)
        l.getLocationOnScreen(origin)
        val t = step?.target
        l.target =
            if (!stale && t != null && t.drawable) {
                BoxMapper.map(t.box, g.captured, now, origin[0], origin[1])
            } else {
                null
            }
    }

    private fun lookAgain() {
        bus.showGuide(null)
        openPanel(followUp = true)
    }

    private fun stopGuide() {
        val id = guide?.sessionId
        bus.showGuide(null)
        bus.forgetSession()
        if (id != null) scope.launch { screens.endSession(id) }
    }

    private fun removeGuide() {
        main.removeCallbacksAndMessages(STALE_TOKEN)
        layer?.let { runCatching { wm.removeView(it) } }
        layer = null
        if (!confirmingOff && !menuOpen) removePill()
        speaker?.shutdown()
        speaker = null
    }

    private fun speaker(): StepSpeaker = speaker ?: StepSpeaker(this).also { speaker = it }

    // --- the pill ---

    private fun ensurePill(): GuidePillView {
        pill?.let { return it }
        val v = GuidePillView(ui)
        val params =
            overlayParams(
                pillWidth(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        v.onOutsideTouch = { pillOutside?.invoke() }
        runCatching { wm.addView(v, params) }
        pill = v
        pillParams = params
        return v
    }

    private fun placePill(atTop: Boolean) {
        val v = pill ?: return
        val params = pillParams ?: return
        val d = resources.displayMetrics.density
        params.gravity = (if (atTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
        params.width = pillWidth()
        params.y = ((if (atTop) PILL_TOP_DP else PILL_BOTTOM_DP) * d).toInt()
        runCatching { wm.updateViewLayout(v, params) }
    }

    /** The screen's width less a 12dp margin each side, at most 560dp, so the pill reads as a card. */
    private fun pillWidth(): Int {
        val d = resources.displayMetrics.density
        val screen = Screens.geometry(ui).widthPx
        return minOf(screen - (24 * d).toInt(), (PILL_MAX_DP * d).toInt())
    }

    private fun removePill() {
        pill?.let { runCatching { wm.removeView(it) } }
        pill = null
        pillParams = null
    }

    private fun overlayParams(
        width: Int,
        height: Int,
        flags: Int,
    ) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT,
    )

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 4101
        private const val HINT_ID = 4102
        private const val ACTION_TURN_OFF = "com.pambilabs.feature.bubble.TURN_OFF"
        private const val START_HEIGHT = 0.6
        private const val SNAP_MILLIS = 180L
        private const val DOCK_AFTER_MILLIS = 3000L
        private const val LAUNCH_WATCH_MILLIS = 1500L
        private const val PILL_TOP_DP = 56f
        private const val PILL_BOTTOM_DP = 64f
        private const val PILL_MAX_DP = 560f
        private val STALE_TOKEN = Any()

        /** At most this opaque, so taps pass through to the app underneath (InputManager's limit is 0.8). */
        const val MAX_GUIDE_ALPHA = 0.8f

        internal fun intent(context: Context) = Intent(context, BubbleService::class.java)
    }
}
