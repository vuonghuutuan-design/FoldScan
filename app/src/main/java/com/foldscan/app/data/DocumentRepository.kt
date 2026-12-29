package com.foldscan.app.data

import android.content.Context
import android.graphics.Bitmap
import com.foldscan.app.core.imaging.BitmapUtils
import com.foldscan.app.core.imaging.DocumentFilterEngine
import com.foldscan.app.core.imaging.DocumentPerspectiveProcessor
import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.model.ScannedDocument
import com.foldscan.app.core.model.ScannedPage
import com.foldscan.app.core.ocr.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Offline persistent store for scanned documents, raw non-destructive frames,
 * processed images, and extracted OCR text.
 */
class DocumentRepository(private val context: Context) {

    private val rootDir: File = File(context.filesDir, "scans").apply { mkdirs() }
    private val indexFile: File = File(rootDir, "library.json")
    private val mutex = Mutex()

    private val _documents = MutableStateFlow<List<ScannedDocument>>(emptyList())
    val documents: StateFlow<List<ScannedDocument>> = _documents.asStateFlow()

    suspend fun loadLibrary() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _documents.value = readIndexFromDisk()
        }
    }

    suspend fun addCapturedFrame(
        targetDocId: String?,
        rawBitmap: Bitmap,
        corners: QuadPoints,
        filter: ScanFilter,
        captureMode: ScanCaptureMode,
        splitTwoPages: Boolean
    ): Pair<ScannedDocument, List<ScannedPage>> = withContext(Dispatchers.IO) {
        val docId = targetDocId ?: UUID.randomUUID().toString()
        val docDir = File(rootDir, docId).apply { mkdirs() }

        val warped = DocumentPerspectiveProcessor.warpPerspective(
            source = rawBitmap,
            corners = corners,
            maxOutputSidePx = 2400,
            rotationDegrees = 0
        )

        val createdPages = mutableListOf<ScannedPage>()
        if (splitTwoPages) {
            val (leftBmp, rightBmp) = DocumentPerspectiveProcessor.splitBookSpread(warped)
            warped.recycle()

            listOf(leftBmp, rightBmp).forEach { halfBmp ->
                val pageId = UUID.randomUUID().toString()
                val rawFile = File(docDir, "raw_$pageId.jpg")
                val procFile = File(docDir, "proc_$pageId.jpg")
                BitmapUtils.saveJpeg(halfBmp, rawFile, quality = 94)

                val filtered = DocumentFilterEngine.applyFilter(halfBmp, filter)
                BitmapUtils.saveJpeg(filtered, procFile, quality = 90)

                if (filtered !== halfBmp) filtered.recycle()
                halfBmp.recycle()

                createdPages.add(
                    ScannedPage(
                        id = pageId,
                        rawImagePath = rawFile.absolutePath,
                        processedImagePath = procFile.absolutePath,
                        corners = QuadPoints.FULL_FRAME,
                        filter = filter
                    )
                )
            }
        } else {
            val pageId = UUID.randomUUID().toString()
            val rawFile = File(docDir, "raw_$pageId.jpg")
            val procFile = File(docDir, "proc_$pageId.jpg")

            BitmapUtils.saveJpeg(rawBitmap, rawFile, quality = 94)
            val filtered = DocumentFilterEngine.applyFilter(warped, filter)
            BitmapUtils.saveJpeg(filtered, procFile, quality = 90)

            if (filtered !== warped) filtered.recycle()
            warped.recycle()

            createdPages.add(
                ScannedPage(
                    id = pageId,
                    rawImagePath = rawFile.absolutePath,
                    processedImagePath = procFile.absolutePath,
                    corners = corners,
                    filter = filter
                )
            )
        }

        val updatedDoc = mutex.withLock {
            val list = _documents.value.toMutableList()
            val existingIdx = list.indexOfFirst { it.id == docId }
            val doc = if (existingIdx >= 0) {
                val old = list[existingIdx]
                val merged = old.copy(
                    pages = old.pages + createdPages,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                list[existingIdx] = merged
                merged
            } else {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val defaultTitle = "Scan_$timestamp"
                val fresh = ScannedDocument(
                    id = docId,
                    title = defaultTitle,
                    pages = createdPages,
                    captureMode = captureMode
                )
                list.add(0, fresh)
                fresh
            }
            writeIndexToDisk(list)
            _documents.value = list
            doc
        }

        updatedDoc to createdPages
    }

    suspend fun importPreCroppedImage(
        targetDocId: String?,
        bitmap: Bitmap,
        filter: ScanFilter = ScanFilter.ORIGINAL
    ): Pair<ScannedDocument, ScannedPage> = withContext(Dispatchers.IO) {
        val docId = targetDocId ?: UUID.randomUUID().toString()
        val docDir = File(rootDir, docId).apply { mkdirs() }
        val pageId = UUID.randomUUID().toString()
        val rawFile = File(docDir, "raw_$pageId.jpg")
        val procFile = File(docDir, "proc_$pageId.jpg")

        BitmapUtils.saveJpeg(bitmap, rawFile, quality = 94)
        val filtered = DocumentFilterEngine.applyFilter(bitmap, filter)
        BitmapUtils.saveJpeg(filtered, procFile, quality = 90)
        if (filtered !== bitmap) filtered.recycle()

        val page = ScannedPage(
            id = pageId,
            rawImagePath = rawFile.absolutePath,
            processedImagePath = procFile.absolutePath,
            corners = QuadPoints.FULL_FRAME,
            filter = filter
        )

        val updatedDoc = mutex.withLock {
            val list = _documents.value.toMutableList()
            val idx = list.indexOfFirst { it.id == docId }
            val doc = if (idx >= 0) {
                val merged = list[idx].copy(
                    pages = list[idx].pages + page,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                list[idx] = merged
                merged
            } else {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fresh = ScannedDocument(
                    id = docId,
                    title = "Scan_$timestamp",
                    pages = listOf(page)
                )
                list.add(0, fresh)
                fresh
            }
            writeIndexToDisk(list)
            _documents.value = list
            doc
        }

        updatedDoc to page
    }

    suspend fun reprocessPage(
        docId: String,
        pageId: String,
        newCorners: QuadPoints? = null,
        newFilter: ScanFilter? = null,
        newRotationDegrees: Int? = null
    ): ScannedPage? = withContext(Dispatchers.IO) {
        val currentPage = _documents.value
            .firstOrNull { it.id == docId }
            ?.pages
            ?.firstOrNull { it.id == pageId }
            ?: return@withContext null

        val corners = newCorners ?: currentPage.corners
        val filter = newFilter ?: currentPage.filter
        val rotation = newRotationDegrees ?: currentPage.rotationDegrees

        val rawBmp = BitmapUtils.decodeSampledBitmapFromFile(currentPage.rawImagePath, 2400)
            ?: return@withContext null
        val warped = DocumentPerspectiveProcessor.warpPerspective(
            source = rawBmp,
            corners = corners,
            maxOutputSidePx = 2400,
            rotationDegrees = rotation
        )
        rawBmp.recycle()

        val filtered = DocumentFilterEngine.applyFilter(warped, filter)
        if (filtered !== warped) warped.recycle()

        val procFile = File(currentPage.processedImagePath)
        BitmapUtils.saveJpeg(filtered, procFile, quality = 90)
        filtered.recycle()

        val updatedPage = currentPage.copy(
            corners = corners,
            filter = filter,
            rotationDegrees = ((rotation % 360) + 360) % 360
        )

        mutex.withLock {
            val list = _documents.value.map { doc ->
                if (doc.id != docId) doc
                else doc.copy(
                    pages = doc.pages.map { if (it.id == pageId) updatedPage else it },
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
        updatedPage
    }

    suspend fun applyFilterToAllPages(docId: String, filter: ScanFilter) = withContext(Dispatchers.IO) {
        val doc = _documents.value.firstOrNull { it.id == docId } ?: return@withContext
        doc.pages.forEach { page ->
            reprocessPage(docId, page.id, newFilter = filter)
        }
    }

    suspend fun splitPageIntoBookPair(docId: String, pageId: String): Boolean = withContext(Dispatchers.IO) {
        val doc = _documents.value.firstOrNull { it.id == docId } ?: return@withContext false
        val pageIdx = doc.pages.indexOfFirst { it.id == pageId }
        if (pageIdx < 0) return@withContext false
        val target = doc.pages[pageIdx]
        val bmp = BitmapUtils.decodeSampledBitmapFromFile(target.processedImagePath, 2400)
            ?: return@withContext false

        val (leftBmp, rightBmp) = DocumentPerspectiveProcessor.splitBookSpread(bmp)
        bmp.recycle()

        val docDir = File(rootDir, docId).apply { mkdirs() }
        val newPages = listOf(leftBmp, rightBmp).map { half ->
            val newId = UUID.randomUUID().toString()
            val rawFile = File(docDir, "raw_$newId.jpg")
            val procFile = File(docDir, "proc_$newId.jpg")
            BitmapUtils.saveJpeg(half, rawFile, quality = 94)
            BitmapUtils.saveJpeg(half, procFile, quality = 90)
            half.recycle()
            ScannedPage(
                id = newId,
                rawImagePath = rawFile.absolutePath,
                processedImagePath = procFile.absolutePath,
                corners = QuadPoints.FULL_FRAME,
                filter = target.filter
            )
        }

        mutex.withLock {
            val list = _documents.value.map { d ->
                if (d.id != docId) d
                else {
                    val updated = d.pages.toMutableList()
                    updated.removeAt(pageIdx)
                    updated.addAll(pageIdx, newPages)
                    d.copy(pages = updated, updatedAtEpochMs = System.currentTimeMillis())
                }
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
        File(target.rawImagePath).delete()
        File(target.processedImagePath).delete()
        true
    }

    suspend fun runOcrOnPage(docId: String, pageId: String): String = withContext(Dispatchers.IO) {
        val doc = _documents.value.firstOrNull { it.id == docId } ?: return@withContext ""
        val page = doc.pages.firstOrNull { it.id == pageId } ?: return@withContext ""
        val bmp = BitmapUtils.decodeSampledBitmapFromFile(page.processedImagePath, 2000)
            ?: return@withContext ""
        val text = runCatching { OcrEngine.recognizeText(bmp) }.getOrDefault("")
        bmp.recycle()

        mutex.withLock {
            val list = _documents.value.map { d ->
                if (d.id != docId) d
                else {
                    val newPages = d.pages.map { p ->
                        if (p.id == pageId) p.copy(ocrText = text) else p
                    }
                    // Auto-suggest nicer title if still default Scan_YYYYMMDD_HHmmss
                    val suggested = if (d.title.startsWith("Scan_")) {
                        OcrEngine.suggestTitleFromOcr(text)
                    } else null
                    d.copy(
                        title = suggested ?: d.title,
                        pages = newPages,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                }
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
        text
    }

    suspend fun renameDocument(docId: String, newTitle: String) = withContext(Dispatchers.IO) {
        val trimmed = newTitle.trim()
        if (trimmed.isBlank()) return@withContext
        mutex.withLock {
            val list = _documents.value.map { d ->
                if (d.id == docId) d.copy(title = trimmed, updatedAtEpochMs = System.currentTimeMillis())
                else d
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
    }

    suspend fun movePage(docId: String, fromIdx: Int, toIdx: Int) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = _documents.value.map { d ->
                if (d.id != docId) d
                else {
                    if (fromIdx !in d.pages.indices || toIdx !in d.pages.indices) d
                    else {
                        val mutable = d.pages.toMutableList()
                        val item = mutable.removeAt(fromIdx)
                        mutable.add(toIdx, item)
                        d.copy(pages = mutable, updatedAtEpochMs = System.currentTimeMillis())
                    }
                }
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
    }

    suspend fun deletePage(docId: String, pageId: String) = withContext(Dispatchers.IO) {
        var pageToDelete: ScannedPage? = null
        mutex.withLock {
            val list = _documents.value.mapNotNull { d ->
                if (d.id != docId) d
                else {
                    pageToDelete = d.pages.firstOrNull { it.id == pageId }
                    val remaining = d.pages.filterNot { it.id == pageId }
                    if (remaining.isEmpty()) {
                        File(rootDir, docId).deleteRecursively()
                        null
                    } else {
                        d.copy(pages = remaining, updatedAtEpochMs = System.currentTimeMillis())
                    }
                }
            }
            writeIndexToDisk(list)
            _documents.value = list
        }
        pageToDelete?.let {
            File(it.rawImagePath).delete()
            File(it.processedImagePath).delete()
        }
    }

    suspend fun deleteDocument(docId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = _documents.value.filterNot { it.id == docId }
            writeIndexToDisk(list)
            _documents.value = list
        }
        File(rootDir, docId).deleteRecursively()
    }

    private fun readIndexFromDisk(): List<ScannedDocument> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    parseDocument(arr.getJSONObject(i))?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexToDisk(docs: List<ScannedDocument>) {
        val arr = JSONArray()
        docs.forEach { arr.put(serializeDocument(it)) }
        indexFile.writeText(arr.toString())
    }

    private fun serializeDocument(doc: ScannedDocument): JSONObject {
        val pagesArr = JSONArray()
        doc.pages.forEach { p ->
            pagesArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("rawImagePath", p.rawImagePath)
                    put("processedImagePath", p.processedImagePath)
                    put("filter", p.filter.name)
                    put("rotationDegrees", p.rotationDegrees)
                    put("ocrText", p.ocrText)
                    put("createdAtEpochMs", p.createdAtEpochMs)
                    put("corners", serializeQuad(p.corners))
                }
            )
        }
        return JSONObject().apply {
            put("id", doc.id)
            put("title", doc.title)
            put("createdAtEpochMs", doc.createdAtEpochMs)
            put("updatedAtEpochMs", doc.updatedAtEpochMs)
            put("captureMode", doc.captureMode.name)
            put("pages", pagesArr)
        }
    }

    private fun parseDocument(obj: JSONObject): ScannedDocument? {
        val pagesArr = obj.optJSONArray("pages") ?: return null
        val pages = buildList {
            for (i in 0 until pagesArr.length()) {
                val pObj = pagesArr.optJSONObject(i) ?: continue
                val procPath = pObj.optString("processedImagePath")
                if (!File(procPath).exists()) continue
                add(
                    ScannedPage(
                        id = pObj.optString("id"),
                        rawImagePath = pObj.optString("rawImagePath"),
                        processedImagePath = procPath,
                        corners = parseQuad(pObj.optJSONObject("corners")) ?: QuadPoints.FULL_FRAME,
                        filter = runCatching {
                            ScanFilter.valueOf(pObj.optString("filter"))
                        }.getOrDefault(ScanFilter.MAGIC_COLOR),
                        rotationDegrees = pObj.optInt("rotationDegrees", 0),
                        ocrText = pObj.optString("ocrText", ""),
                        createdAtEpochMs = pObj.optLong("createdAtEpochMs", 0L)
                    )
                )
            }
        }
        if (pages.isEmpty()) return null
        return ScannedDocument(
            id = obj.optString("id"),
            title = obj.optString("title", "Document"),
            pages = pages,
            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
            updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L),
            captureMode = runCatching {
                ScanCaptureMode.valueOf(obj.optString("captureMode"))
            }.getOrDefault(ScanCaptureMode.DOCUMENT)
        )
    }

    private fun serializeQuad(q: QuadPoints): JSONObject = JSONObject().apply {
        put("tlx", q.topLeft.x.toDouble())
        put("tly", q.topLeft.y.toDouble())
        put("trx", q.topRight.x.toDouble())
        put("try", q.topRight.y.toDouble())
        put("brx", q.bottomRight.x.toDouble())
        put("bry", q.bottomRight.y.toDouble())
        put("blx", q.bottomLeft.x.toDouble())
        put("bly", q.bottomLeft.y.toDouble())
    }

    private fun parseQuad(obj: JSONObject?): QuadPoints? {
        if (obj == null) return null
        return QuadPoints(
            topLeft = NormalizedPoint(obj.optDouble("tlx", 0.06).toFloat(), obj.optDouble("tly", 0.08).toFloat()),
            topRight = NormalizedPoint(obj.optDouble("trx", 0.94).toFloat(), obj.optDouble("try", 0.08).toFloat()),
            bottomRight = NormalizedPoint(obj.optDouble("brx", 0.94).toFloat(), obj.optDouble("bry", 0.92).toFloat()),
            bottomLeft = NormalizedPoint(obj.optDouble("blx", 0.06).toFloat(), obj.optDouble("bly", 0.92).toFloat())
        )
    }
}
