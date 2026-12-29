package com.foldscan.app.core.imaging

import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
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

        // Dark desk (luma = 38) with bright slightly skewed paper quad (luma = 228)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h
                // Perspective paper boundary roughly [0.16..0.84] x [0.14..0.86]
                val leftEdge = 0.16f + 0.03f * v
                val rightEdge = 0.84f - 0.02f * v
                val topEdge = 0.14f + 0.02f * u
                val bottomEdge = 0.86f - 0.01f * u

                val insidePaper = u in leftEdge..rightEdge && v in topEdge..bottomEdge
                var value = if (insidePaper) 228 else 38

                // Simulate interior printed horizontal text lines inside paper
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

        // Immediately after capture, cooldown blocks double-snap
        val rCooldown = tracker.update(quad to 0.85f, autoCaptureEnabled = true, nowMs = 2700L)
        assertFalse(rCooldown.shouldAutoCapture)
    }
}
