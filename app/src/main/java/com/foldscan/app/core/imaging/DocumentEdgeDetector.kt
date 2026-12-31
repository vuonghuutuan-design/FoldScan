package com.foldscan.app.core.imaging

import com.foldscan.app.core.model.DetectedQuadResult
import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanCaptureMode
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure Kotlin real-time document & ID card quadrilateral detector designed for CameraX frames.
 * Uses directional Sobel gradients (|Gy| for top/bottom, |Gx| for left/right), outer-vs-center
 * contrast validation, two-pass cross-restricted ray refinement, and RANSAC + orthogonal line fit.
 */
object DocumentEdgeDetector {

    private data class Point2f(val x: Float, val y: Float)
    private data class Line2f(val a: Float, val b: Float, val c: Float) {
        fun distanceTo(p: Point2f): Float = abs(a * p.x + b * p.y + c)
        fun yAt(x: Float): Float? = if (abs(b) > 1e-4f) -(a * x + c) / b else null
        fun xAt(y: Float): Float? = if (abs(a) > 1e-4f) -(b * y + c) / a else null
    }

    fun detectDocumentQuad(
        luma: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
        srcRowStride: Int = srcWidth,
        captureMode: ScanCaptureMode = ScanCaptureMode.DOCUMENT
    ): Pair<QuadPoints, Float>? {
        if (srcWidth < 32 || srcHeight < 32 || luma.isEmpty()) return null

        val maxSide = 256
        val scale = max(srcWidth, srcHeight).toFloat() / maxSide.toFloat()
        val w = max(48, (srcWidth / scale).toInt())
        val h = max(48, (srcHeight / scale).toInt())

        val grid = IntArray(w * h)
        for (y in 0 until h) {
            val sy = min(srcHeight - 1, ((y + 0.5f) * srcHeight / h).toInt())
            val rowOffset = sy * srcRowStride
            for (x in 0 until w) {
                val sx = min(srcWidth - 1, ((x + 0.5f) * srcWidth / w).toInt())
                val idx = rowOffset + sx
                grid[y * w + x] = if (idx < luma.size) (luma[idx].toInt() and 0xFF) else 0
            }
        }

        // 3x3 Gaussian smoothing
        val smooth = IntArray(w * h)
        for (y in 1 until h - 1) {
            val rPrev = (y - 1) * w
            val rCurr = y * w
            val rNext = (y + 1) * w
            for (x in 1 until w - 1) {
                val v = grid[rPrev + x - 1] + 2 * grid[rPrev + x] + grid[rPrev + x + 1] +
                    2 * grid[rCurr + x - 1] + 4 * grid[rCurr + x] + 2 * grid[rCurr + x + 1] +
                    grid[rNext + x - 1] + 2 * grid[rNext + x] + grid[rNext + x + 1]
                smooth[rCurr + x] = v shr 4
            }
        }

        // Directional Sobel magnitudes: |Gx| for vertical borders, |Gy| for horizontal borders
        val magX = IntArray(w * h)
        val magY = IntArray(w * h)
        var sumGx = 0L
        var sumGy = 0L
        var count = 0
        for (y in 2 until h - 2) {
            val rPrev = (y - 1) * w
            val rCurr = y * w
            val rNext = (y + 1) * w
            for (x in 2 until w - 2) {
                val gx = -smooth[rPrev + x - 1] + smooth[rPrev + x + 1] -
                    2 * smooth[rCurr + x - 1] + 2 * smooth[rCurr + x + 1] -
                    smooth[rNext + x - 1] + smooth[rNext + x + 1]
                val gy = -smooth[rPrev + x - 1] - 2 * smooth[rPrev + x] - smooth[rPrev + x + 1] +
                    smooth[rNext + x - 1] + 2 * smooth[rNext + x] + smooth[rNext + x + 1]
                val ax = abs(gx)
                val ay = abs(gy)
                magX[rCurr + x] = ax
                magY[rCurr + x] = ay
                sumGx += ax
                sumGy += ay
                count++
            }
        }

        if (count == 0) return null
        val meanGx = sumGx.toFloat() / count.toFloat()
        val meanGy = sumGy.toFloat() / count.toFloat()
        val threshX = max(22f, meanGx * 1.85f).toInt()
        val threshY = max(22f, meanGy * 1.85f).toInt()

        // Measure outer background vs central subject luma for contrast-transition edge selection
        val outerLuma = estimateOuterLuma(smooth, w, h)
        val centerLuma = estimateCenterLuma(smooth, w, h)
        val hasContrastJump = abs(centerLuma - outerLuma) >= 14f

        val isIdMode = captureMode == ScanCaptureMode.ID_CARD
        val marginX = max(3, (w * (if (isIdMode) 0.04f else 0.025f)).toInt())
        val marginY = max(3, (h * (if (isIdMode) 0.11f else 0.025f)).toInt())
        val maxScanYTop = (h * 0.48f).toInt()
        val minScanYBot = (h * 0.52f).toInt()
        val maxScanXLeft = (w * 0.48f).toInt()
        val minScanXRight = (w * 0.52f).toInt()

        val inlierTol = max(2.2f, min(w, h) * 0.022f)

        // PASS 1: Coarse directional scans
        val xStart1 = if (isIdMode) 0.22f else 0.16f
        val xEnd1 = if (isIdMode) 0.78f else 0.84f
        val yStart1 = if (isIdMode) 0.28f else 0.16f
        val yEnd1 = if (isIdMode) 0.72f else 0.84f

        val topPts1 = scanVerticalRays(
            magY, smooth, w, h, xStart1, xEnd1, marginY, maxScanYTop, step = 1,
            threshY, outerLuma, centerLuma, hasContrastJump
        )
        val bottomPts1 = scanVerticalRays(
            magY, smooth, w, h, xStart1, xEnd1, h - marginY - 1, minScanYBot, step = -1,
            threshY, outerLuma, centerLuma, hasContrastJump
        )
        val leftPts1 = scanHorizontalRays(
            magX, smooth, w, h, yStart1, yEnd1, marginX, maxScanXLeft, step = 1,
            threshX, outerLuma, centerLuma, hasContrastJump
        )
        val rightPts1 = scanHorizontalRays(
            magX, smooth, w, h, yStart1, yEnd1, w - marginX - 1, minScanXRight, step = -1,
            threshX, outerLuma, centerLuma, hasContrastJump
        )

        var topFit = fitLineRansac(topPts1, inlierTol, expectHorizontal = true)
        var bottomFit = fitLineRansac(bottomPts1, inlierTol, expectHorizontal = true)
        var leftFit = fitLineRansac(leftPts1, inlierTol, expectHorizontal = false)
        var rightFit = fitLineRansac(rightPts1, inlierTol, expectHorizontal = false)

        // PASS 2: Cross-restricted refinement using detected vertical/horizontal bounds
        val estTopY = topFit?.first?.yAt(w * 0.5f)
        val estBotY = bottomFit?.first?.yAt(w * 0.5f)
        val estLeftX = leftFit?.first?.xAt(h * 0.5f)
        val estRightX = rightFit?.first?.xAt(h * 0.5f)

        if (estTopY != null && estBotY != null && estBotY - estTopY > h * 0.14f) {
            val padY = (estBotY - estTopY) * 0.14f
            val ryStart = ((estTopY + padY) / h).coerceIn(0.06f, 0.48f)
            val ryEnd = ((estBotY - padY) / h).coerceIn(0.52f, 0.94f)
            if (ryEnd - ryStart >= 0.10f) {
                val leftPts2 = scanHorizontalRays(
                    magX, smooth, w, h, ryStart, ryEnd, marginX, maxScanXLeft, step = 1,
                    threshX, outerLuma, centerLuma, hasContrastJump
                )
                val rightPts2 = scanHorizontalRays(
                    magX, smooth, w, h, ryStart, ryEnd, w - marginX - 1, minScanXRight, step = -1,
                    threshX, outerLuma, centerLuma, hasContrastJump
                )
                fitLineRansac(leftPts2, inlierTol, expectHorizontal = false)?.let { leftFit = it }
                fitLineRansac(rightPts2, inlierTol, expectHorizontal = false)?.let { rightFit = it }
            }
        }

        if (estLeftX != null && estRightX != null && estRightX - estLeftX > w * 0.18f) {
            val padX = (estRightX - estLeftX) * 0.14f
            val rxStart = ((estLeftX + padX) / w).coerceIn(0.05f, 0.48f)
            val rxEnd = ((estRightX - padX) / w).coerceIn(0.52f, 0.95f)
            if (rxEnd - rxStart >= 0.12f) {
                val topPts2 = scanVerticalRays(
                    magY, smooth, w, h, rxStart, rxEnd, marginY, maxScanYTop, step = 1,
                    threshY, outerLuma, centerLuma, hasContrastJump
                )
                val bottomPts2 = scanVerticalRays(
                    magY, smooth, w, h, rxStart, rxEnd, h - marginY - 1, minScanYBot, step = -1,
                    threshY, outerLuma, centerLuma, hasContrastJump
                )
                fitLineRansac(topPts2, inlierTol, expectHorizontal = true)?.let { topFit = it }
                fitLineRansac(bottomPts2, inlierTol, expectHorizontal = true)?.let { bottomFit = it }
            }
        }

        val finalTop = topFit ?: return null
        val finalBottom = bottomFit ?: return null
        val finalLeft = leftFit ?: return null
        val finalRight = rightFit ?: return null

        val tl = intersect(finalTop.first, finalLeft.first) ?: return null
        val tr = intersect(finalTop.first, finalRight.first) ?: return null
        val br = intersect(finalBottom.first, finalRight.first) ?: return null
        val bl = intersect(finalBottom.first, finalLeft.first) ?: return null

        val quad = QuadPoints(
            topLeft = NormalizedPoint((tl.x / w).coerceIn(0.01f, 0.99f), (tl.y / h).coerceIn(0.01f, 0.99f)),
            topRight = NormalizedPoint((tr.x / w).coerceIn(0.01f, 0.99f), (tr.y / h).coerceIn(0.01f, 0.99f)),
            bottomRight = NormalizedPoint((br.x / w).coerceIn(0.01f, 0.99f), (br.y / h).coerceIn(0.01f, 0.99f)),
            bottomLeft = NormalizedPoint((bl.x / w).coerceIn(0.01f, 0.99f), (bl.y / h).coerceIn(0.01f, 0.99f))
        )

        if (!isGeometricallyValidQuad(quad, tl, tr, br, bl, w.toFloat(), h.toFloat(), captureMode)) {
            return null
        }

        val avgInlierRatio = (finalTop.second + finalBottom.second + finalLeft.second + finalRight.second) / 4f
        val areaTarget = if (isIdMode) 0.18f else 0.42f
        val areaFactor = (abs(quad.signedArea()) / areaTarget).coerceIn(0.55f, 1.0f)
        val confidence = (avgInlierRatio * 0.8f + areaFactor * 0.2f).coerceIn(0f, 1f)
        if (confidence < 0.48f) return null

        return quad to confidence
    }

    private fun scanVerticalRays(
        magY: IntArray,
        smooth: IntArray,
        w: Int,
        h: Int,
        fracStart: Float,
        fracEnd: Float,
        startY: Int,
        endY: Int,
        step: Int,
        threshold: Int,
        outerLuma: Float,
        centerLuma: Float,
        hasContrastJump: Boolean
    ): List<Point2f> {
        val samples = 26
        val pts = ArrayList<Point2f>(samples)
        val span = (fracEnd - fracStart).coerceAtLeast(0.05f)
        for (i in 0 until samples) {
            val x = ((fracStart + span * (i.toFloat() / (samples - 1))) * w).toInt().coerceIn(3, w - 4)
            findBestTransitionY(
                magY, smooth, w, h, x, startY, endY, step, threshold,
                outerLuma, centerLuma, hasContrastJump
            )?.let { pts.add(Point2f(x.toFloat(), it.toFloat())) }
        }
        return pts
    }

    private fun scanHorizontalRays(
        magX: IntArray,
        smooth: IntArray,
        w: Int,
        h: Int,
        fracStart: Float,
        fracEnd: Float,
        startX: Int,
        endX: Int,
        step: Int,
        threshold: Int,
        outerLuma: Float,
        centerLuma: Float,
        hasContrastJump: Boolean
    ): List<Point2f> {
        val samples = 26
        val pts = ArrayList<Point2f>(samples)
        val span = (fracEnd - fracStart).coerceAtLeast(0.05f)
        for (i in 0 until samples) {
            val y = ((fracStart + span * (i.toFloat() / (samples - 1))) * h).toInt().coerceIn(3, h - 4)
            findBestTransitionX(
                magX, smooth, w, y, startX, endX, step, threshold,
                outerLuma, centerLuma, hasContrastJump
            )?.let { pts.add(Point2f(it.toFloat(), y.toFloat())) }
        }
        return pts
    }

    private fun findBestTransitionY(
        magY: IntArray,
        smooth: IntArray,
        w: Int,
        h: Int,
        x: Int,
        startY: Int,
        endY: Int,
        step: Int,
        threshold: Int,
        outerLuma: Float,
        centerLuma: Float,
        hasContrastJump: Boolean
    ): Int? {
        var firstFallback: Int? = null
        var y = startY
        while (if (step > 0) y < endY else y > endY) {
            val m = magY[y * w + x]
            if (m >= threshold) {
                var bestY = y
                var bestM = m
                for (k in 1..3) {
                    val ny = y + step * k
                    if (ny in 2 until h - 2) {
                        val nm = magY[ny * w + x]
                        if (nm > bestM) {
                            bestM = nm
                            bestY = ny
                        }
                    }
                }
                if (firstFallback == null) firstFallback = bestY
                if (!hasContrastJump) return bestY

                val outerIdx = (bestY - step * 3).coerceIn(1, h - 2) * w + x
                val innerIdx = (bestY + step * 3).coerceIn(1, h - 2) * w + x
                val outerPx = smooth[outerIdx].toFloat()
                val innerPx = smooth[innerIdx].toFloat()
                val outerDiff = abs(outerPx - outerLuma)
                val innerDiff = abs(innerPx - centerLuma)
                val crossDiff = abs(innerPx - outerPx)
                if (crossDiff >= 12f && innerDiff < abs(innerPx - outerLuma) + 10f && outerDiff < abs(outerPx - centerLuma) + 16f) {
                    return bestY
                }
                // Skip across local peak width before looking for next candidate
                y = bestY + step * 4
                continue
            }
            y += step
        }
        return firstFallback
    }

    private fun findBestTransitionX(
        magX: IntArray,
        smooth: IntArray,
        w: Int,
        y: Int,
        startX: Int,
        endX: Int,
        step: Int,
        threshold: Int,
        outerLuma: Float,
        centerLuma: Float,
        hasContrastJump: Boolean
    ): Int? {
        val row = y * w
        var firstFallback: Int? = null
        var x = startX
        while (if (step > 0) x < endX else x > endX) {
            val m = magX[row + x]
            if (m >= threshold) {
                var bestX = x
                var bestM = m
                for (k in 1..3) {
                    val nx = x + step * k
                    if (nx in 2 until w - 2) {
                        val nm = magX[row + nx]
                        if (nm > bestM) {
                            bestM = nm
                            bestX = nx
                        }
                    }
                }
                if (firstFallback == null) firstFallback = bestX
                if (!hasContrastJump) return bestX

                val outerPx = smooth[row + (bestX - step * 3).coerceIn(1, w - 2)].toFloat()
                val innerPx = smooth[row + (bestX + step * 3).coerceIn(1, w - 2)].toFloat()
                val outerDiff = abs(outerPx - outerLuma)
                val innerDiff = abs(innerPx - centerLuma)
                val crossDiff = abs(innerPx - outerPx)
                if (crossDiff >= 12f && innerDiff < abs(innerPx - outerLuma) + 10f && outerDiff < abs(outerPx - centerLuma) + 16f) {
                    return bestX
                }
                x = bestX + step * 4
                continue
            }
            x += step
        }
        return firstFallback
    }

    private fun estimateOuterLuma(smooth: IntArray, w: Int, h: Int): Float {
        var sum = 0L
        var cnt = 0
        val bandY = max(2, (h * 0.05f).toInt())
        val bandX = max(2, (w * 0.05f).toInt())
        for (y in 1 until h - 1 step 2) {
            val row = y * w
            for (x in 1 until w - 1 step 2) {
                if (y < bandY || y >= h - bandY || x < bandX || x >= w - bandX) {
                    sum += smooth[row + x]
                    cnt++
                }
            }
        }
        return if (cnt > 0) sum.toFloat() / cnt else 128f
    }

    private fun estimateCenterLuma(smooth: IntArray, w: Int, h: Int): Float {
        var sum = 0L
        var cnt = 0
        val x0 = (w * 0.38f).toInt()
        val x1 = (w * 0.62f).toInt()
        val y0 = (h * 0.40f).toInt()
        val y1 = (h * 0.60f).toInt()
        for (y in y0 until y1 step 2) {
            val row = y * w
            for (x in x0 until x1 step 2) {
                sum += smooth[row + x]
                cnt++
            }
        }
        return if (cnt > 0) sum.toFloat() / cnt else 128f
    }

    private fun fitLineRansac(
        pts: List<Point2f>,
        tolerance: Float,
        expectHorizontal: Boolean
    ): Pair<Line2f, Float>? {
        if (pts.size < 4) return null
        var bestLine: Line2f? = null
        var bestInliers = 0
        val n = pts.size

        for (i in 0 until n) {
            for (j in i + 2 until n step max(1, n / 8)) {
                val p1 = pts[i]
                val p2 = pts[j]
                val dx = p2.x - p1.x
                val dy = p2.y - p1.y
                val len = hypot(dx, dy)
                if (len < 4f) continue

                if (expectHorizontal && abs(dy) > abs(dx) * 0.72f) continue
                if (!expectHorizontal && abs(dx) > abs(dy) * 0.72f) continue

                val a = -dy / len
                val b = dx / len
                val c = -(a * p1.x + b * p1.y)
                val line = Line2f(a, b, c)

                var inliers = 0
                for (p in pts) {
                    if (line.distanceTo(p) <= tolerance) inliers++
                }
                if (inliers > bestInliers) {
                    bestInliers = inliers
                    bestLine = line
                }
            }
        }

        val line = bestLine ?: return null
        val support = bestInliers.toFloat() / pts.size.toFloat()
        if (support < 0.40f) return null

        val inlierPts = pts.filter { line.distanceTo(it) <= tolerance }
        val refined = refitLineLeastSquares(inlierPts) ?: line
        return refined to support
    }

    private fun refitLineLeastSquares(pts: List<Point2f>): Line2f? {
        if (pts.size < 2) return null
        var meanX = 0f
        var meanY = 0f
        for (p in pts) {
            meanX += p.x
            meanY += p.y
        }
        meanX /= pts.size
        meanY /= pts.size

        var sxx = 0f
        var syy = 0f
        var sxy = 0f
        for (p in pts) {
            val dx = p.x - meanX
            val dy = p.y - meanY
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }

        val trace = sxx + syy
        val diff = sxx - syy
        val disc = sqrt(max(0f, diff * diff + 4f * sxy * sxy))
        val lambda1 = (trace + disc) * 0.5f

        val vx: Float
        val vy: Float
        if (abs(sxy) > 1e-4f) {
            vx = lambda1 - syy
            vy = sxy
        } else if (sxx >= syy) {
            vx = 1f
            vy = 0f
        } else {
            vx = 0f
            vy = 1f
        }

        val len = hypot(vx, vy)
        if (len < 1e-4f) return null
        val a = -vy / len
        val b = vx / len
        val c = -(a * meanX + b * meanY)
        return Line2f(a, b, c)
    }

    private fun intersect(l1: Line2f, l2: Line2f): Point2f? {
        val det = l1.a * l2.b - l2.a * l1.b
        if (abs(det) < 1e-3f) return null
        val x = (l1.b * l2.c - l2.b * l1.c) / det
        val y = (l2.a * l1.c - l1.a * l2.c) / det
        return Point2f(x, y)
    }

    private fun isGeometricallyValidQuad(
        quad: QuadPoints,
        rawTl: Point2f,
        rawTr: Point2f,
        rawBr: Point2f,
        rawBl: Point2f,
        w: Float,
        h: Float,
        captureMode: ScanCaptureMode
    ): Boolean {
        val rawPts = listOf(rawTl, rawTr, rawBr, rawBl)
        if (rawPts.any { it.x < -w * 0.12f || it.x > w * 1.12f || it.y < -h * 0.12f || it.y > h * 1.12f }) {
            return false
        }
        val pts = quad.asList()
        val area = abs(quad.signedArea())
        val minArea = when (captureMode) {
            ScanCaptureMode.ID_CARD -> 0.045f
            ScanCaptureMode.RECEIPT -> 0.06f
            else -> 0.12f
        }
        if (area < minArea || area > 0.94f) return false

        // Aspect check in real image pixel coordinates for ID cards (~1.586:1 ISO/ID-1)
        if (captureMode == ScanCaptureMode.ID_CARD) {
            val topLen = hypot(rawTr.x - rawTl.x, rawTr.y - rawTl.y)
            val botLen = hypot(rawBr.x - rawBl.x, rawBr.y - rawBl.y)
            val leftLen = hypot(rawBl.x - rawTl.x, rawBl.y - rawTl.y)
            val rightLen = hypot(rawBr.x - rawTr.x, rawBr.y - rawTr.y)
            val avgW = (topLen + botLen) * 0.5f
            val avgH = max(1f, (leftLen + rightLen) * 0.5f)
            val aspect = avgW / avgH
            val validCardAspect = (aspect in 1.15f..2.20f) || (aspect in 0.45f..0.87f)
            if (!validCardAspect) return false
        }

        var prevSign = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val v1x = a.x - b.x
            val v1y = a.y - b.y
            val v2x = c.x - b.x
            val v2y = c.y - b.y
            val cross = v1x * v2y - v1y * v2x
            if (abs(cross) < 1e-4f) return false
            if (i == 0) {
                prevSign = cross
            } else if (prevSign * cross <= 0f) {
                return false
            }

            val dot = v1x * v2x + v1y * v2y
            val len1 = hypot(v1x, v1y)
            val len2 = hypot(v2x, v2y)
            val minSide = if (captureMode == ScanCaptureMode.ID_CARD) 0.09f else 0.12f
            if (len1 < minSide || len2 < minSide) return false
            val cosAngle = (dot / (len1 * len2)).coerceIn(-1f, 1f)
            val angleDeg = Math.toDegrees(acos(cosAngle.toDouble()))
            if (angleDeg < 50.0 || angleDeg > 130.0) return false
        }
        return true
    }
}

/**
 * Smooths detected quadrilaterals over time and tracks physical device/document stability
 * to trigger hands-free Auto-Capture (ideal for Galaxy Z Fold 7 Tabletop Flex Mode & Cover quick scan).
 */
class QuadStabilityTracker(
    private val autoCaptureHoldMs: Long = 800L,
    private val cooldownAfterCaptureMs: Long = 2200L
) {
    private var smoothedQuad: QuadPoints? = null
    private var steadySinceMs: Long = 0L
    private var lastCaptureMs: Long = -1L
    private var missCount: Int = 0

    fun reset() {
        smoothedQuad = null
        steadySinceMs = 0L
        missCount = 0
    }

    fun markCaptured(nowMs: Long = System.currentTimeMillis()) {
        lastCaptureMs = nowMs
        steadySinceMs = 0L
    }

    fun update(
        detected: Pair<QuadPoints, Float>?,
        autoCaptureEnabled: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): DetectedQuadResult {
        if (detected == null) {
            missCount++
            if (missCount > 4) {
                smoothedQuad = null
                steadySinceMs = 0L
            }
            return DetectedQuadResult(
                quad = smoothedQuad,
                confidence = 0f,
                stabilityProgress = 0f,
                shouldAutoCapture = false
            )
        }

        missCount = 0
        val (newQuad, confidence) = detected
        val prev = smoothedQuad
        if (prev == null) {
            smoothedQuad = newQuad
            steadySinceMs = nowMs
            return DetectedQuadResult(newQuad, confidence, 0f, false)
        }

        val maxDrift = maxCornerDelta(prev, newQuad)
        val alpha = if (maxDrift < 0.025f) 0.24f else 0.45f
        val blended = QuadPoints(
            topLeft = lerp(prev.topLeft, newQuad.topLeft, alpha),
            topRight = lerp(prev.topRight, newQuad.topRight, alpha),
            bottomRight = lerp(prev.bottomRight, newQuad.bottomRight, alpha),
            bottomLeft = lerp(prev.bottomLeft, newQuad.bottomLeft, alpha)
        )
        smoothedQuad = blended

        if (maxDrift > 0.024f || confidence < 0.56f) {
            steadySinceMs = nowMs
            return DetectedQuadResult(blended, confidence, 0f, false)
        }

        if (steadySinceMs == 0L) steadySinceMs = nowMs
        val elapsed = nowMs - steadySinceMs
        val progress = (elapsed.toFloat() / autoCaptureHoldMs.toFloat()).coerceIn(0f, 1f)
        val inCooldown = lastCaptureMs >= 0L && (nowMs - lastCaptureMs) < cooldownAfterCaptureMs
        val trigger = autoCaptureEnabled && !inCooldown && progress >= 1f

        if (trigger) {
            lastCaptureMs = nowMs
            steadySinceMs = 0L
        }

        return DetectedQuadResult(
            quad = blended,
            confidence = confidence,
            stabilityProgress = if (autoCaptureEnabled && !inCooldown) progress else 0f,
            shouldAutoCapture = trigger
        )
    }

    private fun maxCornerDelta(a: QuadPoints, b: QuadPoints): Float {
        return max(
            max(dist(a.topLeft, b.topLeft), dist(a.topRight, b.topRight)),
            max(dist(a.bottomRight, b.bottomRight), dist(a.bottomLeft, b.bottomLeft))
        )
    }

    private fun dist(a: NormalizedPoint, b: NormalizedPoint): Float = hypot(a.x - b.x, a.y - b.y)

    private fun lerp(a: NormalizedPoint, b: NormalizedPoint, t: Float): NormalizedPoint {
        return NormalizedPoint(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t
        )
    }
}
