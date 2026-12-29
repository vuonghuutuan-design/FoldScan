package com.foldscan.app.camera

import android.app.Activity
import android.content.IntentSender
import android.net.Uri
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.tasks.await

/**
 * Optional Google Play Services ML Kit Document Scanner helper for users who want
 * Google's dynamic ML Kit shadow/finger-removal flow alongside FoldScan's native fold-aware engine.
 */
object MlKitScannerHelper {

    suspend fun createScanIntentSender(
        activity: Activity,
        pageLimit: Int = 24,
        allowGalleryImport: Boolean = true
    ): IntentSender {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(allowGalleryImport)
            .setPageLimit(pageLimit)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()

        val scanner = GmsDocumentScanning.getClient(options)
        return scanner.getStartScanIntent(activity).await()
    }

    fun extractPageUris(result: GmsDocumentScanningResult?): List<Uri> {
        return result?.pages?.map { it.imageUri }.orEmpty()
    }
}
