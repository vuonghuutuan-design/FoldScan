package com.foldscan.app.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.foldscan.app.core.imaging.DocumentEdgeDetector
import com.foldscan.app.core.imaging.QuadStabilityTracker
import com.foldscan.app.core.model.DetectedQuadResult
import kotlin.math.max
import kotlin.math.min

/**
 * Analyzes live CameraX Y-plane frames in the display's upright orientation,
 * runs [DocumentEdgeDetector], and reports smoothed quad + stability state.
 */
class DocumentAnalyzer(
    private val onResult: (DetectedQuadResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val tracker = QuadStabilityTracker()

    @Volatile
    var autoCaptureEnabled: Boolean = true

    @Volatile
    var isPaused: Boolean = false

    @Volatile
    var captureMode: com.foldscan.app.core.model.ScanCaptureMode =
        com.foldscan.app.core.model.ScanCaptureMode.DOCUMENT

    fun resetTracker() {
        tracker.reset()
    }

    fun markCaptured() {
        tracker.markCaptured()
    }

    override fun analyze(image: ImageProxy) {
        try {
            if (isPaused) return
            val yPlane = image.planes.firstOrNull() ?: return
            val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

            val (luma, uprightW, uprightH) = sampleOrientedLuma(
                buffer = yPlane.buffer,
                srcWidth = image.width,
                srcHeight = image.height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                rotationDegrees = rotation
            )

            val detected = DocumentEdgeDetector.detectDocumentQuad(
                luma = luma,
                srcWidth = uprightW,
                srcHeight = uprightH,
                srcRowStride = uprightW,
                captureMode = captureMode
            )
            val result = tracker.update(
                detected = detected,
                autoCaptureEnabled = autoCaptureEnabled
            )
            onResult(result)
        } finally {
            image.close()
        }
    }

    /**
     * Downscales and rotates the Y-plane directly into a compact upright byte array
     * so coordinates match the visible viewfinder without allocating intermediate Bitmaps.
     */
    private fun sampleOrientedLuma(
        buffer: java.nio.ByteBuffer,
        srcWidth: Int,
        srcHeight: Int,
        rowStride: Int,
        pixelStride: Int,
        rotationDegrees: Int
    ): Triple<ByteArray, Int, Int> {
        val dup = buffer.duplicate()
        dup.rewind()
        val capacity = dup.remaining()

        val rotatedDims = (rotationDegrees == 90 || rotationDegrees == 270)
        val uprightWFull = if (rotatedDims) srcHeight else srcWidth
        val uprightHFull = if (rotatedDims) srcWidth else srcHeight

        val maxSide = 256f
        val scale = min(1f, maxSide / max(uprightWFull, uprightHFull).toFloat())
        val outW = max(48, (uprightWFull * scale).toInt())
        val outH = max(48, (uprightHFull * scale).toInt())

        val out = ByteArray(outW * outH)
        for (oy in 0 until outH) {
            val u = (oy + 0.5f) / outH.toFloat()
            for (ox in 0 until outW) {
                val v = (ox + 0.5f) / outW.toFloat()
                val (sx, sy) = when (rotationDegrees) {
                    90 -> {
                        val rx = (u * srcWidth).toInt()
                        val ry = ((1f - v) * srcHeight).toInt()
                        rx to ry
                    }
                    180 -> {
                        val rx = ((1f - v) * srcWidth).toInt()
                        val ry = ((1f - u) * srcHeight).toInt()
                        rx to ry
                    }
                    270 -> {
                        val rx = ((1f - u) * srcWidth).toInt()
                        val ry = (v * srcHeight).toInt()
                        rx to ry
                    }
                    else -> {
                        val rx = (v * srcWidth).toInt()
                        val ry = (u * srcHeight).toInt()
                        rx to ry
                    }
                }
                val cx = sx.coerceIn(0, srcWidth - 1)
                val cy = sy.coerceIn(0, srcHeight - 1)
                val idx = cy * rowStride + cx * pixelStride
                out[oy * outW + ox] = if (idx in 0 until capacity) dup.get(idx) else 0
            }
        }
        return Triple(out, outW, outH)
    }
}
