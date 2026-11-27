package com.pambilabs.feature.health

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.pambilabs.core.data.health.HealthLimits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** A photo or PDF ready to upload. */
class PreparedFile(
    val bytes: ByteArray,
    val mimeType: String,
    val name: String,
)

/** Why a picked file cannot be sent. */
enum class PrepareProblem { Unreadable, TooLarge, UnsupportedType }

sealed interface Prepared {
    class Ready(
        val file: PreparedFile,
    ) : Prepared

    data class Problem(
        val problem: PrepareProblem,
    ) : Prepared
}

/** Prescription photos on the phone: shrinking them before upload, and a private copy for the thumbnail. */
interface PrescriptionPhotos {
    /** A new place for the camera to write to, shared with the camera app for that one picture. */
    fun newCameraUri(): String

    /** Reads what the user picked or took, off the main thread. Big photos are shrunk to a JPEG of about 2 MB. */
    suspend fun prepare(uri: String): Prepared

    /** Keeps the photo sent for [id] so its thumbnail shows next to the lines. App storage only, never backed up. */
    suspend fun keep(
        id: String,
        file: PreparedFile,
    )

    /** The kept photo of [id], or null (a PDF, or added on another phone). */
    fun photoPath(id: String): String?

    suspend fun forget(id: String)

    suspend fun forgetAll()
}

internal class AndroidPrescriptionPhotos
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : PrescriptionPhotos {
        private val kept: File get() = File(context.filesDir, "prescriptions")
        private val camera: File get() = File(context.cacheDir, "prescription-camera")

        override fun newCameraUri(): String {
            camera.mkdirs()
            // Earlier camera files are not needed once sent.
            camera.listFiles()?.forEach { it.delete() }
            val file = File(camera, "photo-${System.currentTimeMillis()}.jpg")
            return FileProvider.getUriForFile(context, "${context.packageName}.health.files", file).toString()
        }

        override suspend fun prepare(uri: String): Prepared =
            withContext(Dispatchers.IO) {
                try {
                    val parsed = uri.toUri()
                    val type = context.contentResolver.getType(parsed).orEmpty()
                    when {
                        type == PDF -> readPdf(parsed)
                        type.startsWith("image/") || type.isEmpty() -> shrink(parsed)
                        else -> Prepared.Problem(PrepareProblem.UnsupportedType)
                    }
                } catch (_: IOException) {
                    Prepared.Problem(PrepareProblem.Unreadable)
                } catch (_: SecurityException) {
                    Prepared.Problem(PrepareProblem.Unreadable)
                } catch (_: IllegalArgumentException) {
                    Prepared.Problem(PrepareProblem.Unreadable)
                } catch (_: OutOfMemoryError) {
                    Prepared.Problem(PrepareProblem.TooLarge)
                }
            }

        private fun readPdf(uri: Uri): Prepared {
            val name = displayName(uri) ?: "prescription.pdf"
            val input =
                context.contentResolver.openInputStream(uri) ?: return Prepared.Problem(PrepareProblem.Unreadable)
            val bytes =
                input.use { stream ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(BUFFER)
                    var total = 0L
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > HealthLimits.MAX_FILE_BYTES) return Prepared.Problem(PrepareProblem.TooLarge)
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
            if (bytes.isEmpty()) return Prepared.Problem(PrepareProblem.Unreadable)
            return Prepared.Ready(PreparedFile(bytes, PDF, name))
        }

        /** Decodes at a reduced size (never the full photo in memory), turned upright, as a JPEG of about 2 MB. */
        private fun shrink(uri: Uri): Prepared {
            val bitmap = decodeSampled(uri) ?: return Prepared.Problem(PrepareProblem.Unreadable)
            try {
                var quality = START_QUALITY
                var bytes: ByteArray
                do {
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    bytes = out.toByteArray()
                    quality -= QUALITY_STEP
                } while (bytes.size > TARGET_BYTES && quality >= MIN_QUALITY)
                return Prepared.Ready(PreparedFile(bytes, JPEG, "prescription.jpg"))
            } finally {
                bitmap.recycle()
            }
        }

        private fun decodeSampled(uri: Uri): Bitmap? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // ImageDecoder turns the photo upright from its EXIF data and decodes straight to the smaller size.
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val (w, h) = info.size.width to info.size.height
                    val scale = MAX_SIDE.toFloat() / maxOf(w, h)
                    if (scale <
                        1f
                    ) {
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }

        private fun displayName(uri: Uri): String? =
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }

        override suspend fun keep(
            id: String,
            file: PreparedFile,
        ) {
            if (file.mimeType != JPEG) return
            withContext(Dispatchers.IO) {
                kept.mkdirs()
                runCatching { File(kept, fileName(id)).writeBytes(file.bytes) }
            }
        }

        override fun photoPath(id: String): String? = File(kept, fileName(id)).takeIf { it.isFile }?.absolutePath

        override suspend fun forget(id: String) {
            withContext(Dispatchers.IO) { File(kept, fileName(id)).delete() }
        }

        override suspend fun forgetAll() {
            withContext(Dispatchers.IO) { kept.deleteRecursively() }
        }

        /** Ids are the backend's ("rx-…"); anything else in them is dropped so a name can never leave the folder. */
        private fun fileName(id: String): String = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + ".jpg"

        companion object {
            const val PDF = "application/pdf"
            const val JPEG = "image/jpeg"
            private const val BUFFER = 64 * 1024
            private const val MAX_SIDE = 2000
            private const val TARGET_BYTES = 2 * 1024 * 1024
            private const val START_QUALITY = 85
            private const val QUALITY_STEP = 10
            private const val MIN_QUALITY = 45

            /** The largest power of two that keeps the longest side at or above [maxSide]. */
            fun sampleSize(
                width: Int,
                height: Int,
                maxSide: Int,
            ): Int {
                var sample = 1
                while (maxOf(width, height) / (sample * 2) >= maxSide) sample *= 2
                return sample
            }

            /** Decodes a kept photo small enough for a thumbnail. */
            fun decodeThumbnail(
                path: String,
                maxSide: Int,
            ): Bitmap? {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0) return null
                val options =
                    BitmapFactory.Options().apply {
                        inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide)
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                return BitmapFactory.decodeFile(path, options)
            }
        }
    }
