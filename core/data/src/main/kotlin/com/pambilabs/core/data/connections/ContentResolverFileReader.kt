package com.pambilabs.core.data.connections

import android.content.Context
import android.provider.OpenableColumns
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject

/** Reads picked documents through the ContentResolver, in memory only, off the main thread. */
internal class ContentResolverFileReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : PickedFileReader {
        override suspend fun describe(uri: String): PickedFile? =
            withContext(Dispatchers.IO) {
                try {
                    val parsed = uri.toUri()
                    val resolver = context.contentResolver
                    var name = ""
                    var size: Long? = null
                    resolver
                        .query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameAt = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeAt = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameAt >= 0 && !cursor.isNull(nameAt)) name = cursor.getString(nameAt).orEmpty()
                                if (sizeAt >= 0 && !cursor.isNull(sizeAt)) size = cursor.getLong(sizeAt)
                            }
                        } ?: return@withContext null
                    PickedFile(uri, name, resolver.getType(parsed).orEmpty(), size)
                } catch (_: SecurityException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }

        override suspend fun read(
            uri: String,
            maxBytes: Long,
        ): ReadResult =
            withContext(Dispatchers.IO) {
                try {
                    val input =
                        context.contentResolver.openInputStream(uri.toUri())
                            ?: return@withContext ReadResult.Unreadable
                    input.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(BUFFER)
                        var total = 0L
                        while (true) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) return@withContext ReadResult.TooLarge
                            out.write(buffer, 0, n)
                        }
                        ReadResult.Bytes(out.toByteArray())
                    }
                } catch (_: IOException) {
                    ReadResult.Unreadable
                } catch (_: SecurityException) {
                    ReadResult.Unreadable
                } catch (_: IllegalArgumentException) {
                    ReadResult.Unreadable
                }
            }

        private companion object {
            const val BUFFER = 64 * 1024
        }
    }
