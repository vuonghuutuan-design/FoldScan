package com.foldscan.app.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.foldscan.app.R
import com.foldscan.app.core.export.ExportedPdfResult
import com.foldscan.app.core.export.PdfExporter
import com.foldscan.app.core.imaging.BitmapUtils
import com.foldscan.app.core.model.DetectedQuadResult
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.model.ScannedDocument
import com.foldscan.app.core.model.ScannedPage
import com.foldscan.app.data.DocumentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppScreen {
    LIBRARY,
    CAMERA,
    REVIEW
}

sealed interface UiEvent {
    data class ShowMessage(@StringRes val messageRes: Int, val arg: String? = null) : UiEvent
    data class SharePdf(val result: ExportedPdfResult) : UiEvent
    data class ShareImages(val document: ScannedDocument) : UiEvent
}

class FoldScanViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DocumentRepository(application.applicationContext)

    val documents: StateFlow<List<ScannedDocument>> = repository.documents

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredDocuments: StateFlow<List<ScannedDocument>> = combine(documents, searchQuery) { docs, q ->
        val query = q.trim().lowercase()
        if (query.isEmpty()) docs
        else docs.filter { doc ->
            doc.title.lowercase().contains(query) ||
                doc.combinedOcrText.lowercase().contains(query)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentScreen = MutableStateFlow(AppScreen.CAMERA)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _activeDocumentId = MutableStateFlow<String?>(null)
    val activeDocumentId: StateFlow<String?> = _activeDocumentId.asStateFlow()

    private val _selectedPageId = MutableStateFlow<String?>(null)
    val selectedPageId: StateFlow<String?> = _selectedPageId.asStateFlow()

    val activeDocument: StateFlow<ScannedDocument?> = combine(documents, activeDocumentId) { docs, id ->
        if (id == null) docs.firstOrNull() else docs.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val selectedPage: StateFlow<ScannedPage?> = combine(activeDocument, selectedPageId) { doc, pageId ->
        val pages = doc?.pages.orEmpty()
        if (pages.isEmpty()) null
        else pages.firstOrNull { it.id == pageId } ?: pages.lastOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _captureMode = MutableStateFlow(ScanCaptureMode.DOCUMENT)
    val captureMode: StateFlow<ScanCaptureMode> = _captureMode.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ScanFilter.MAGIC_COLOR)
    val selectedFilter: StateFlow<ScanFilter> = _selectedFilter.asStateFlow()

    private val _autoCaptureEnabled = MutableStateFlow(true)
    val autoCaptureEnabled: StateFlow<Boolean> = _autoCaptureEnabled.asStateFlow()

    private val _detectedQuad = MutableStateFlow(
        DetectedQuadResult(quad = null, confidence = 0f, stabilityProgress = 0f, shouldAutoCapture = false)
    )
    val detectedQuad: StateFlow<DetectedQuadResult> = _detectedQuad.asStateFlow()

    private val _isProcessingCapture = MutableStateFlow(false)
    val isProcessingCapture: StateFlow<Boolean> = _isProcessingCapture.asStateFlow()

    private val _isOcrRunning = MutableStateFlow(false)
    val isOcrRunning: StateFlow<Boolean> = _isOcrRunning.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _editingCornersPageId = MutableStateFlow<String?>(null)
    val editingCornersPageId: StateFlow<String?> = _editingCornersPageId.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.loadLibrary()
            // Start directly on Camera for instant scanning, or Library if docs exist on re-entry
            if (repository.documents.value.isNotEmpty()) {
                _activeDocumentId.value = repository.documents.value.first().id
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _editingCornersPageId.value = null
        _currentScreen.value = screen
    }

    fun startNewScanSession(mode: ScanCaptureMode = ScanCaptureMode.DOCUMENT) {
        _activeDocumentId.value = null
        _selectedPageId.value = null
        _captureMode.value = mode
        _editingCornersPageId.value = null
        _currentScreen.value = AppScreen.CAMERA
    }

    fun continueScanningInDocument(docId: String) {
        _activeDocumentId.value = docId
        _editingCornersPageId.value = null
        _currentScreen.value = AppScreen.CAMERA
    }

    fun openDocumentReview(docId: String) {
        _activeDocumentId.value = docId
        val doc = documents.value.firstOrNull { it.id == docId }
        _selectedPageId.value = doc?.pages?.firstOrNull()?.id
        _editingCornersPageId.value = null
        _currentScreen.value = AppScreen.REVIEW
    }

    fun selectDocumentInLibrary(docId: String) {
        _activeDocumentId.value = docId
        val doc = documents.value.firstOrNull { it.id == docId }
        _selectedPageId.value = doc?.pages?.firstOrNull()?.id
    }

    fun selectPage(pageId: String) {
        _selectedPageId.value = pageId
        _editingCornersPageId.value = null
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCaptureMode(mode: ScanCaptureMode) {
        _captureMode.value = mode
    }

    fun setDefaultFilter(filter: ScanFilter) {
        _selectedFilter.value = filter
    }

    fun toggleAutoCapture() {
        _autoCaptureEnabled.value = !_autoCaptureEnabled.value
    }

    fun updateDetectedQuad(result: DetectedQuadResult) {
        _detectedQuad.value = result
    }

    fun handleCapturedBitmap(rawBitmap: Bitmap) {
        if (_isProcessingCapture.value) {
            rawBitmap.recycle()
            return
        }
        _isProcessingCapture.value = true
        val liveQuad = _detectedQuad.value.takeIf { it.confidence >= 0.52f }?.quad?.takeIf { it.isValid() }
        val filter = _selectedFilter.value
        val mode = _captureMode.value
        val targetDocId = _activeDocumentId.value
        val splitTwoPages = mode == ScanCaptureMode.BOOK_TWO_PAGE

        viewModelScope.launch {
            try {
                val corners = liveQuad ?: kotlinx.coroutines.withContext(Dispatchers.Default) {
                    BitmapUtils.detectQuadFromBitmap(rawBitmap, mode)
                }
                val (doc, createdPages) = repository.addCapturedFrame(
                    targetDocId = targetDocId,
                    rawBitmap = rawBitmap,
                    corners = corners,
                    filter = filter,
                    captureMode = mode,
                    splitTwoPages = splitTwoPages
                )
                _activeDocumentId.value = doc.id
                _selectedPageId.value = createdPages.lastOrNull()?.id
                if (splitTwoPages) {
                    _events.tryEmit(UiEvent.ShowMessage(R.string.book_split_success))
                }
                // Run silent on-device OCR in background so search & copy are ready immediately
                createdPages.forEach { page ->
                    launch(Dispatchers.IO) {
                        repository.runOcrOnPage(doc.id, page.id)
                    }
                }
            } finally {
                rawBitmap.recycle()
                _isProcessingCapture.value = false
            }
        }
    }

    fun importGalleryUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        _isProcessingCapture.value = true
        val filter = _selectedFilter.value
        val mode = _captureMode.value
        val targetDocId = if (_currentScreen.value == AppScreen.LIBRARY) null else _activeDocumentId.value

        viewModelScope.launch {
            var currentDocId = targetDocId
            try {
                uris.forEach { uri ->
                    val bmp = BitmapUtils.decodeSampledBitmapFromUri(context, uri, 2400) ?: return@forEach
                    val quad = BitmapUtils.detectQuadFromBitmap(bmp)
                    val (doc, pages) = repository.addCapturedFrame(
                        targetDocId = currentDocId,
                        rawBitmap = bmp,
                        corners = quad,
                        filter = filter,
                        captureMode = mode,
                        splitTwoPages = mode == ScanCaptureMode.BOOK_TWO_PAGE
                    )
                    bmp.recycle()
                    currentDocId = doc.id
                    _activeDocumentId.value = doc.id
                    _selectedPageId.value = pages.lastOrNull()?.id
                    pages.forEach { page ->
                        launch(Dispatchers.IO) { repository.runOcrOnPage(doc.id, page.id) }
                    }
                }
                if (currentDocId != null) {
                    _currentScreen.value = AppScreen.REVIEW
                }
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun importMlKitPages(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        _isProcessingCapture.value = true
        viewModelScope.launch {
            var currentDocId: String? = null
            try {
                uris.forEach { uri ->
                    val bmp = BitmapUtils.decodeSampledBitmapFromUri(context, uri, 2400) ?: return@forEach
                    val (doc, page) = repository.importPreCroppedImage(
                        targetDocId = currentDocId,
                        bitmap = bmp,
                        filter = ScanFilter.ORIGINAL
                    )
                    bmp.recycle()
                    currentDocId = doc.id
                    _activeDocumentId.value = doc.id
                    _selectedPageId.value = page.id
                    launch(Dispatchers.IO) { repository.runOcrOnPage(doc.id, page.id) }
                }
                if (currentDocId != null) {
                    _currentScreen.value = AppScreen.REVIEW
                }
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun changePageFilter(docId: String, pageId: String, filter: ScanFilter) {
        viewModelScope.launch {
            _isProcessingCapture.value = true
            try {
                repository.reprocessPage(docId, pageId, newFilter = filter)
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun applyFilterToAll(docId: String, filter: ScanFilter) {
        viewModelScope.launch {
            _isProcessingCapture.value = true
            try {
                repository.applyFilterToAllPages(docId, filter)
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun rotatePage(docId: String, page: ScannedPage) {
        viewModelScope.launch {
            _isProcessingCapture.value = true
            try {
                repository.reprocessPage(
                    docId = docId,
                    pageId = page.id,
                    newRotationDegrees = (page.rotationDegrees + 90) % 360
                )
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun startEditingCorners(pageId: String?) {
        _editingCornersPageId.value = pageId
    }

    fun applyEditedCorners(docId: String, pageId: String, corners: QuadPoints) {
        _editingCornersPageId.value = null
        viewModelScope.launch {
            _isProcessingCapture.value = true
            try {
                repository.reprocessPage(docId, pageId, newCorners = corners)
                launch(Dispatchers.IO) { repository.runOcrOnPage(docId, pageId) }
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun splitPageIntoBookPair(docId: String, pageId: String) {
        viewModelScope.launch {
            _isProcessingCapture.value = true
            try {
                val ok = repository.splitPageIntoBookPair(docId, pageId)
                if (ok) {
                    val updated = documents.value.firstOrNull { it.id == docId }
                    _selectedPageId.value = updated?.pages?.firstOrNull()?.id
                    _events.tryEmit(UiEvent.ShowMessage(R.string.book_split_success))
                }
            } finally {
                _isProcessingCapture.value = false
            }
        }
    }

    fun runOcr(docId: String, pageId: String) {
        if (_isOcrRunning.value) return
        _isOcrRunning.value = true
        viewModelScope.launch {
            try {
                repository.runOcrOnPage(docId, pageId)
            } finally {
                _isOcrRunning.value = false
            }
        }
    }

    fun movePage(docId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.movePage(docId, fromIndex, toIndex)
        }
    }

    fun deletePage(docId: String, pageId: String) {
        viewModelScope.launch {
            repository.deletePage(docId, pageId)
            val remaining = documents.value.firstOrNull { it.id == docId }
            if (remaining == null) {
                _activeDocumentId.value = documents.value.firstOrNull()?.id
                _selectedPageId.value = null
                if (_currentScreen.value == AppScreen.REVIEW) {
                    _currentScreen.value = AppScreen.LIBRARY
                }
            } else {
                _selectedPageId.value = remaining.pages.lastOrNull()?.id
            }
        }
    }

    fun renameDocument(docId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameDocument(docId, newTitle)
        }
    }

    fun deleteDocument(docId: String) {
        viewModelScope.launch {
            repository.deleteDocument(docId)
            if (_activeDocumentId.value == docId) {
                _activeDocumentId.value = documents.value.firstOrNull()?.id
                _selectedPageId.value = null
                if (_currentScreen.value == AppScreen.REVIEW) {
                    _currentScreen.value = AppScreen.LIBRARY
                }
            }
        }
    }

    fun exportPdf(
        context: Context,
        document: ScannedDocument,
        quality: PdfExportQuality,
        shareAfter: Boolean
    ) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            try {
                val res = PdfExporter.exportDocumentToPdf(
                    context = context,
                    document = document,
                    quality = quality,
                    saveToDownloads = true
                )
                if (shareAfter) {
                    _events.tryEmit(UiEvent.SharePdf(res))
                } else {
                    _events.tryEmit(UiEvent.ShowMessage(R.string.pdf_saved_toast, res.fileName))
                }
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun exportJpegs(context: Context, document: ScannedDocument) {
        if (_isExporting.value) return
        _isExporting.value = true
        viewModelScope.launch {
            try {
                val count = PdfExporter.exportPagesAsJpegsToGallery(context, document)
                _events.tryEmit(UiEvent.ShowMessage(R.string.jpeg_saved_toast, count.toString()))
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun shareImages(document: ScannedDocument) {
        _events.tryEmit(UiEvent.ShareImages(document))
    }
}
