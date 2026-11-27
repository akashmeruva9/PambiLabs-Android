package com.pambilabs.feature.bubble.capture

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.CaptureOutcome
import com.pambilabs.feature.bubble.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/**
 * Takes one picture of the screen and stops at once.
 *
 * Android 14+ requires a running foreground service of type mediaProjection before the projection can be used; this
 * is it. It is started by the visible capture panel right after the user pressed Start in Android's own dialog.
 * One frame is read about 250 ms later (when that dialog has gone), then the ImageReader, the VirtualDisplay and the
 * projection are released and the service stops. The picture stays in memory: it is never written to a file.
 */
@AndroidEntryPoint
class CaptureService : Service() {
    @Inject lateinit var bus: BubbleBus

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var stopWatch: MediaProjection.Callback? = null
    private val ui: Context by lazy { Screens.overlayContext(this) }

    /** Set once the outcome is delivered. */
    private var done = false

    /** Set once the frame is in hand: from then on, the projection stopping is ours, not the user's. */
    private var captured = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        startInForeground()
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_RESULT_DATA, Intent::class.java) }
        if (code != Activity.RESULT_OK || data == null) {
            finish(CaptureOutcome.Failed)
            return START_NOT_STICKY
        }
        runCatching { begin(code, data) }.onFailure { finish(CaptureOutcome.Failed) }
        return START_NOT_STICKY
    }

    private fun begin(
        code: Int,
        data: Intent,
    ) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val p = mpm.getMediaProjection(code, data) ?: error("no projection")
        projection = p
        // Required before createVirtualDisplay on Android 14+; also tells us if the user stops sharing before the
        // frame came. Our own stop after the frame (in release()) also lands here, a moment later on the main thread,
        // while the picture is still being prepared; that one must not turn a good picture into a failure.
        val watch =
            object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!done && !captured) finish(CaptureOutcome.Failed)
                }
            }
        stopWatch = watch
        p.registerCallback(watch, main)
        val screen = Screens.geometry(ui)
        val r = ImageReader.newInstance(screen.widthPx, screen.heightPx, PixelFormat.RGBA_8888, 2)
        reader = r
        display =
            p.createVirtualDisplay(
                "pambi-one-picture",
                screen.widthPx,
                screen.heightPx,
                Screens.densityDpi(ui),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                r.surface,
                null,
                main,
            )
        main.postDelayed({ grab(screen, attempt = 0) }, FIRST_FRAME_MILLIS)
    }

    private fun grab(
        screen: ScreenGeometry,
        attempt: Int,
    ) {
        if (done) return
        val image = runCatching { reader?.acquireLatestImage() }.getOrNull()
        if (image == null) {
            if (attempt < MAX_ATTEMPTS) {
                main.postDelayed({ grab(screen, attempt + 1) }, RETRY_MILLIS)
            } else {
                finish(CaptureOutcome.Failed)
            }
            return
        }
        val full: Bitmap
        try {
            val plane = image.planes[0]
            val rowPadding = plane.rowStride - plane.pixelStride * image.width
            val padded = createBitmap(image.width + rowPadding / plane.pixelStride, image.height)
            padded.copyPixelsFromBuffer(plane.buffer)
            full = if (rowPadding == 0) padded else Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            if (full !== padded) padded.recycle()
        } catch (e: RuntimeException) {
            image.close()
            finish(CaptureOutcome.Failed)
            return
        }
        image.close()
        // The picture is in hand: stop capturing before doing anything else with it.
        captured = true
        release()
        val capturedAt = System.currentTimeMillis()
        scope.launch {
            val outcome = runCatching { process(full, screen, capturedAt) }.getOrDefault(CaptureOutcome.Failed)
            finish(outcome)
        }
    }

    private fun process(
        full: Bitmap,
        screen: ScreenGeometry,
        capturedAt: Long,
    ): CaptureOutcome {
        val size = Downscale.fit(full.width, full.height)
        val small =
            if (size.width ==
                full.width
            ) {
                full
            } else {
                full.scale(size.width, size.height)
            }
        if (small !== full) full.recycle()
        try {
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            if (BlankFrame.looksBlank(pixels, small.width, small.height)) return CaptureOutcome.Secure
            var quality = JPEG_QUALITY
            var jpeg: ByteArray
            do {
                val out = ByteArrayOutputStream(EXPECTED_BYTES)
                small.compress(Bitmap.CompressFormat.JPEG, quality, out)
                jpeg = out.toByteArray()
                quality -= QUALITY_STEP
            } while (jpeg.size > MAX_UPLOAD_BYTES && quality >= MIN_QUALITY)
            if (jpeg.size > MAX_UPLOAD_BYTES) return CaptureOutcome.Failed
            return CaptureOutcome.Picture(
                ScreenPicture(jpeg, Downscale.scale(screen.widthPx, small.width), screen),
                capturedAt,
            )
        } finally {
            small.recycle()
        }
    }

    private fun finish(outcome: CaptureOutcome) {
        main.post {
            if (done) return@post
            done = true
            release()
            bus.deliver(outcome)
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
        display = null
        reader = null
        projection = null
    }

    override fun onDestroy() {
        release()
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.bubble_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val n =
            NotificationCompat
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_bubble_notification)
                .setContentTitle(getString(R.string.bubble_capture_notification))
                .setSilent(true)
                .build()
        val type =
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.Q
            ) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type)
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 4103
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val FIRST_FRAME_MILLIS = 250L
        private const val RETRY_MILLIS = 100L
        private const val MAX_ATTEMPTS = 15
        private const val JPEG_QUALITY = 70
        private const val QUALITY_STEP = 15
        private const val MIN_QUALITY = 40
        private const val EXPECTED_BYTES = 256 * 1024

        /** The server takes at most 1 MiB. */
        private const val MAX_UPLOAD_BYTES = 1024 * 1024

        fun intent(
            context: Context,
            resultCode: Int,
            data: Intent,
        ): Intent =
            Intent(context, CaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
    }
}
