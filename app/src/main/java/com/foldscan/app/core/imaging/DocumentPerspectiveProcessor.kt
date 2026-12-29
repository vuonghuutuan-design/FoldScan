package com.foldscan.app.core.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.foldscan.app.core.model.QuadPoints
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fast hardware-friendly projective perspective dewarp & 2-page book spread splitter.
 */
object DocumentPerspectiveProcessor {

    data class SplitBounds(val x: Int, val y: Int, val width: Int, val height: Int)

    fun computeTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        corners: QuadPoints,
        maxOutputSidePx: Int = 2400
    ): Pair<Int, Int> {
        val sw = srcWidth.toFloat()
        val sh = srcHeight.toFloat()

        val tlx = corners.topLeft.x * sw
        val tly = corners.topLeft.y * sh
        val trx = corners.topRight.x * sw
        val try_ = corners.topRight.y * sh
        val brx = corners.bottomRight.x * sw
        val bry = corners.bottomRight.y * sh
        val blx = corners.bottomLeft.x * sw
        val bly = corners.bottomLeft.y * sh

        val topW = hypot(trx - tlx, try_ - tly)
        val bottomW = hypot(brx - blx, bry - bly)
        val leftH = hypot(blx - tlx, bly - tly)
        val rightH = hypot(brx - trx, bry - try_)

        val rawOutW = max(topW, bottomW).coerceAtLeast(64f)
        val rawOutH = max(leftH, rightH).coerceAtLeast(64f)

        val scale = min(1f, maxOutputSidePx.toFloat() / max(rawOutW, rawOutH))
        val outW = max(64, (rawOutW * scale).roundToInt())
        val outH = max(64, (rawOutH * scale).roundToInt())
        return outW to outH
    }

    fun computeBookSplitRegions(
        width: Int,
        height: Int,
        gutterTrimFraction: Float = 0.016f
    ): Pair<SplitBounds, SplitBounds> {
        val horizontalSplit = width >= (height * 0.85f)
        return if (horizontalSplit) {
            val halfW = width / 2
            val trimPx = (width * gutterTrimFraction).roundToInt().coerceIn(0, max(0, halfW / 10))
            val leftW = max(32, halfW - trimPx)
            val rightStart = min(width - 32, halfW + trimPx)
            val rightW = max(32, width - rightStart)
            SplitBounds(0, 0, leftW, height) to SplitBounds(rightStart, 0, rightW, height)
        } else {
            val halfH = height / 2
            val trimPx = (height * gutterTrimFraction).roundToInt().coerceIn(0, max(0, halfH / 10))
            val topH = max(32, halfH - trimPx)
            val bottomStart = min(height - 32, halfH + trimPx)
            val bottomH = max(32, height - bottomStart)
            SplitBounds(0, 0, width, topH) to SplitBounds(0, bottomStart, width, bottomH)
        }
    }

    /**
     * Warps the quadrilateral defined by [corners] (normalized 0f..1f) into a clean rectangular
     * document Bitmap preserving true physical aspect ratio.
     */
    fun warpPerspective(
        source: Bitmap,
        corners: QuadPoints,
        maxOutputSidePx: Int = 2400,
        rotationDegrees: Int = 0
    ): Bitmap {
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()
        val (outW, outH) = computeTargetDimensions(source.width, source.height, corners, maxOutputSidePx)

        val srcPoly = floatArrayOf(
            corners.topLeft.x * sw, corners.topLeft.y * sh,
            corners.topRight.x * sw, corners.topRight.y * sh,
            corners.bottomRight.x * sw, corners.bottomRight.y * sh,
            corners.bottomLeft.x * sw, corners.bottomLeft.y * sh
        )
        val dstPoly = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val mapped = matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)

        val warped = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (mapped) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            val fallbackRect = android.graphics.Rect(0, 0, source.width, source.height)
            val dstRect = android.graphics.Rect(0, 0, outW, outH)
            canvas.drawBitmap(source, fallbackRect, dstRect, paint)
        }

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRot == 0) return warped

        val rotMatrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
        val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, rotMatrix, true)
        if (rotated !== warped) warped.recycle()
        return rotated
    }

    /**
     * Splits a captured 2-page open book spread into Left & Right individual pages,
     * trimming a small gutter strip along the spine shadow.
     */
    fun splitBookSpread(
        spread: Bitmap,
        gutterTrimFraction: Float = 0.016f
    ): Pair<Bitmap, Bitmap> {
        val (first, second) = computeBookSplitRegions(spread.width, spread.height, gutterTrimFraction)
        val page1 = Bitmap.createBitmap(spread, first.x, first.y, first.width, first.height)
        val page2 = Bitmap.createBitmap(spread, second.x, second.y, second.width, second.height)
        return page1 to page2
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
