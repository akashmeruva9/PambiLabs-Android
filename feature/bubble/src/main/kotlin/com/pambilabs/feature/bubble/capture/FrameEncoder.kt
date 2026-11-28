package com.pambilabs.feature.bubble.capture

import android.graphics.Bitmap
import android.media.Image
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.feature.bubble.CaptureOutcome
import java.io.ByteArrayOutputStream

/** Turns one frame of the screen share into the JPEG that is sent, in memory only. */
internal object FrameEncoder {
    private const val JPEG_QUALITY = 70
    private const val QUALITY_STEP = 15
    private const val MIN_QUALITY = 40
    private const val EXPECTED_BYTES = 256 * 1024

    /** The server takes at most 1 MiB. */
    private const val MAX_UPLOAD_BYTES = 1024 * 1024

    /** Copies an RGBA_8888 [image] into a bitmap of the screen's size. The caller still closes the image. */
    fun toBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val rowPadding = plane.rowStride - plane.pixelStride * image.width
        val padded = createBitmap(image.width + rowPadding / plane.pixelStride, image.height)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        if (rowPadding == 0) return padded
        val exact = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()
        return exact
    }

    /**
     * Scales [full] down, tells a blacked-out (secure) frame, and compresses it to fit the upload limit. Recycles
     * [full] unless [keepFull] (the caller is still reading its text, and recycles it after).
     */
    fun encode(
        full: Bitmap,
        screen: ScreenGeometry,
        capturedAt: Long,
        keepFull: Boolean = false,
    ): CaptureOutcome {
        val size = Downscale.fit(full.width, full.height)
        val small =
            if (size.width == full.width && !keepFull) full else full.scale(size.width, size.height)
        if (small !== full && !keepFull) full.recycle()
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
}
