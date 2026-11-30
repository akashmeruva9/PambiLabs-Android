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
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.app.AppForeground
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.screen.AppIntents
import com.pambilabs.core.data.screen.GuideGesture
import com.pambilabs.core.data.screen.OpenApp
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.BubbleController
import com.pambilabs.feature.bubble.BubbleSystem
import com.pambilabs.feature.bubble.GuideRequest
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.backendCode
import com.pambilabs.feature.bubble.capture.BoxMapper
import com.pambilabs.feature.bubble.capture.GuideFreshness
import com.pambilabs.feature.bubble.capture.PxRect
import com.pambilabs.feature.bubble.capture.ScreenSettle
import com.pambilabs.feature.bubble.capture.Screens
import com.pambilabs.feature.bubble.live.BubbleOption
import com.pambilabs.feature.bubble.live.BubbleOptions
import com.pambilabs.feature.bubble.live.LiveCard
import com.pambilabs.feature.bubble.live.LiveCardActions
import com.pambilabs.feature.bubble.live.LiveControls
import com.pambilabs.feature.bubble.live.LiveConversation
import com.pambilabs.feature.bubble.live.LiveMenu
import com.pambilabs.feature.bubble.live.LivePhase
import com.pambilabs.feature.bubble.live.LiveStart
import com.pambilabs.feature.bubble.live.LiveTranscript
import com.pambilabs.feature.bubble.live.LiveUiState
import com.pambilabs.feature.bubble.live.OverlayComposeView
import com.pambilabs.feature.bubble.live.PhoneVoice
import com.pambilabs.feature.bubble.live.ShareActivity
import com.pambilabs.feature.bubble.live.hasNextAction
import com.pambilabs.feature.bubble.live.label
import com.pambilabs.feature.bubble.live.stopNeeded
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Keeps the bubble on screen while it is switched on, the small live card beside it while the screen is shared,
 * and the guide (a hand pointing at what to tap) over other apps.
 *
 * A foreground service (type specialUse) only so that phone makers' battery savers don't remove the bubble. While
 * idle it does nothing at all: no polling, no capture, no timers. The screen is shared only after the user taps the
 * bubble and agrees in Android's own dialog (see LiveScreenService).
 */
@AndroidEntryPoint
class BubbleService : Service() {
    @Inject lateinit var bus: BubbleBus

    @Inject lateinit var controller: BubbleController

    @Inject lateinit var system: BubbleSystem

    @Inject lateinit var screens: ScreenHelpRepository

    @Inject lateinit var conversation: LiveConversation

    @Inject lateinit var chats: ChatRepository

    @Inject lateinit var voice: PhoneVoice

    @Inject lateinit var foreground: AppForeground

    @Inject lateinit var locales: LocaleManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager

    private val ui: Context by lazy { Screens.overlayContext(this) }

    // The words on the pill and in the menu follow the language picked inside Pambi, even when it changes while the
    // bubble runs (a service does not get that change by itself).
    private var wordsTags: String? = null
    private var words: android.content.res.Resources? = null

    override fun getResources(): android.content.res.Resources {
        val tags =
            androidx.appcompat.app.AppCompatDelegate
                .getApplicationLocales()
                .toLanguageTags()
        val cached = words
        if (cached != null && tags == wordsTags) return cached
        val fresh = Screens.localized(baseContext ?: return super.getResources()).resources
        words = fresh
        wordsTags = tags
        return fresh
    }

    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var tab: EdgeTabView? = null
    private var tabParams: WindowManager.LayoutParams? = null
    private var dismiss: DismissTargetView? = null
    private var hiddenNow = false

    /** Pambi's own app is in front: everything here is out of sight and quiet until the user leaves it. */
    private var inAppNow = false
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

    // The live card.
    private var card: OverlayComposeView? = null
    private var cardParams: WindowManager.LayoutParams? = null
    private var liveNow = false
    private var cardOpen = true
    private var lastState = LiveUiState()

    /** The long-press menu while sharing (Compose state: the overlay redraws itself). */
    private val liveMenu = androidx.compose.runtime.mutableStateOf(false)

    /** This share's conversation, opened from the menu; never shown by itself. */
    private val liveTranscript = androidx.compose.runtime.mutableStateOf(false)

    /** The chat whose task waits for the user's OK (an approval, a review, a question), or null. */
    private val needsYou = androidx.compose.runtime.mutableStateOf<String?>(null)

    /** The options a tap on the bubble opens (not sharing). The window exists only while they are open. */
    private var options: OverlayComposeView? = null
    private var optionsParams: WindowManager.LayoutParams? = null

    /** When a touch outside last closed the options: that same touch on the bubble must not open them again. */
    private var optionsClosedAt = 0L

    private fun moodOf(s: LiveUiState): BubbleMood =
        when {
            !liveNow -> BubbleMood.Idle
            s.phase == LivePhase.Listening -> BubbleMood.Listening
            s.phase == LivePhase.Looking -> BubbleMood.Thinking
            s.speaking -> BubbleMood.Speaking
            else -> BubbleMood.Idle
        }

    /**
     * Voice only by default. Words on screen only when the user chose "Show words" for this share, for TalkBack, or
     * when neither Pambi's voice nor the phone's could say the answer or the problem.
     */
    private fun wordsNeeded(s: LiveUiState): Boolean =
        s.showWords ||
            (s.voiceFailed && (s.phase == LivePhase.Answer || s.phase == LivePhase.Problem)) ||
            screenReaderOn()

    private fun screenReaderOn(): Boolean =
        getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    private var capturingNow = false

    // Watching the screen after the user's touch during the guide, to look again by itself.
    private var watcher: Job? = null
    private var autoAdvance = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = ui.getSystemService(WindowManager::class.java)
        startInForeground()
        scope.launch {
            combine(
                combine(bus.bubbleHidden, foreground.inFront, ::Pair),
                bus.guide,
                bus.minimised,
                bus.live,
                conversation.state,
            ) { (shareDialog, inApp), g, min, live, s ->
                Overlay(shareDialog, inApp, g, min, live, s)
            }.collect { o ->
                val guideChanged = guide != o.guide
                guide = o.guide
                inAppNow = o.inApp
                hiddenNow = BubbleRules.overlayHidden(shareDialog = o.hidden, appInFront = o.inApp)
                if (minimisedNow && !o.minimised) restoreFromTab()
                minimisedNow = o.minimised
                liveNow = o.live
                cardOpen = o.state.open
                lastState = o.state
                bubble?.mood = moodOf(o.state)
                bubble?.level = o.state.level
                if (guideChanged) {
                    if (o.guide != null) renderGuide() else removeGuide()
                }
                if (o.live || hiddenNow || o.minimised || o.guide != null) closeOptions()
                renderBubble()
                renderCard()
                renderGuideShown()
            }
        }
        scope.launch { bus.capturing.collect { setCapturing(it) } }
        scope.launch { watchNeedsYou() }
    }

    /**
     * A task waits for the user (an approval, a review, a question): the bubble gets a badge and Pambi says "I need
     * your OK". The bubble only takes the user to the app; the OK itself is given there (rules §1A). Fed from what
     * the app already keeps on the phone; no extra network calls.
     */
    private suspend fun watchNeedsYou() {
        var seen: Set<String>? = null
        chats.chats().collect { list ->
            val waiting = list.filter { it.status == TaskStatus.NeedsYou }
            val ids = waiting.map { it.id }.toSet()
            val fresh = waiting.firstOrNull { seen?.contains(it.id) == false }
            needsYou.value = waiting.firstOrNull()?.id
            bubble?.needsYou = needsYou.value != null
            // Said only when a wait begins while the bubble is up, never over Pambi listening or speaking, and never
            // while Pambi's app is in front (the app tells the user itself; one voice, not two). In the task's language.
            val inApp = foreground.inFront.value
            if (fresh != null && BubbleRules.saysNeedsYou(true, appInFront = inApp, busyWithVoice = busyWithVoice())) {
                val language =
                    BubbleRules.needsYouLanguage(
                        taskTitle = fresh.title,
                        taskLastText = fresh.lastText,
                        conversation = bus.lastLanguage,
                        appLanguage = locales.currentLanguage()?.backendCode(),
                    )
                voice.sayLine(R.string.bubble_needs_you_say, language)
            }
            seen = ids
        }
    }

    private fun busyWithVoice(): Boolean {
        val s = conversation.state.value
        return liveNow && (s.phase == LivePhase.Listening || s.phase == LivePhase.Looking || s.speaking)
    }

    // --- the options a tap opens (not sharing) ---

    /**
     * 2–4 large options beside the bubble: Needs your OK (only when a task waits), Help me on this screen, Is this a
     * scam?, Talk to Pambi. Pambi says nothing; TalkBack reads them. A touch outside or on the bubble closes them.
     * The window's listener only notices touches outside (ACTION_OUTSIDE); clicks inside reach Compose as usual.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun openOptions() {
        if (options != null) return
        val shown = BubbleOption.shown(needsYou = needsYou.value != null)
        val host = OverlayComposeView(ui)
        val params =
            overlayParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            )
        host.view.setOnTouchListener { _, e ->
            if (e.action == android.view.MotionEvent.ACTION_OUTSIDE) {
                closeOptions()
                optionsClosedAt = android.os.SystemClock.uptimeMillis()
            }
            false
        }
        host.create {
            PambiTheme {
                val localized = remember { Screens.localized(ui) }
                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides localized.resources.configuration,
                ) {
                    BubbleOptions(options = shown, onPick = ::onOption, towardsEnd = bubbleOnRight())
                }
            }
        }
        // Re-placed once measured, so the stack lines up with the bubble's bottom.
        host.view.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top !=
                oldBottom - oldTop
            ) {
                optionsParams?.let { placeBeside(v, it, gapDp = 0f, measured = true) }
            }
        }
        runCatching { wm.addView(host.view, params) }
            .onSuccess {
                options = host
                optionsParams = params
                main.removeCallbacks(dockLater)
                bubble?.undock()
                placeBeside(host.view, params, gapDp = 0f, measured = true)
                val names = shown.joinToString(", ") { getString(it.label()) }
                host.view.announceForAccessibility(getString(R.string.bubble_options_announce, names))
            }.onFailure { host.destroy() }
    }

    private fun closeOptions() {
        val o = options ?: return
        runCatching { wm.removeView(o.view) }
        o.destroy()
        options = null
        optionsParams = null
        scheduleDock()
    }

    private fun onOption(option: BubbleOption) {
        closeOptions()
        when (option) {
            BubbleOption.NeedsYou -> openNeedsYou()
            BubbleOption.HelpOnScreen -> openShare(LiveStart.Listen)
            BubbleOption.ScamCheck -> openShare(LiveStart.ScamCheck)
            BubbleOption.TalkToPambi -> talkToPambi()
        }
    }

    /** "Talk to Pambi": the app opens on a new chat, listening if the microphone is allowed. */
    private fun talkToPambi() {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppIntents.EXTRA_OPEN_CHAT, UUID.randomUUID().toString())
            .putExtra(AppIntents.EXTRA_CHAT_LISTEN, true)
        runCatching { startActivity(launch) }
    }

    /** Opens the waiting task's chat in the app, where its review or approval card is. */
    private fun openNeedsYou() {
        val chat = needsYou.value ?: return
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppIntents.EXTRA_OPEN_CHAT, chat)
        runCatching { startActivity(launch) }
        // Pambi's own app is in front now (its review screens hide themselves anyway).
        if (liveNow) bus.stopSharing()
    }

    /** "Report scam": the app opens this check with its report sheet; the user confirms the report there. */
    private fun reportScam(checkId: String) {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppIntents.EXTRA_SCAM_REPORT, checkId)
        runCatching { startActivity(launch) }
        bus.stopSharing()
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
        placeCard()
        if (guide != null) renderGuide()
    }

    override fun onDestroy() {
        closeOptions()
        stopWatching()
        removeCard()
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
            bubble?.live = liveNow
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

                    override fun onTap() {
                        when {
                            // While sharing a tap asks again, as before.
                            liveNow -> conversation.onBubbleTap()

                            options != null -> closeOptions()

                            android.os.SystemClock.uptimeMillis() - optionsClosedAt < REOPEN_GUARD_MILLIS -> Unit

                            else -> openOptions()
                        }
                    }

                    override fun onLongPress() = if (liveNow) openLiveMenu() else showMenu()

                    override fun onDragStart() {
                        closeOptions()
                        showDismissTarget()
                    }

                    override fun onDrag(
                        dx: Int,
                        dy: Int,
                    ) {
                        snap?.cancel()
                        params.x += dx
                        params.y += dy
                        bubble?.let { runCatching { wm.updateViewLayout(it, params) } }
                        placeCard()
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
            view.needsYou = needsYou.value != null
            scheduleDock()
        }
    }

    /** Docks the bubble a few seconds after it was last touched or moved. */
    private fun scheduleDock() {
        main.removeCallbacks(dockLater)
        main.postDelayed(dockLater, DOCK_AFTER_MILLIS)
    }

    /** The bubble stays out in full while its card is open beside it. */
    private val dockLater =
        Runnable { if (card?.view?.visibility != View.VISIBLE && options == null) bubble?.dock() }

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
            placeCard()
            scheduleDock()
            return
        }
        snap =
            ValueAnimator.ofInt(params.x, target).apply {
                duration = SNAP_MILLIS
                addUpdateListener {
                    params.x = it.animatedValue as Int
                    bubble?.let { v -> runCatching { wm.updateViewLayout(v, params) } }
                    placeCard()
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

    /** Android's "Start sharing?" dialog, through a see-through activity; the share starts if the user agrees. */
    private fun openShare(then: LiveStart) {
        val launchedAt = System.currentTimeMillis()
        runCatching { startActivity(ShareActivity.intent(this, then)) }
        // MIUI / HyperOS silently refuses to open an activity from the background without its own pop-up switch.
        // If the dialog did not come up, bring the bubble back and say which switch to turn on.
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
        p.youPress.visibility = View.GONE
        p.text.visibility = View.VISIBLE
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
        p.youPress.visibility = View.GONE
        p.text.visibility = View.VISIBLE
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
        val last = g.index == g.steps.lastIndex
        val words = if (stale) getString(R.string.guide_stale) else step.say
        l.mark =
            GuideMark(
                target = null,
                gesture = if (stale) GuideGesture.Look else step.gesture,
                finalAction = step.finalAction && !stale,
            )
        mapTarget()
        val p = ensurePill()
        p.counter.visibility = View.VISIBLE
        pillOutside = null
        p.text.text = words
        // Voice only: Pambi says the step (its own voice, else the phone's). Its words show only when the user chose
        // "Show words" for this share, or TalkBack is on.
        val wordsOn = conversation.state.value.showWords || screenReaderOn()
        p.text.visibility = if (wordsOn) View.VISIBLE else View.GONE
        p.youPress.text = getString(R.string.ask_you_press)
        p.youPress.visibility = if (step.finalAction && !stale) View.VISIBLE else View.GONE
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
        if (stale) {
            speaker().speak(words, g.language)
        } else if (g.index == 0 && g.quietFirst) {
            // The spoken answer is saying this step right now.
            Unit
        } else {
            // Pambi's own voice in the session's language, the same as the answers; the phone's voice only if
            // that audio cannot be had.
            conversation.speakStep(step) { speaker().speak(words, g.language) }
        }
        // While the screen is shared, Pambi notices the user's tap and looks again by itself. Never past a final
        // button (Pay, Submit, Send…), never after the last step, and not while typing (the keyboard is a change).
        autoAdvance =
            liveNow && !stale && !step.finalAction && !(last && !g.moreSteps) &&
            step.gesture in setOf(GuideGesture.Tap, GuideGesture.ScrollUp, GuideGesture.ScrollDown)
        stopWatching()
        bus.watchScreen = autoAdvance
        if (autoAdvance) pillOutside = { onUserTouched() }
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
        val mapped =
            if (!stale && t != null && t.drawable) {
                BoxMapper.map(t.box, g.captured, now, origin[0], origin[1])
            } else {
                null
            }
        l.mark = l.mark?.copy(target = mapped)
    }

    /** A fresh look for the next step: on the live share if it is on, otherwise share the screen first. */
    private fun lookAgain() {
        stopWatching()
        if (liveNow) {
            conversation.onLookAgain()
        } else {
            bus.showGuide(null)
            openShare(LiveStart.LookAgain)
        }
    }

    private fun stopGuide() {
        stopWatching()
        if (liveNow) {
            // The card comes back with the last answer; the conversation goes on.
            conversation.onGuideClosed()
            return
        }
        val id = guide?.sessionId
        bus.showGuide(null)
        bus.forgetSession()
        if (id != null) scope.launch { screens.endSession(id) }
    }

    // --- looking again by itself ---

    /**
     * The user touched the screen somewhere outside the pill (Android says only that, not where). Watch the screen:
     * once it has changed and settled, look again for the next step. Nothing is sent until then.
     */
    private fun onUserTouched() {
        if (!autoAdvance || watcher?.isActive == true) return
        // The next step will be asked for in a moment: open the server's connections now.
        conversation.warm()
        val baseline = bus.signature ?: return
        val screen = Screens.geometry(ui)
        val rects = (layer?.decorations().orEmpty()) + listOfNotNull(pillRect())
        val mask = ScreenSettle.maskFor(rects, screen.widthPx, screen.heightPx, baseline.cols, baseline.rows)
        val settle = ScreenSettle(baseline, mask)
        val start = android.os.SystemClock.uptimeMillis()
        watcher =
            scope.launch {
                while (true) {
                    delay(WATCH_EVERY_MILLIS)
                    val frame = bus.signature ?: continue
                    when (settle.feed(frame, android.os.SystemClock.uptimeMillis() - start)) {
                        ScreenSettle.Verdict.Settled -> {
                            watcher = null
                            lookAgain()
                            return@launch
                        }

                        ScreenSettle.Verdict.GaveUp -> {
                            watcher = null
                            return@launch
                        }

                        else -> {
                            Unit
                        }
                    }
                }
            }
    }

    private fun stopWatching() {
        watcher?.cancel()
        watcher = null
        bus.watchScreen = false
        bus.signature = null
    }

    private fun pillRect(): PxRect? {
        val v = pill ?: return null
        val at = IntArray(2)
        v.getLocationOnScreen(at)
        return PxRect(at[0], at[1], at[0] + v.width, at[1] + v.height)
    }

    private fun removeGuide() {
        stopWatching()
        conversation.stopStep()
        speaker?.stop()
        autoAdvance = false
        main.removeCallbacksAndMessages(STALE_TOKEN)
        layer?.let { runCatching { wm.removeView(it) } }
        layer = null
        if (!confirmingOff && !menuOpen) removePill()
        speaker?.shutdown()
        speaker = null
    }

    private fun speaker(): StepSpeaker = speaker ?: StepSpeaker(this).also { speaker = it }

    // --- the live card ---

    private fun openLiveMenu() {
        liveMenu.value = true
        renderCard()
    }

    private fun closeLiveMenu() {
        liveMenu.value = false
        renderCard()
    }

    private fun openConversation() {
        liveTranscript.value = true
        renderCard()
    }

    private fun closeConversation() {
        liveTranscript.value = false
        renderCard()
    }

    /** The app language the card was drawn in; a change redraws it in the new one. */
    private var cardTags = ""

    private fun renderCard() {
        val tags =
            androidx.appcompat.app.AppCompatDelegate
                .getApplicationLocales()
                .toLanguageTags()
        if (tags != cardTags) {
            cardTags = tags
            removeCard()
        }
        val s = lastState
        if (!liveNow) liveTranscript.value = false
        val content =
            liveMenu.value || liveTranscript.value ||
                (cardOpen && (wordsNeeded(s) || (s.chip && hasNextAction(s)) || stopNeeded(s)))
        val show =
            liveNow && content && guide == null && !menuOpen && !confirmingOff && !hiddenNow && !minimisedNow
        if (!show) {
            card?.view?.visibility = View.GONE
            if (!liveNow) removeCard()
            return
        }
        if (card == null) addCard()
        card?.view?.visibility = if (capturingNow) View.INVISIBLE else View.VISIBLE
        bubble?.undock()
        placeCard()
    }

    // The listener only notices touches outside the menu (ACTION_OUTSIDE) to close it; it never takes a click, so
    // there is no performClick to call. Clicks inside reach Compose as usual.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun addCard() {
        val host = OverlayComposeView(ui)
        val params =
            overlayParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            )
        host.view.setOnTouchListener { _, e ->
            // A touch anywhere else closes the menu; the touch still reaches the app below.
            if (e.action == android.view.MotionEvent.ACTION_OUTSIDE) {
                if (liveMenu.value) closeLiveMenu()
                if (liveTranscript.value) closeConversation()
            }
            false
        }
        val maxHeight = Screens.geometry(ui).heightPx * CARD_MAX_HEIGHT / resources.displayMetrics.density
        host.create {
            PambiTheme {
                val state by conversation.state.collectAsStateWithLifecycle(LiveUiState())
                val localized = remember(cardTags) { Screens.localized(ui) }
                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides localized.resources.configuration,
                ) {
                    when {
                        liveMenu.value -> {
                            LiveMenu(state = state, actions = cardActions, needsYou = needsYou.value != null)
                        }

                        liveTranscript.value -> {
                            LiveTranscript(state = state, actions = cardActions, maxHeight = maxHeight.dp)
                        }

                        wordsNeeded(state) -> {
                            LiveCard(state = state, actions = cardActions, maxHeight = maxHeight.dp)
                        }

                        else -> {
                            LiveControls(state = state, actions = cardActions)
                        }
                    }
                }
            }
        }
        runCatching { wm.addView(host.view, params) }.onSuccess {
            card = host
            cardParams = params
            placeCard()
        }
    }

    private val cardActions by lazy {
        LiveCardActions(
            onTalk = conversation::onBubbleTap,
            onStop = bus::stopSharing,
            onTuckAway = conversation::onTuckAway,
            onQuick = conversation::onQuick,
            onShowMe = conversation::onShowMe,
            onDoForMe = ::handOff,
            onReplay = conversation::onReplay,
            onStopSpeaking = conversation::onStopSpeaking,
            onToggleExpanded = conversation::onToggleExpanded,
            onRetry = conversation::onRetry,
            onToggleWords = conversation::onToggleWords,
            onScamAction = ::onScamAction,
            onOpenApp = ::openApp,
            onCloseMenu = ::closeLiveMenu,
            onMinimise = { bus.minimise(true) },
            // Stop means stop: Pambi goes quiet AND the screen share ends, so the bubble is back to normal (a tap
            // shows the options again) instead of listening and checking again on the next touch.
            onStopVoice = {
                conversation.onStopVoice()
                bus.stopSharing()
            },
            onOpenConversation = ::openConversation,
            onCloseConversation = ::closeConversation,
            onOpenNeedsYou = ::openNeedsYou,
            onReportScam = ::reportScam,
        )
    }

    /** Beside the bubble, on the side with room, top-aligned with it (or bottom-aligned low on the screen). */
    private fun placeCard() {
        val v = card ?: return
        val params = cardParams ?: return
        placeBeside(v.view, params)
    }

    private fun bubbleOnRight(): Boolean {
        val b = bubbleParams ?: return true
        return BubbleLayout.nearestEdge(b.x, b.width, Screens.geometry(ui).widthPx) == Edge.Right
    }

    /**
     * Beside the bubble, on the side away from the edge: top-aligned with it in the top half of the screen,
     * bottom-aligned with it in the bottom half. With [measured] (the options), once [view] has its height it is
     * placed from the top like the bubble itself, so the system bars cannot shift it.
     */
    private fun placeBeside(
        view: View,
        params: WindowManager.LayoutParams,
        gapDp: Float = CARD_GAP_DP,
        measured: Boolean = false,
    ) {
        val b = bubbleParams ?: return
        val screen = Screens.geometry(ui)
        val edge = BubbleLayout.nearestEdge(b.x, b.width, screen.widthPx)
        val low = b.y + b.height / 2 > screen.heightPx / 2
        val side = if (edge == Edge.Right) Gravity.END else Gravity.START
        params.x = b.width + dp(gapDp)
        if (measured && view.height > 0) {
            // From the top, like the bubble itself: the bottom of the stack meets the bubble's bottom when low.
            params.gravity = Gravity.TOP or side
            params.y = (if (low) b.y + b.height - view.height else b.y).coerceAtLeast(0)
        } else {
            params.gravity = (if (low) Gravity.BOTTOM else Gravity.TOP) or side
            params.y = if (low) (screen.heightPx - b.y - b.height).coerceAtLeast(0) else b.y.coerceAtLeast(0)
        }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun removeCard() {
        card?.let {
            runCatching { wm.removeView(it.view) }
            it.destroy()
        }
        card = null
        cardParams = null
    }

    /** The guide's hand and pill are out of sight while Pambi's app is in front, and back in place after. */
    private fun renderGuideShown() {
        val state =
            when {
                inAppNow -> View.GONE
                capturingNow -> View.INVISIBLE
                else -> View.VISIBLE
            }
        listOfNotNull(layer, pill).forEach { it.visibility = state }
    }

    /** For the moment a picture is taken, Pambi's own windows go see-through so they are not in it. */
    private fun setCapturing(capturing: Boolean) {
        capturingNow = capturing
        val state = if (capturing) View.INVISIBLE else View.VISIBLE
        listOfNotNull(bubble, tab, pill, layer).forEach { if (it.visibility != View.GONE) it.visibility = state }
        card?.view?.let { if (it.visibility != View.GONE) it.visibility = state }
        if (!capturing) {
            renderBubble()
            renderCard()
        }
    }

    /** "Do this for me": the app opens on a new chat with the request typed in. The user reads it and sends it. */
    private fun handOff() {
        val goal = conversation.handOff() ?: return
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppIntents.EXTRA_OPEN_CHAT, UUID.randomUUID().toString())
            .putExtra(AppIntents.EXTRA_CHAT_DRAFT, goal)
        runCatching { startActivity(launch) }
        // Pambi's own app is in front now: there is no screen to help with.
        bus.stopSharing()
    }

    /** Opens the app the next step is in (opening is not acting); the guide carries on there. */
    private fun openApp(app: OpenApp) {
        val launch = packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        runCatching { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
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
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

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
        private const val CARD_GAP_DP = 4f
        private const val CARD_MAX_HEIGHT = 0.6f
        private const val WATCH_EVERY_MILLIS = 150L
        private const val REOPEN_GUARD_MILLIS = 400L
        private val STALE_TOKEN = Any()

        /** At most this opaque, so taps pass through to the app underneath (InputManager's limit is 0.8). */
        const val MAX_GUIDE_ALPHA = 0.8f

        internal fun intent(context: Context) = Intent(context, BubbleService::class.java)
    }
}

private data class Overlay(
    val hidden: Boolean,
    val inApp: Boolean,
    val guide: GuideRequest?,
    val minimised: Boolean,
    val live: Boolean,
    val state: LiveUiState,
)
