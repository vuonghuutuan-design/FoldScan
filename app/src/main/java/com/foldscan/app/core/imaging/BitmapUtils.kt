package com.foldscan.app.core.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

object BitmapUtils {

    fun decodeSampledBitmapFromFile(
        path: String,
        maxDimensionPx: Int = 2600
    ): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDimensionPx)
        opts.inJustDecodeBounds = false
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888

        val raw = BitmapFactory.decodeFile(path, opts) ?: return null
        val exifRot = readExifRotation(path)
        return if (exifRot != 0) {
            val rotated = DocumentPerspectiveProcessor.rotateBitmap(raw, exifRot)
            if (rotated !== raw) raw.recycle()
            rotated
        } else {
            raw
        }
    }

    fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 2600
    ): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimensionPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val exifRot = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                exifOrientationToDegrees(ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                ))
            } ?: 0
        } catch (_: Exception) {
            0
        }

        return if (exifRot != 0) {
            val rotated = DocumentPerspectiveProcessor.rotateBitmap(raw, exifRot)
            if (rotated !== raw) raw.recycle()
            rotated
        } else {
            raw
        }
    }

    fun detectQuadOrNullFromBitmap(
        bitmap: Bitmap,
        captureMode: com.foldscan.app.core.model.ScanCaptureMode = com.foldscan.app.core.model.ScanCaptureMode.DOCUMENT
    ): com.foldscan.app.core.model.QuadPoints? {
        val maxSide = 256f
        val scale = min(1f, maxSide / max(bitmap.width, bitmap.height).toFloat())
        val sw = max(48, (bitmap.width * scale).toInt())
        val sh = max(48, (bitmap.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val pixels = IntArray(sw * sh)
        scaled.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (scaled !== bitmap) scaled.recycle()

        val luma = ByteArray(sw * sh)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((r * 77 + g * 150 + b * 29) ushr 8).toByte()
        }
        return DocumentEdgeDetector.detectDocumentQuad(luma, sw, sh, captureMode = captureMode)?.first
    }

    fun detectQuadFromBitmap(
        bitmap: Bitmap,
        captureMode: com.foldscan.app.core.model.ScanCaptureMode = com.foldscan.app.core.model.ScanCaptureMode.DOCUMENT
    ): com.foldscan.app.core.model.QuadPoints {
        val detected = detectQuadOrNullFromBitmap(bitmap, captureMode)
        if (detected != null) return detected
        return if (captureMode == com.foldscan.app.core.model.ScanCaptureMode.ID_CARD) {
            val aspect = bitmap.width.toFloat() / max(1, bitmap.height).toFloat()
            com.foldscan.app.core.model.QuadPoints.idCardGuide(aspect)
        } else {
            com.foldscan.app.core.model.QuadPoints.FULL_FRAME
        }
    }

    fun saveJpeg(bitmap: Bitmap, file: File, quality: Int = 92) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
        }
    }

    fun rotateAndScaleBitmap(
        source: Bitmap,
        rotationDegrees: Int,
        maxDimensionPx: Int = 2600
    ): Bitmap {
        val w = source.width
        val h = source.height
        val scale = min(1f, maxDimensionPx.toFloat() / max(w, h).toFloat())
        val matrix = Matrix().apply {
            if (scale < 0.999f) postScale(scale, scale)
            val norm = ((rotationDegrees % 360) + 360) % 360
            if (norm != 0) postRotate(norm.toFloat())
        }
        return Bitmap.createBitmap(source, 0, 0, w, h, matrix, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxActual = max(width, height)
        while ((maxActual / inSampleSize) > maxDim * 1.4f) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun readExifRotation(path: String): Int {
        return try {
            val exif = ExifInterface(path)
            exifOrientationToDegrees(
                exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            )
        } catch (_: Exception) {
            0
        }
    }

    private fun exifOrientationToDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
