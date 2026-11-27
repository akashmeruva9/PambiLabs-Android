package com.pambilabs.feature.scam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.pambilabs.core.data.scam.ScamImage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max

/** Reads a screenshot the user shared or picked, ready to send. */
internal fun interface ScamImageReader {
    /** The picture at [uri], downscaled and re-encoded (so no EXIF or location goes with it); null if unreadable. */
    suspend fun read(uri: String): ScamImage?
}

/**
 * Copies the picture at once (a share grant can expire), off the main thread. The long side is brought down to
 * [MAX_SIDE] and the picture re-encoded as JPEG, which also drops its EXIF data.
 */
internal class ContentResolverScamImageReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ScamImageReader {
        override suspend fun read(uri: String): ScamImage? =
            withContext(Dispatchers.IO) {
                try {
                    val parsed = uri.toUri()
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver
                        .openInputStream(
                            parsed,
                        )?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val longest = max(bounds.outWidth, bounds.outHeight)
                    if (longest <= 0) return@withContext null
                    var sample = 1
                    while (longest / (sample * 2) >= MAX_SIDE) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    val decoded =
                        context.contentResolver.openInputStream(parsed)?.use {
                            BitmapFactory.decodeStream(it, null, options)
                        } ?: return@withContext null
                    val scale = MAX_SIDE.toFloat() / max(decoded.width, decoded.height)
                    val sized =
                        if (scale < 1f) {
                            decoded.scale(
                                (decoded.width * scale).toInt().coerceAtLeast(1),
                                (decoded.height * scale).toInt().coerceAtLeast(1),
                            )
                        } else {
                            decoded
                        }
                    val out = ByteArrayOutputStream()
                    sized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    if (sized !== decoded) sized.recycle()
                    decoded.recycle()
                    ScamImage("image/jpeg", out.toByteArray())
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null // the sending app's grant has expired or was never given
                } catch (_: OutOfMemoryError) {
                    null
                }
            }

        private companion object {
            const val MAX_SIDE = 1600
            const val JPEG_QUALITY = 85
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ScamModule {
    @Binds
    abstract fun bindImageReader(impl: ContentResolverScamImageReader): ScamImageReader
}
