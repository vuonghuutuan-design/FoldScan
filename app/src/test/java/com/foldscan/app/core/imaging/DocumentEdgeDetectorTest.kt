package com.foldscan.app.core.imaging

import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanCaptureMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DocumentEdgeDetectorTest {

    @Test
    fun `detectDocumentQuad locates paper sheet with interior text on darker background`() {
        val w = 240
        val h = 180
        val luma = ByteArray(w * h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h
                val leftEdge = 0.16f + 0.03f * v
                val rightEdge = 0.84f - 0.02f * v
                val topEdge = 0.14f + 0.02f * u
                val bottomEdge = 0.86f - 0.01f * u

                val insidePaper = u in leftEdge..rightEdge && v in topEdge..bottomEdge
                var value = if (insidePaper) 228 else 38

                if (insidePaper && u in 0.25f..0.75f && v in 0.25f..0.75f && (y % 12 in 0..2)) {
                    value = 45
                }
                luma[y * w + x] = value.toByte()
            }
        }

        val detected = DocumentEdgeDetector.detectDocumentQuad(luma, w, h)
        assertNotNull("Expected document quad to be detected", detected)
        val (quad, confidence) = detected!!
        assertTrue("Expected high confidence, got $confidence", confidence > 0.55f)
        assertTrue("Expected valid convex quad", quad.isValid())
        assertTrue("Top-left X near 0.16, got ${quad.topLeft.x}", abs(quad.topLeft.x - 0.165f) < 0.06f)
        assertTrue("Top-right X near 0.84, got ${quad.topRight.x}", abs(quad.topRight.x - 0.835f) < 0.06f)
        assertTrue("Top-left Y near 0.14, got ${quad.topLeft.y}", abs(quad.topLeft.y - 0.145f) < 0.06f)
        assertTrue("Bottom-left Y near 0.86, got ${quad.bottomLeft.y}", abs(quad.bottomLeft.y - 0.855f) < 0.06f)
    }

    @Test
    fun `detectDocumentQuad accurately frames small ID card despite desk clutter and internal portrait photo`() {
        // Portrait 3:4 camera stream (240x320) framing a horizontal ID card at ~20cm distance
        val w = 240
        val h = 320
        val luma = ByteArray(w * h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h

                // Simulated noisy desk background with laptop/desk edge near top (v < 0.07) and bottom (v > 0.93)
                var value = when {
                    v < 0.07f || v > 0.93f -> 195
                    else -> 58 + ((x * 7 + y * 5) % 9)
                }

                // ID card occupies u: 0.14..0.86 (width 0.72), v: 0.34..0.68 (height 0.34 -> 1.586:1 ratio in 3:4)
                val inCard = u in 0.14f..0.86f && v in 0.34f..0.68f
                if (inCard) {
                    value = 212
                    // Portrait photo box on left of CCCD + QR code on top-right + text rows
                    if (u in 0.19f..0.35f && v in 0.42f..0.62f) value = 85
                    if (u in 0.70f..0.81f && v in 0.38f..0.49f) value = 60
                    if (u in 0.40f..0.78f && v in 0.48f..0.63f && (y % 9 in 0..2)) value = 55
                }
                luma[y * h / h * w + x] = value.toByte()
            }
        }

        val detected = DocumentEdgeDetector.detectDocumentQuad(
            luma = luma,
            srcWidth = w,
            srcHeight = h,
            captureMode = ScanCaptureMode.ID_CARD
        )
        assertNotNull("Expected ID card quad to be detected", detected)
        val (quad, confidence) = detected!!
        assertTrue("Expected solid ID card confidence, got $confidence", confidence > 0.50f)
        assertTrue("Top-left X near 0.14, got ${quad.topLeft.x}", abs(quad.topLeft.x - 0.14f) < 0.05f)
        assertTrue("Top-right X near 0.86, got ${quad.topRight.x}", abs(quad.topRight.x - 0.86f) < 0.05f)
        assertTrue("Top-left Y near 0.34, got ${quad.topLeft.y}", abs(quad.topLeft.y - 0.34f) < 0.05f)
        assertTrue("Bottom-left Y near 0.68, got ${quad.bottomLeft.y}", abs(quad.bottomLeft.y - 0.68f) < 0.05f)
    }

    @Test
    fun `detectDocumentQuad accurately frames narrow vertical receipt via two-pass refinement`() {
        val w = 240
        val h = 320
        val luma = ByteArray(w * h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h
                val inReceipt = u in 0.31f..0.69f && v in 0.12f..0.88f
                var value = if (inReceipt) 235 else 42
                if (inReceipt && u in 0.36f..0.64f && v in 0.20f..0.80f && (y % 11 in 0..2)) {
                    value = 50
                }
                luma[y * w + x] = value.toByte()
            }
        }

        val detected = DocumentEdgeDetector.detectDocumentQuad(
            luma = luma,
            srcWidth = w,
            srcHeight = h,
            captureMode = ScanCaptureMode.RECEIPT
        )
        assertNotNull("Expected narrow receipt quad to be detected", detected)
        val (quad, _) = detected!!
        assertTrue("Left edge near 0.31, got ${quad.topLeft.x}", abs(quad.topLeft.x - 0.31f) < 0.05f)
        assertTrue("Right edge near 0.69, got ${quad.topRight.x}", abs(quad.topRight.x - 0.69f) < 0.05f)
        assertTrue("Top edge near 0.12, got ${quad.topLeft.y}", abs(quad.topLeft.y - 0.12f) < 0.05f)
        assertTrue("Bottom edge near 0.88, got ${quad.bottomLeft.y}", abs(quad.bottomLeft.y - 0.88f) < 0.05f)
    }

    @Test
    fun `idCardGuide preserves ISO ID-1 1_586 aspect ratio inside portrait 3 to 4 frame`() {
        val guide = QuadPoints.idCardGuide(0.75f)
        val wNorm = guide.topRight.x - guide.topLeft.x
        val hNorm = guide.bottomLeft.y - guide.topLeft.y
        val physicalAspect = (wNorm * 0.75f) / hNorm
        assertTrue("Expected ~1.586 aspect, got $physicalAspect", abs(physicalAspect - 1.586f) < 0.05f)
    }

    @Test
    fun `stability tracker triggers auto capture after steady hold and respects cooldown`() {
        val tracker = QuadStabilityTracker(autoCaptureHoldMs = 800L, cooldownAfterCaptureMs = 2000L)
        val quad = QuadPoints(
            NormalizedPoint(0.15f, 0.15f),
            NormalizedPoint(0.85f, 0.15f),
            NormalizedPoint(0.85f, 0.85f),
            NormalizedPoint(0.15f, 0.85f)
        )

        val r0 = tracker.update(quad to 0.85f, autoCaptureEnabled = true, nowMs = 1000L)
        assertFalse(r0.shouldAutoCapture)

        val rMid = tracker.update(quad to 0.85f, autoCaptureEnabled = true, nowMs = 1400L)
        assertFalse(rMid.shouldAutoCapture)
        assertTrue(rMid.stabilityProgress in 0.4f..0.6f)

        val rTrigger = tracker.update(quad to 0.85f, autoCaptureEnabled = true, nowMs = 1850L)
        assertTrue("Should auto-capture once steady hold elapsed", rTrigger.shouldAutoCapture)

        val rCooldown = tracker.update(quad to 0.85f, autoCaptureEnabled = true, nowMs = 2700L)
        assertFalse(rCooldown.shouldAutoCapture)
    }
}
