package com.foldscan.app.core.model

import androidx.annotation.StringRes
import com.foldscan.app.R
import java.util.UUID

/**
 * Scan filter presets tailored for physical paper documents, receipts, IDs, and whiteboards.
 */
enum class ScanFilter(@StringRes val labelRes: Int) {
    ORIGINAL(R.string.filter_original),
    MAGIC_COLOR(R.string.filter_magic_color),
    CRISP_BW(R.string.filter_bw),
    GRAYSCALE(R.string.filter_grayscale),
    WHITEBOARD(R.string.filter_whiteboard)
}

/**
 * Specialized capture modes optimized for Galaxy Z Fold 7's 21:9 cover & 8.0" main displays.
 */
enum class ScanCaptureMode(@StringRes val labelRes: Int) {
    DOCUMENT(R.string.mode_document),
    BOOK_TWO_PAGE(R.string.mode_book_split),
    ID_CARD(R.string.mode_id_card),
    RECEIPT(R.string.mode_receipt)
}

enum class PdfExportQuality(val maxDimensionPx: Int, val jpegQuality: Int, @StringRes val labelRes: Int) {
    HIGH(2600, 92, R.string.pdf_quality_high),
    BALANCED(1900, 82, R.string.pdf_quality_balanced),
    COMPACT(1350, 72, R.string.pdf_quality_compact)
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

enum class FocusLockState {
    IDLE,
    FOCUSING,
    FOCUSED,
    FAILED
}

/**
 * Normalized 4-corner quadrilateral (0f..1f in image coordinates) ordered clockwise:
 * topLeft, topRight, bottomRight, bottomLeft.
 */
data class QuadPoints(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun center(): NormalizedPoint = NormalizedPoint(
        x = (topLeft.x + topRight.x + bottomRight.x + bottomLeft.x) * 0.25f,
        y = (topLeft.y + topRight.y + bottomRight.y + bottomLeft.y) * 0.25f
    )

    fun isValid(): Boolean {
        val pts = asList()
        if (pts.any { it.x !in -0.05f..1.05f || it.y !in -0.05f..1.05f }) return false
        val area = signedArea()
        return kotlin.math.abs(area) >= 0.04f
    }

    fun signedArea(): Float {
        val pts = asList()
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5f
    }

    companion object {
        val FULL_FRAME = QuadPoints(
            topLeft = NormalizedPoint(0.06f, 0.08f),
            topRight = NormalizedPoint(0.94f, 0.08f),
            bottomRight = NormalizedPoint(0.94f, 0.92f),
            bottomLeft = NormalizedPoint(0.06f, 0.92f)
        )

        /**
         * Returns a centered ISO/ID-1 (1.586:1) normalized guide box inside an image of [imageAspect] (w/h).
         */
        fun idCardGuide(imageAspect: Float): QuadPoints {
            val safeAspect = imageAspect.coerceIn(0.45f, 2.2f)
            val cardAspect = 1.586f
            val boxW = if (safeAspect < 1f) 0.84f else 0.72f
            val boxH = ((boxW * safeAspect) / cardAspect).coerceIn(0.24f, 0.72f)
            val left = (1f - boxW) * 0.5f
            val right = 1f - left
            val top = (1f - boxH) * 0.5f
            val bottom = 1f - top
            return QuadPoints(
                topLeft = NormalizedPoint(left, top),
                topRight = NormalizedPoint(right, top),
                bottomRight = NormalizedPoint(right, bottom),
                bottomLeft = NormalizedPoint(left, bottom)
            )
        }
    }
}

data class DetectedQuadResult(
    val quad: QuadPoints?,
    val confidence: Float,
    val stabilityProgress: Float,
    val shouldAutoCapture: Boolean
)

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val rawImagePath: String,
    val processedImagePath: String,
    val corners: QuadPoints = QuadPoints.FULL_FRAME,
    val filter: ScanFilter = ScanFilter.MAGIC_COLOR,
    val rotationDegrees: Int = 0,
    val ocrText: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

data class ScannedDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val pages: List<ScannedPage>,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val captureMode: ScanCaptureMode = ScanCaptureMode.DOCUMENT
) {
    val combinedOcrText: String
        get() = pages.mapNotNull { it.ocrText.takeIf(String::isNotBlank) }.joinToString("\n\n---\n\n")
}
