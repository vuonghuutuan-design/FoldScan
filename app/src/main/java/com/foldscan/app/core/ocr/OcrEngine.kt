package com.foldscan.app.core.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * Bundled 100% offline on-device OCR powered by ML Kit Text Recognition v2.
 * Supports Latin-script documents including Vietnamese diacritics and English without internet.
 */
object OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeText(bitmap: Bitmap): String {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        return result.textBlocks
            .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))
            .joinToString("\n\n") { block ->
                block.lines.joinToString("\n") { it.text }
            }
            .trim()
    }

    /**
     * Suggests a clean human-readable document title from the first meaningful line of OCR text.
     */
    fun suggestTitleFromOcr(ocrText: String): String? {
        val lines = ocrText.lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.length in 4..50 &&
                    line.count { it.isLetter() } >= 3
            }
        val first = lines.firstOrNull() ?: return null
        return first
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
            .ifBlank { null }
    }
}
