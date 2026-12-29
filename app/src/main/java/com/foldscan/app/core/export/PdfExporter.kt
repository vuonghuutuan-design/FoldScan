package com.foldscan.app.core.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.foldscan.app.core.imaging.BitmapUtils
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.core.model.ScannedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ExportedPdfResult(
    val fileName: String,
    val cacheUri: Uri,
    val savedToDownloads: Boolean
)

object PdfExporter {

    suspend fun exportDocumentToPdf(
        context: Context,
        document: ScannedDocument,
        quality: PdfExportQuality = PdfExportQuality.BALANCED,
        saveToDownloads: Boolean = true
    ): ExportedPdfResult = withContext(Dispatchers.IO) {
        val safeTitle = sanitizeFileName(document.title).ifBlank { "FoldScan_Document" }
        val fileName = "$safeTitle.pdf"

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val pdfFile = File(exportDir, fileName)

        val pdfDoc = PdfDocument()
        try {
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val hiddenTextPaint = Paint().apply {
                color = Color.argb(2, 0, 0, 0)
                textSize = 10f
            }

            document.pages.forEachIndexed { idx, page ->
                val bmp = BitmapUtils.decodeSampledBitmapFromFile(
                    page.processedImagePath,
                    maxDimensionPx = quality.maxDimensionPx
                ) ?: return@forEachIndexed

                // Standard A4-anchored page point dimensions (72pt/inch), adapting orientation to scan
                val isLandscape = bmp.width > bmp.height
                val baseLongSidePt = 842
                val aspect = bmp.width.toFloat() / max(1, bmp.height).toFloat()
                val (pageW, pageH) = if (isLandscape) {
                    val h = (baseLongSidePt / max(0.4f, aspect)).roundToInt().coerceIn(360, 1200)
                    baseLongSidePt to h
                } else {
                    val w = (baseLongSidePt * min(1.5f, aspect)).roundToInt().coerceIn(360, 1200)
                    w to baseLongSidePt
                }

                // Recompress slightly when COMPACT/BALANCED is requested to keep file size super nimble
                val drawBmp = if (quality != PdfExportQuality.HIGH) {
                    recompressForPdf(bmp, quality.maxDimensionPx, quality.jpegQuality)
                } else {
                    bmp
                }

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val pdfPage = pdfDoc.startPage(pageInfo)
                val canvas = pdfPage.canvas
                canvas.drawColor(Color.WHITE)

                // Embed subtle OCR text behind page image for basic searchable text extraction
                if (page.ocrText.isNotBlank()) {
                    var yPos = 24f
                    page.ocrText.lineSequence().take(48).forEach { line ->
                        if (yPos < pageH - 16f) {
                            canvas.drawText(line.take(120), 16f, yPos, hiddenTextPaint)
                            yPos += 14f
                        }
                    }
                }

                canvas.drawBitmap(
                    drawBmp,
                    Rect(0, 0, drawBmp.width, drawBmp.height),
                    Rect(0, 0, pageW, pageH),
                    bitmapPaint
                )

                pdfDoc.finishPage(pdfPage)
                if (drawBmp !== bmp) drawBmp.recycle()
                bmp.recycle()
            }

            FileOutputStream(pdfFile).use { out ->
                pdfDoc.writeTo(out)
            }
        } finally {
            pdfDoc.close()
        }

        val savedPublic = if (saveToDownloads) {
            copyPdfToDownloads(context, pdfFile, fileName)
        } else {
            false
        }

        val cacheUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )

        ExportedPdfResult(
            fileName = fileName,
            cacheUri = cacheUri,
            savedToDownloads = savedPublic
        )
    }

    suspend fun exportPagesAsJpegsToGallery(
        context: Context,
        document: ScannedDocument
    ): Int = withContext(Dispatchers.IO) {
        val safeTitle = sanitizeFileName(document.title).ifBlank { "FoldScan" }
        var exportedCount = 0

        document.pages.forEachIndexed { index, page ->
            val srcFile = File(page.processedImagePath)
            if (!srcFile.exists()) return@forEachIndexed

            val displayName = "${safeTitle}_p${index + 1}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/FoldScan"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@forEachIndexed

            runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(srcFile).use { input ->
                        input.copyTo(out)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                exportedCount++
            }.onFailure {
                resolver.delete(uri, null, null)
            }
        }
        exportedCount
    }

    fun buildSharePdfIntent(context: Context, uri: Uri, title: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, title)
    }

    fun buildShareImagesIntent(context: Context, document: ScannedDocument): Intent? {
        val uris = ArrayList<Uri>()
        document.pages.forEach { page ->
            val file = File(page.processedImagePath)
            if (file.exists()) {
                uris.add(
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                )
            }
        }
        if (uris.isEmpty()) return null
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/jpeg"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(intent, document.title)
    }

    private fun copyPdfToDownloads(context: Context, pdfFile: File, fileName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/FoldScan")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(pdfFile).use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        }.getOrElse {
            resolver.delete(uri, null, null)
            false
        }
    }

    private fun recompressForPdf(bmp: Bitmap, maxDim: Int, quality: Int): Bitmap {
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        val bytes = baos.toByteArray()
        val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        return decoded ?: bmp
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_')
            .take(64)
    }
}
