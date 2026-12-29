package com.foldscan.app.core.imaging

import android.graphics.Bitmap
import com.foldscan.app.core.model.ScanFilter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-speed on-device document enhancement engine optimized for Snapdragon 8 Elite (Z Fold 7).
 * Uses coarse background illumination estimation to eliminate shadows and uneven desk lighting,
 * plus an O(W*H) integral-image adaptive threshold for crisp printable black-and-white scans.
 */
object DocumentFilterEngine {

    fun applyFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        applyFilterToPixels(pixels, w, h, filter)
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyFilterToPixels(pixels: IntArray, w: Int, h: Int, filter: ScanFilter) {
        if (w <= 0 || h <= 0 || pixels.size < w * h) return
        when (filter) {
            ScanFilter.ORIGINAL -> Unit
            ScanFilter.MAGIC_COLOR -> applyMagicColorInPlace(pixels, w, h, whiteboardBoost = false)
            ScanFilter.WHITEBOARD -> applyMagicColorInPlace(pixels, w, h, whiteboardBoost = true)
            ScanFilter.GRAYSCALE -> applyGrayscaleInPlace(pixels, w, h)
            ScanFilter.CRISP_BW -> applyAdaptiveBwInPlace(pixels, w, h)
        }
    }

    /**
     * Estimates smooth paper background luminance per block (max brightness in neighborhood)
     * and divides out shadows/color cast, producing clean white paper with rich ink.
     */
    private fun applyMagicColorInPlace(
        pixels: IntArray,
        w: Int,
        h: Int,
        whiteboardBoost: Boolean
    ) {
        val gridCols = 24
        val gridRows = 24
        val bgR = FloatArray(gridCols * gridRows)
        val bgG = FloatArray(gridCols * gridRows)
        val bgB = FloatArray(gridCols * gridRows)

        val cellW = max(1, w / gridCols)
        val cellH = max(1, h / gridRows)

        // Sample bright paper quantile (~top 85% max proxy via smoothed local maximum) per cell
        for (gy in 0 until gridRows) {
            val yStart = (gy * h) / gridRows
            val yEnd = min(h, ((gy + 1) * h) / gridRows)
            val yStep = max(1, (yEnd - yStart) / 6)
            for (gx in 0 until gridCols) {
                val xStart = (gx * w) / gridCols
                val xEnd = min(w, ((gx + 1) * w) / gridCols)
                val xStep = max(1, (xEnd - xStart) / 6)

                var maxLuma = 120
                var bestR = 220
                var bestG = 220
                var bestB = 220

                var y = yStart
                while (y < yEnd) {
                    var x = xStart
                    while (x < xEnd) {
                        val c = pixels[y * w + x]
                        val r = (c ushr 16) and 0xFF
                        val g = (c ushr 8) and 0xFF
                        val b = c and 0xFF
                        val luma = (r * 77 + g * 150 + b * 29) ushr 8
                        if (luma > maxLuma) {
                            maxLuma = luma
                            bestR = r
                            bestG = g
                            bestB = b
                        }
                        x += xStep
                    }
                    y += yStep
                }

                val idx = gy * gridCols + gx
                bgR[idx] = max(115, bestR).toFloat()
                bgG[idx] = max(115, bestG).toFloat()
                bgB[idx] = max(115, bestB).toFloat()
            }
        }

        // Smooth background grid with 3x3 box pass to suppress local ink patches
        smoothGridInPlace(bgR, gridCols, gridRows)
        smoothGridInPlace(bgG, gridCols, gridRows)
        smoothGridInPlace(bgB, gridCols, gridRows)

        val satGain = if (whiteboardBoost) 1.38f else 1.18f
        val whiteFloor = if (whiteboardBoost) 224f else 232f

        for (y in 0 until h) {
            val fy = (y.toFloat() / max(1, h - 1)) * (gridRows - 1)
            val gy0 = fy.toInt().coerceIn(0, gridRows - 1)
            val gy1 = min(gridRows - 1, gy0 + 1)
            val ty = fy - gy0

            for (x in 0 until w) {
                val fx = (x.toFloat() / max(1, w - 1)) * (gridCols - 1)
                val gx0 = fx.toInt().coerceIn(0, gridCols - 1)
                val gx1 = min(gridCols - 1, gx0 + 1)
                val tx = fx - gx0

                val i00 = gy0 * gridCols + gx0
                val i10 = gy0 * gridCols + gx1
                val i01 = gy1 * gridCols + gx0
                val i11 = gy1 * gridCols + gx1

                val estR = bilerp(bgR[i00], bgR[i10], bgR[i01], bgR[i11], tx, ty)
                val estG = bilerp(bgG[i00], bgG[i10], bgG[i01], bgG[i11], tx, ty)
                val estB = bilerp(bgB[i00], bgB[i10], bgB[i01], bgB[i11], tx, ty)

                val pos = y * w + x
                val c = pixels[pos]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                // Divide out uneven illumination & snap near-paper values cleanly to white
                var nr = (r / estR) * 255f
                var ng = (g / estG) * 255f
                var nb = (b / estB) * 255f

                // Contrast S-stretch + paper bright floor
                nr = stretchPaperTone(nr, whiteFloor)
                ng = stretchPaperTone(ng, whiteFloor)
                nb = stretchPaperTone(nb, whiteFloor)

                // Saturation boost around luminance to keep stamps/highlighters crisp
                val luma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                val outR = (luma + (nr - luma) * satGain).roundToInt().coerceIn(0, 255)
                val outG = (luma + (ng - luma) * satGain).roundToInt().coerceIn(0, 255)
                val outB = (luma + (nb - luma) * satGain).roundToInt().coerceIn(0, 255)

                pixels[pos] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyGrayscaleInPlace(pixels: IntArray, w: Int, h: Int) {
        applyMagicColorInPlace(pixels, w, h, whiteboardBoost = false)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (luma shl 16) or (luma shl 8) or luma
        }
    }

    /**
     * Fast O(W*H) integral-image local adaptive threshold for razor-sharp black-on-white documents.
     */
    private fun applyAdaptiveBwInPlace(pixels: IntArray, w: Int, h: Int) {
        // First flatten uneven shadows/lighting so dark ink regions keep strong contrast vs paper
        applyMagicColorInPlace(pixels, w, h, whiteboardBoost = false)

        val lum = IntArray(w * h)
        val integral = LongArray((w + 1) * (h + 1))

        for (y in 0 until h) {
            var rowSum = 0L
            val rowOff = y * w
            val intRow = (y + 1) * (w + 1)
            val prevIntRow = y * (w + 1)
            for (x in 0 until w) {
                val c = pixels[rowOff + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) ushr 8
                lum[rowOff + x] = luma
                rowSum += luma
                integral[intRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val radius = max(24, min(w, h) / 14)
        val stride = w + 1

        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val rowOff = y * w
            val intY1 = y1 * stride
            val intY2 = (y2 + 1) * stride

            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[intY2 + (x2 + 1)] -
                    integral[intY1 + (x2 + 1)] -
                    integral[intY2 + x1] +
                    integral[intY1 + x1]
                val localMean = (sum / area).toInt()
                val v = lum[rowOff + x]

                // Floor at 110 prevents bold headers/stamps/QR blocks from hollowing out
                val threshold = max(110f, localMean * 0.88f - 4f)
                val delta = v - threshold
                val out = when {
                    delta >= 8f -> 255
                    delta <= -8f -> 10
                    else -> ((delta + 8f) * (245f / 16f) + 10f).roundToInt().coerceIn(0, 255)
                }
                pixels[rowOff + x] = (0xFF shl 24) or (out shl 16) or (out shl 8) or out
            }
        }
    }

    private fun stretchPaperTone(v: Float, whiteFloor: Float): Float {
        if (v >= whiteFloor) return 255f
        val norm = (v / whiteFloor).coerceIn(0f, 1f)
        // Contrast curve: deepens dark ink, lifts mid-paper toward pure white
        val curved = if (norm < 0.45f) {
            norm * 0.82f
        } else {
            val t = (norm - 0.45f) / 0.55f
            0.369f + t * t * 0.0f + (1f - (1f - t) * (1f - t)) * 0.631f
        }
        return (curved * 255f).coerceIn(0f, 255f)
    }

    private fun smoothGridInPlace(grid: FloatArray, cols: Int, rows: Int) {
        val copy = grid.copyOf()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                var sum = 0f
                var cnt = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until rows) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx !in 0 until cols) continue
                        sum += copy[ny * cols + nx]
                        cnt++
                    }
                }
                grid[y * cols + x] = sum / max(1, cnt)
            }
        }
    }

    private fun bilerp(v00: Float, v10: Float, v01: Float, v11: Float, tx: Float, ty: Float): Float {
        val top = v00 + (v10 - v00) * tx
        val bottom = v01 + (v11 - v01) * tx
        return top + (bottom - top) * ty
    }
}
