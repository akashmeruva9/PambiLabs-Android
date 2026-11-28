package com.pambilabs.feature.bubble.capture

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.CaptureOutcome
import com.pambilabs.feature.bubble.FrameGrabber
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.live.LiveConversation
import com.pambilabs.feature.bubble.live.LiveStart
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The live screen share: the user shares their screen once (Android's own dialog) and then talks to Pambi about
 * whatever is on it, for as long as they like.
 *
 * One MediaProjection, one VirtualDisplay and one ImageReader stay up for the whole share (a projection token can
 * be used only once on Android 14+). The reader keeps only the newest frame in memory, replacing it as the screen
 * changes. **Nothing is sent while the user is quiet:** a frame is encoded and sent only when the user asks
 * something ([grab]), which keeps both privacy and cost in hand. Frames are never written to disk.
 *
 * A foreground service of type mediaProjection (and microphone, so Pambi can listen while another app is in front).
 * The share ends when the user taps Stop (on the card or in the notification), stops it from Android's status-bar
 * chip, turns the bubble off, or asks nothing for 10 minutes.
 */
@AndroidEntryPoint
class LiveScreenService :
    Service(),
    FrameGrabber {
    @Inject lateinit var bus: BubbleBus

    @Inject lateinit var conversation: LiveConversation

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val frames = HandlerThread("pambi-live-frames").apply { start() }
    private val framesHandler = Handler(frames.looper)
    private val ui: Context by lazy { Screens.overlayContext(this) }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var stopWatch: MediaProjection.Callback? = null
    private var size: ScreenGeometry? = null
    private var started = false

    private val lock = Any()

    /** The newest frame, held until a newer one comes. Guarded by [lock]. */
    private var latest: Image? = null

    /** Counts frames, so [grab] can wait for one drawn after Pambi's windows went see-through. */
    @Volatile private var frameCount = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopShare()
            return START_NOT_STICKY
        }
        startInForeground()
        if (started) return START_NOT_STICKY
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_RESULT_DATA, Intent::class.java) }
        val then =
            intent?.getStringExtra(EXTRA_THEN)?.let { runCatching { LiveStart.valueOf(it) }.getOrNull() }
                ?: LiveStart.Listen
        if (code != Activity.RESULT_OK || data == null || runCatching { begin(code, data) }.isFailure) {
            stopShare()
            return START_NOT_STICKY
        }
        started = true
        bus.grabber = this
        bus.asked(System.currentTimeMillis())
        bus.setLive(true)
        watchForStop()
        conversation.begin(then)
        return START_NOT_STICKY
    }

    private fun begin(
        code: Int,
        data: Intent,
    ) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val p = mpm.getMediaProjection(code, data) ?: error("no projection")
        projection = p
        // Required before createVirtualDisplay on Android 14+. Also how we hear that the user stopped sharing from
        // the system's own chip in the status bar.
        val watch =
            object : MediaProjection.Callback() {
                override fun onStop() {
                    // Facts only (no screen content): to find out what ends a share the user did not stop.
                    android.util.Log.i(
                        TAG,
                        "projection stopped by the system ms_since_grab=${System.currentTimeMillis() - lastGrabAt}",
                    )
                    stopShare()
                }
            }
        stopWatch = watch
        p.registerCallback(watch, main)
        val screen = Screens.geometry(ui)
        val r = newReader(screen)
        display =
            p.createVirtualDisplay(
                "pambi-live-share",
                screen.widthPx,
                screen.heightPx,
                Screens.densityDpi(ui),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                r.surface,
                null,
                main,
            )
        size = screen
    }

    private fun newReader(screen: ScreenGeometry): ImageReader {
        val r = ImageReader.newInstance(screen.widthPx, screen.heightPx, PixelFormat.RGBA_8888, MAX_IMAGES)
        r.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            if (bus.watchScreen) sign(image)
            synchronized(lock) {
                latest?.close()
                latest = image
                frameCount++
            }
        }, framesHandler)
        reader = r
        return r
    }

    private var signedAt = 0L

    /** A tiny grey picture of the frame for the guide's "has the screen changed?" check. Never leaves the phone. */
    private fun sign(image: Image) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - signedAt < SIGN_EVERY_MILLIS) return
        signedAt = now
        runCatching {
            val plane = image.planes[0]
            val buf = plane.buffer
            val row = plane.rowStride
            val px = plane.pixelStride
            bus.signature =
                Signatures.sample(image.width, image.height) { x, y ->
                    val i = y * row + x * px
                    val r = buf.get(i).toInt() and 0xFF
                    val g = buf.get(i + 1).toInt() and 0xFF
                    val b = buf.get(i + 2).toInt() and 0xFF
                    (r * 299 + g * 587 + b * 114) / 1000
                }
        }
    }

    /** The phone turned: the share follows the new shape (the same projection, a new reader). */
    private fun followRotation(): ScreenGeometry {
        val now = Screens.geometry(ui)
        val was = size ?: return now
        if (now.widthPx == was.widthPx && now.heightPx == was.heightPx) return now
        val d = display ?: return now
        synchronized(lock) {
            latest?.close()
            latest = null
        }
        val old = reader
        val r = newReader(now)
        d.resize(now.widthPx, now.heightPx, Screens.densityDpi(ui))
        d.surface = r.surface
        runCatching { old?.close() }
        size = now
        return now
    }

    private val text = ScreenText()

    @Volatile private var lastGrabAt = 0L

    override suspend fun grab(): CaptureOutcome {
        lastGrabAt = System.currentTimeMillis()
        if (projection == null) return CaptureOutcome.Failed
        val screen = withContext(Dispatchers.Main.immediate) { followRotation() }
        val before = frameCount
        withContext(Dispatchers.Main.immediate) { bus.setCapturing(true) }
        try {
            // Wait for a frame drawn after Pambi's own windows went see-through. A screen that does not change
            // draws no new frame; then the newest one is still what is on screen.
            var waited = 0L
            while (waited < MAX_WAIT_MILLIS && (frameCount == before || waited < MIN_WAIT_MILLIS)) {
                delay(POLL_MILLIS)
                waited += POLL_MILLIS
            }
            val full =
                synchronized(lock) {
                    val image = latest ?: return CaptureOutcome.Failed
                    runCatching { FrameEncoder.toBitmap(image) }.getOrNull()
                } ?: return CaptureOutcome.Failed
            val capturedAt = System.currentTimeMillis()
            withContext(Dispatchers.Main.immediate) { bus.setCapturing(false) }
            // The text is read from the full-size frame while the smaller picture is made from it.
            val (outcome, lines) =
                coroutineScope {
                    val lines = async { runCatching { text.read(full) }.getOrDefault(emptyList()) }
                    val outcome =
                        async(Dispatchers.Default) {
                            runCatching { FrameEncoder.encode(full, screen, capturedAt, keepFull = true) }
                                .getOrDefault(CaptureOutcome.Failed)
                        }
                    outcome.await() to lines.await()
                }
            full.recycle()
            return if (outcome is CaptureOutcome.Picture) {
                CaptureOutcome.Picture(outcome.picture, outcome.capturedAtMillis, lines)
            } else {
                outcome
            }
        } finally {
            withContext(Dispatchers.Main.immediate + kotlinx.coroutines.NonCancellable) { bus.setCapturing(false) }
        }
    }

    /** Stop asked for elsewhere, and the 10-minute limit with nothing asked. No polling: one timer, reset on ask. */
    private fun watchForStop() {
        scope.launch { bus.stopSharingRequests.collect { stopShare() } }
        scope.launch {
            bus.lastAsked.collectLatest { at ->
                val left = at + IDLE_LIMIT_MILLIS - System.currentTimeMillis()
                delay(left.coerceAtLeast(0))
                stopShare()
            }
        }
    }

    private fun stopShare() {
        android.util.Log.i(TAG, "share ending")
        main.post {
            if (bus.grabber === this) bus.grabber = null
            if (started) {
                started = false
                conversation.end()
            }
            bus.setLive(false)
            bus.setCapturing(false)
            release()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun release() {
        stopWatch?.let { w -> runCatching { projection?.unregisterCallback(w) } }
        stopWatch = null
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        synchronized(lock) {
            latest?.close()
            latest = null
        }
        display = null
        reader = null
        projection = null
    }

    override fun onDestroy() {
        if (bus.grabber === this) bus.grabber = null
        if (started) {
            started = false
            conversation.end()
            bus.setLive(false)
        }
        release()
        scope.cancel()
        frames.quitSafely()
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.live_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val stop =
            PendingIntent.getService(
                this,
                0,
                Intent(this, LiveScreenService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val n =
            NotificationCompat
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_bubble_notification)
                .setContentTitle(getString(R.string.live_notification_title))
                .setContentText(getString(R.string.live_notification_text))
                .setOngoing(true)
                .setSilent(true)
                .addAction(0, getString(R.string.live_stop), stop)
                .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, foregroundType())
    }

    /** Microphone only when it is allowed: asking for that type without the permission throws. */
    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        val mic =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        return ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
            (if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
    }

    companion object {
        private const val TAG = "PambiLive"

        private const val CHANNEL = "bubble_live"
        private const val NOTIFICATION_ID = 4103
        private const val ACTION_STOP = "com.pambilabs.feature.bubble.STOP_SHARING"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_THEN = "then"
        private const val MAX_IMAGES = 3
        private const val SIGN_EVERY_MILLIS = 120L
        private const val POLL_MILLIS = 30L
        private const val MIN_WAIT_MILLIS = 120L
        private const val MAX_WAIT_MILLIS = 600L
        private const val IDLE_LIMIT_MILLIS = 10 * 60_000L

        fun intent(
            context: Context,
            resultCode: Int,
            data: Intent,
            then: LiveStart,
        ): Intent =
            Intent(context, LiveScreenService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
                .putExtra(EXTRA_THEN, then.name)
    }
}
