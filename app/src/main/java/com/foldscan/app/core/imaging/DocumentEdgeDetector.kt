package com.foldscan.app.core.imaging

import com.foldscan.app.core.model.DetectedQuadResult
import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure Kotlin real-time document quadrilateral detector designed for CameraX ImageAnalysis frames.
 * Downscales input luminance planes into a fast analysis grid (~192px max dim), computes smoothed
 * Sobel gradients, scans outer boundary rays to reject interior printed text, fits 4 lines via
 * deterministic RANSAC, intersects corners, and validates document geometry.
 */
object DocumentEdgeDetector {

    private data class Point2f(val x: Float, val y: Float)
    private data class Line2f(val a: Float, val b: Float, val c: Float) {
        // Line equation: a*x + b*y + c = 0, normalized with hypot(a, b) == 1
        fun distanceTo(p: Point2f): Float = abs(a * p.x + b * p.y + c)
    }

    /**
     * Detects document corners from an 8-bit grayscale/Y-plane buffer.
     * Returns normalized [QuadPoints] in [0f..1f] coordinates plus confidence [0f..1f], or null if
     * no clear quadrilateral document boundary is present.
     */
    fun detectDocumentQuad(
        luma: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
        srcRowStride: Int = srcWidth
    ): Pair<QuadPoints, Float>? {
        if (srcWidth < 32 || srcHeight < 32 || luma.isEmpty()) return null

        // Downscale to compact analysis buffer (max 192px on longest side) for <6ms frame latency
        val maxSide = 192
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

        // 3x3 Gaussian-weighted smoothing to suppress paper grain and fine text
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

        // Compute Sobel gradient magnitude
        val mag = IntArray(w * h)
        var sumMag = 0L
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
                val m = abs(gx) + abs(gy)
                mag[rCurr + x] = m
                sumMag += m
                count++
            }
        }

        if (count == 0) return null
        val meanMag = sumMag.toFloat() / count.toFloat()
        val edgeThreshold = max(36f, meanMag * 2.15f).toInt()

        val marginX = max(3, (w * 0.03f).toInt())
        val marginY = max(3, (h * 0.03f).toInt())
        val samplesPerSide = 26

        // Scan inward from all 4 image edges to pick outer paper boundary points (skipping interior text)
        val topPts = ArrayList<Point2f>(samplesPerSide)
        val bottomPts = ArrayList<Point2f>(samplesPerSide)
        val leftPts = ArrayList<Point2f>(samplesPerSide)
        val rightPts = ArrayList<Point2f>(samplesPerSide)

        for (i in 0 until samplesPerSide) {
            val frac = 0.14f + 0.72f * (i.toFloat() / (samplesPerSide - 1))
            val x = (frac * w).toInt().coerceIn(marginX, w - marginX - 1)

            // Top -> inward
            findFirstStrongPeakY(mag, w, x, marginY, (h * 0.45f).toInt(), 1, edgeThreshold)?.let {
                topPts.add(Point2f(x.toFloat(), it.toFloat()))
            }
            // Bottom -> inward
            findFirstStrongPeakY(mag, w, x, h - marginY - 1, (h * 0.55f).toInt(), -1, edgeThreshold)?.let {
                bottomPts.add(Point2f(x.toFloat(), it.toFloat()))
            }

            val y = (frac * h).toInt().coerceIn(marginY, h - marginY - 1)
            // Left -> inward
            findFirstStrongPeakX(mag, w, y, marginX, (w * 0.45f).toInt(), 1, edgeThreshold)?.let {
                leftPts.add(Point2f(it.toFloat(), y.toFloat()))
            }
            // Right -> inward
            findFirstStrongPeakX(mag, w, y, w - marginX - 1, (w * 0.55f).toInt(), -1, edgeThreshold)?.let {
                rightPts.add(Point2f(it.toFloat(), y.toFloat()))
            }
        }

        if (topPts.size < 6 || bottomPts.size < 6 || leftPts.size < 6 || rightPts.size < 6) {
            return null
        }

        val inlierTol = max(2.2f, min(w, h) * 0.022f)
        val topFit = fitLineRansac(topPts, inlierTol, expectHorizontal = true) ?: return null
        val bottomFit = fitLineRansac(bottomPts, inlierTol, expectHorizontal = true) ?: return null
        val leftFit = fitLineRansac(leftPts, inlierTol, expectHorizontal = false) ?: return null
        val rightFit = fitLineRansac(rightPts, inlierTol, expectHorizontal = false) ?: return null

        val tl = intersect(topFit.first, leftFit.first) ?: return null
        val tr = intersect(topFit.first, rightFit.first) ?: return null
        val br = intersect(bottomFit.first, rightFit.first) ?: return null
        val bl = intersect(bottomFit.first, leftFit.first) ?: return null

        val quad = QuadPoints(
            topLeft = NormalizedPoint((tl.x / w).coerceIn(0.01f, 0.99f), (tl.y / h).coerceIn(0.01f, 0.99f)),
            topRight = NormalizedPoint((tr.x / w).coerceIn(0.01f, 0.99f), (tr.y / h).coerceIn(0.01f, 0.99f)),
            bottomRight = NormalizedPoint((br.x / w).coerceIn(0.01f, 0.99f), (br.y / h).coerceIn(0.01f, 0.99f)),
            bottomLeft = NormalizedPoint((bl.x / w).coerceIn(0.01f, 0.99f), (bl.y / h).coerceIn(0.01f, 0.99f))
        )

        if (!isGeometricallyValidQuad(quad, tl, tr, br, bl, w.toFloat(), h.toFloat())) {
            return null
        }

        val avgInlierRatio = (topFit.second + bottomFit.second + leftFit.second + rightFit.second) / 4f
        val areaFactor = (abs(quad.signedArea()) / 0.45f).coerceIn(0.5f, 1.0f)
        val confidence = (avgInlierRatio * 0.8f + areaFactor * 0.2f).coerceIn(0f, 1f)
        if (confidence < 0.48f) return null

        return quad to confidence
    }

    private fun findFirstStrongPeakY(
        mag: IntArray,
        w: Int,
        x: Int,
        startY: Int,
        endY: Int,
        step: Int,
        threshold: Int
    ): Int? {
        var y = startY
        while (if (step > 0) y < endY else y > endY) {
            val m = mag[y * w + x]
            if (m >= threshold) {
                // Local 1D peak refinement along scan direction
                var bestY = y
                var bestM = m
                for (k in 1..3) {
                    val ny = y + step * k
                    if (ny in 2 until (mag.size / w) - 2) {
                        val nm = mag[ny * w + x]
                        if (nm > bestM) {
                            bestM = nm
                            bestY = ny
                        }
                    }
                }
                return bestY
            }
            y += step
        }
        return null
    }

    private fun findFirstStrongPeakX(
        mag: IntArray,
        w: Int,
        y: Int,
        startX: Int,
        endX: Int,
        step: Int,
        threshold: Int
    ): Int? {
        val row = y * w
        var x = startX
        while (if (step > 0) x < endX else x > endX) {
            val m = mag[row + x]
            if (m >= threshold) {
                var bestX = x
                var bestM = m
                for (k in 1..3) {
                    val nx = x + step * k
                    if (nx in 2 until w - 2) {
                        val nm = mag[row + nx]
                        if (nm > bestM) {
                            bestM = nm
                            bestX = nx
                        }
                    }
                }
                return bestX
            }
            x += step
        }
        return null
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

        // Deterministic pair sampling covering full span
        for (i in 0 until n) {
            for (j in i + 2 until n step max(1, n / 8)) {
                val p1 = pts[i]
                val p2 = pts[j]
                val dx = p2.x - p1.x
                val dy = p2.y - p1.y
                val len = hypot(dx, dy)
                if (len < 4f) continue

                // Reject lines skewed > ~38 degrees away from expected orientation
                if (expectHorizontal && abs(dy) > abs(dx) * 0.8f) continue
                if (!expectHorizontal && abs(dx) > abs(dy) * 0.8f) continue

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
        if (support < 0.42f) return null

        // Refit least-squares orthogonal regression on inliers for smooth precision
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

        // Principal direction eigenvector of covariance matrix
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
        h: Float
    ): Boolean {
        // Ensure raw intersections don't shoot wildly outside frame
        val rawPts = listOf(rawTl, rawTr, rawBr, rawBl)
        if (rawPts.any { it.x < -w * 0.12f || it.x > w * 1.12f || it.y < -h * 0.12f || it.y > h * 1.12f }) {
            return false
        }
        val pts = quad.asList()
        val area = abs(quad.signedArea())
        if (area < 0.14f || area > 0.94f) return false

        // Convexity & interior angles between 45° and 135°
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
            if (len1 < 0.12f || len2 < 0.12f) return false
            val cosAngle = (dot / (len1 * len2)).coerceIn(-1f, 1f)
            val angleDeg = Math.toDegrees(acos(cosAngle.toDouble()))
            if (angleDeg < 45.0 || angleDeg > 135.0) return false
        }
        return true
    }
}

/**
 * Smooths detected quadrilaterals over time and tracks physical device/document stability
 * to trigger hands-free Auto-Capture (ideal for Galaxy Z Fold 7 Tabletop Flex Mode & Cover quick scan).
 */
class QuadStabilityTracker(
    private val autoCaptureHoldMs: Long = 850L,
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

        if (maxDrift > 0.024f || confidence < 0.58f) {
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
