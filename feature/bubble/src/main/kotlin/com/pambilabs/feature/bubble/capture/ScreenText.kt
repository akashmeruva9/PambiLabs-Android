package com.pambilabs.feature.bubble.capture

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.OcrLine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Reads the text on one frame of the screen share, on the phone (ML Kit through Play services; nothing leaves the
 * phone here). The lines go up with the picture, so Pambi points at a line that is really there instead of
 * guessing where a button is. Devanagari's model also reads Latin; Telugu and other scripts are not read, and the
 * picture still carries them.
 */
internal class ScreenText {
    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    /** The lines on [frame], in reading order, or none when reading takes too long or fails. */
    suspend fun read(frame: Bitmap): List<OcrLine> =
        withTimeoutOrNull(TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { done ->
                recognizer
                    .process(InputImage.fromBitmap(frame, 0))
                    .addOnSuccessListener { text ->
                        val lines =
                            text.textBlocks.flatMap { block ->
                                block.lines.mapNotNull { line ->
                                    val box = line.boundingBox ?: return@mapNotNull null
                                    line.text.trim().takeIf { it.isNotEmpty() }?.let {
                                        OcrLine(it, normalize(box, frame.width, frame.height))
                                    }
                                }
                            }
                        done.resume(ScreenTextOrder.sort(lines))
                    }.addOnFailureListener { done.resume(emptyList()) }
            }
        } ?: emptyList()

    fun close() = runCatching { recognizer.close() }

    private fun normalize(
        r: Rect,
        w: Int,
        h: Int,
    ) = NormBox(
        (r.left.toFloat() / w).coerceIn(0f, 1f),
        (r.top.toFloat() / h).coerceIn(0f, 1f),
        (r.right.toFloat() / w).coerceIn(0f, 1f),
        (r.bottom.toFloat() / h).coerceIn(0f, 1f),
    )

    private companion object {
        /** Past this the question goes without the text: an answer late by OCR is worse than one without it. */
        const val TIMEOUT_MILLIS = 900L
    }
}

/** Reading order: top to bottom, and left to right within a row. */
internal object ScreenTextOrder {
    fun sort(lines: List<OcrLine>): List<OcrLine> =
        lines.sortedWith(
            compareBy<OcrLine> { (it.box.top * ROWS).toInt() }.thenBy { it.box.left },
        )

    /** About one row of text on a phone. */
    private const val ROWS = 120
}
