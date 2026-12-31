package com.foldscan.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldscan.app.camera.CameraXController
import com.foldscan.app.camera.MlKitScannerHelper
import com.foldscan.app.core.export.PdfExporter
import com.foldscan.app.core.fold.rememberFoldPostureState
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.ui.AppScreen
import com.foldscan.app.ui.FoldScanViewModel
import com.foldscan.app.ui.UiEvent
import com.foldscan.app.ui.components.CornerEditorOverlay
import com.foldscan.app.ui.components.rememberLoadedBitmap
import com.foldscan.app.ui.screens.CameraScannerScreen
import com.foldscan.app.ui.screens.DocumentReviewScreen
import com.foldscan.app.ui.screens.LibraryScreen
import com.foldscan.app.ui.theme.FoldColors
import com.foldscan.app.ui.theme.FoldScanTheme
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: FoldScanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FoldScanTheme {
                FoldScanAppRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun FoldScanAppRoot(viewModel: FoldScanViewModel) {
    val context = LocalContext.current
    val activity = remember(context) { context as? ComponentActivity }
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val posture = rememberFoldPostureState()

    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val documents by viewModel.filteredDocuments.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeDocument by viewModel.activeDocument.collectAsStateWithLifecycle()
    val selectedPage by viewModel.selectedPage.collectAsStateWithLifecycle()
    val captureMode by viewModel.captureMode.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val autoCaptureEnabled by viewModel.autoCaptureEnabled.collectAsStateWithLifecycle()
    val detectedQuad by viewModel.detectedQuad.collectAsStateWithLifecycle()
    val isProcessingCapture by viewModel.isProcessingCapture.collectAsStateWithLifecycle()
    val isOcrRunning by viewModel.isOcrRunning.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val editingCornersPageId by viewModel.editingCornersPageId.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 24)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryUris(context, uris)
        }
    }

    val mlKitLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val uris = MlKitScannerHelper.extractPageUris(scanResult)
            if (uris.isNotEmpty()) {
                viewModel.importMlKitPages(context, uris)
            }
        }
    }

    val cameraController = remember(context) {
        CameraXController(
            context = context.applicationContext,
            onQuadDetected = { quad ->
                viewModel.updateDetectedQuad(quad)
            }
        )
    }

    DisposableEffect(cameraController) {
        onDispose { cameraController.release() }
    }

    val surfaceRequest by cameraController.surfaceRequest.collectAsStateWithLifecycle()
    val torchEnabled by cameraController.torchEnabled.collectAsStateWithLifecycle()
    val zoomRatio by cameraController.zoomRatio.collectAsStateWithLifecycle()
    val maxZoom by cameraController.maxZoom.collectAsStateWithLifecycle()
    val focusLockState by cameraController.focusLockState.collectAsStateWithLifecycle()

    var previousCaptureMode by remember { mutableStateOf<com.foldscan.app.core.model.ScanCaptureMode?>(null) }
    LaunchedEffect(captureMode) {
        cameraController.setCaptureMode(captureMode, previousCaptureMode)
        previousCaptureMode = captureMode
    }

    // Bind / re-update CameraX gracefully when Camera screen is active & permission granted
    LaunchedEffect(hasCameraPermission, currentScreen) {
        cameraController.analyzer.isPaused = (currentScreen != AppScreen.CAMERA)
        if (hasCameraPermission && currentScreen == AppScreen.CAMERA) {
            val displayRotation = view.display?.rotation ?: Surface.ROTATION_0
            runCatching {
                cameraController.bindToLifecycle(lifecycleOwner, displayRotation)
            }
        }
    }

    // Keep CameraX targetRotation synchronized across Z Fold 7 unfold/rotation transitions
    LaunchedEffect(configuration, posture.mode) {
        val rot = view.display?.rotation ?: Surface.ROTATION_0
        cameraController.updateTargetRotation(rot)
    }

    // Sync auto-capture preference & pause analyzer while processing or editing corners
    LaunchedEffect(autoCaptureEnabled, isProcessingCapture, editingCornersPageId, currentScreen) {
        cameraController.analyzer.autoCaptureEnabled = autoCaptureEnabled
        cameraController.analyzer.isPaused =
            currentScreen != AppScreen.CAMERA || isProcessingCapture || editingCornersPageId != null
    }

    // Auto-capture trigger when stability ring reaches 100%
    LaunchedEffect(detectedQuad.shouldAutoCapture) {
        if (detectedQuad.shouldAutoCapture &&
            currentScreen == AppScreen.CAMERA &&
            hasCameraPermission &&
            !isProcessingCapture &&
            editingCornersPageId == null
        ) {
            cameraController.captureDocumentPhoto(
                onCaptured = { bmp -> viewModel.handleCapturedBitmap(bmp) },
                onError = {}
            )
        }
    }

    // Handle snackbars & Android ShareSheet intents
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    val msg = if (event.arg != null) {
                        context.getString(event.messageRes, event.arg)
                    } else {
                        context.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(msg)
                }
                is UiEvent.SharePdf -> {
                    val intent = PdfExporter.buildSharePdfIntent(
                        context = context,
                        uri = event.result.cacheUri,
                        title = event.result.fileName
                    )
                    context.startActivity(intent)
                }
                is UiEvent.ShareImages -> {
                    val intent = PdfExporter.buildShareImagesIntent(context, event.document)
                    if (intent != null) context.startActivity(intent)
                }
            }
        }
    }

    val copyOcrToClipboard: (String) -> Unit = { text ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("OCR Text", text))
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.ocr_copied))
        }
    }

    val launchGalleryImport: () -> Unit = {
        galleryPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchMlKitScan: () -> Unit = {
        val hostActivity = activity
        if (hostActivity != null) {
            scope.launch {
                runCatching {
                    val intentSender = MlKitScannerHelper.createScanIntentSender(hostActivity)
                    mlKitLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                }.onFailure {
                    snackbarHostState.showSnackbar(context.getString(R.string.mlkit_unavailable))
                }
            }
        }
    }

    BackHandler(enabled = currentScreen != AppScreen.LIBRARY || editingCornersPageId != null) {
        if (editingCornersPageId != null) {
            viewModel.startEditingCorners(null)
        } else {
            when (currentScreen) {
                AppScreen.REVIEW -> viewModel.navigateTo(AppScreen.LIBRARY)
                AppScreen.CAMERA -> viewModel.navigateTo(AppScreen.LIBRARY)
                AppScreen.LIBRARY -> Unit
            }
        }
    }

    Scaffold(
        containerColor = FoldColors.DeepSlate,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FoldColors.DeepSlate)
                .padding(innerPadding)
        ) {
            // Optional corner editor launched directly from Dual-Pane right workbench while in CAMERA
            val editingFromCameraPage = if (currentScreen == AppScreen.CAMERA && editingCornersPageId != null) {
                activeDocument?.pages?.firstOrNull { it.id == editingCornersPageId }
            } else null

            if (editingFromCameraPage != null && activeDocument != null) {
                val rawBmp = rememberLoadedBitmap(
                    filePath = editingFromCameraPage.rawImagePath,
                    reloadKey = editingFromCameraPage.id,
                    maxDimensionPx = 2000
                )
                if (rawBmp != null) {
                    CornerEditorOverlay(
                        rawBitmap = rawBmp,
                        initialCorners = editingFromCameraPage.corners,
                        onApply = { newQuad ->
                            viewModel.applyEditedCorners(activeDocument!!.id, editingFromCameraPage.id, newQuad)
                        },
                        onCancel = { viewModel.startEditingCorners(null) }
                    )
                }
            } else {
                when (currentScreen) {
                    AppScreen.CAMERA -> {
                        CameraScannerScreen(
                            posture = posture,
                            hasCameraPermission = hasCameraPermission,
                            surfaceRequest = surfaceRequest,
                            torchEnabled = torchEnabled,
                            zoomRatio = zoomRatio,
                            maxZoom = maxZoom,
                            focusLockState = focusLockState,
                            detectedQuad = detectedQuad,
                            captureMode = captureMode,
                            selectedFilter = selectedFilter,
                            autoCaptureEnabled = autoCaptureEnabled,
                            isProcessingCapture = isProcessingCapture,
                            activeDocument = activeDocument,
                            selectedPage = selectedPage,
                            onRequestPermission = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onCaptureClick = {
                                cameraController.captureDocumentPhoto(
                                    onCaptured = { bmp -> viewModel.handleCapturedBitmap(bmp) },
                                    onError = {}
                                )
                            },
                            onToggleTorch = { cameraController.toggleTorch() },
                            onCycleZoom = {
                                val next = when {
                                    zoomRatio < 1.5f -> 1.8f
                                    zoomRatio < 2.5f && maxZoom >= 3f -> 3f
                                    else -> 1f
                                }
                                cameraController.setZoomRatio(next)
                            },
                            onPinchZoom = { zoomDelta ->
                                cameraController.setZoomRatio(zoomRatio * zoomDelta)
                            },
                            onTapToFocus = { surfaceOffset, resolution ->
                                cameraController.focusAtSurfacePoint(surfaceOffset, resolution)
                            },
                            onRefocusCenter = {
                                cameraController.focusAtCenter()
                            },
                            onSelectCaptureMode = viewModel::setCaptureMode,
                            onSelectFilter = viewModel::setDefaultFilter,
                            onToggleAutoCapture = viewModel::toggleAutoCapture,
                            onOpenLibrary = { viewModel.navigateTo(AppScreen.LIBRARY) },
                            onOpenReview = { docId -> viewModel.openDocumentReview(docId) },
                            onImportGallery = launchGalleryImport,
                            onLaunchMlKitScanner = launchMlKitScan,
                            onSelectPage = viewModel::selectPage,
                            onChangePageFilter = viewModel::changePageFilter,
                            onRotatePage = viewModel::rotatePage,
                            onEditCorners = { pageId -> viewModel.startEditingCorners(pageId) },
                            onSplitBookPair = viewModel::splitPageIntoBookPair,
                            onCopyOcr = copyOcrToClipboard,
                            onExportPdf = { doc ->
                                viewModel.exportPdf(context, doc, PdfExportQuality.BALANCED, false)
                            }
                        )
                    }

                    AppScreen.REVIEW -> {
                        val doc = activeDocument
                        val page = selectedPage
                        if (doc != null && page != null) {
                            DocumentReviewScreen(
                                posture = posture,
                                document = doc,
                                selectedPage = page,
                                editingCornersPageId = editingCornersPageId,
                                isProcessing = isProcessingCapture,
                                isOcrRunning = isOcrRunning,
                                isExporting = isExporting,
                                onBack = { viewModel.navigateTo(AppScreen.LIBRARY) },
                                onAddMorePages = { viewModel.continueScanningInDocument(doc.id) },
                                onSelectPage = viewModel::selectPage,
                                onChangePageFilter = viewModel::changePageFilter,
                                onApplyFilterToAll = viewModel::applyFilterToAll,
                                onRotatePage = viewModel::rotatePage,
                                onStartEditCorners = viewModel::startEditingCorners,
                                onApplyCorners = viewModel::applyEditedCorners,
                                onSplitBookPair = viewModel::splitPageIntoBookPair,
                                onMovePage = viewModel::movePage,
                                onDeletePage = viewModel::deletePage,
                                onRenameDocument = viewModel::renameDocument,
                                onRunOcr = viewModel::runOcr,
                                onCopyOcr = copyOcrToClipboard,
                                onExportPdf = { targetDoc, quality, share ->
                                    viewModel.exportPdf(context, targetDoc, quality, share)
                                },
                                onExportJpegs = { targetDoc ->
                                    viewModel.exportJpegs(context, targetDoc)
                                },
                                onShareJpegs = viewModel::shareImages
                            )
                        } else {
                            LaunchedEffect(Unit) {
                                viewModel.navigateTo(AppScreen.LIBRARY)
                            }
                        }
                    }

                    AppScreen.LIBRARY -> {
                        LibraryScreen(
                            posture = posture,
                            documents = documents,
                            selectedDocument = activeDocument,
                            searchQuery = searchQuery,
                            onSearchChange = viewModel::setSearchQuery,
                            onStartScan = { mode -> viewModel.startNewScanSession(mode) },
                            onLaunchMlKit = launchMlKitScan,
                            onImportGallery = launchGalleryImport,
                            onSelectDocument = viewModel::selectDocumentInLibrary,
                            onOpenDocumentEditor = viewModel::openDocumentReview,
                            onContinueScanning = viewModel::continueScanningInDocument,
                            onDeleteDocument = viewModel::deleteDocument,
                            onExportPdf = { doc, quality, share ->
                                viewModel.exportPdf(context, doc, quality, share)
                            },
                            onCopyOcr = copyOcrToClipboard
                        )
                    }
                }
            }
        }
    }
}
