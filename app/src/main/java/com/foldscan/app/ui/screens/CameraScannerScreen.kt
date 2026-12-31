package com.foldscan.app.ui.screens

import android.content.res.Configuration
import android.util.Size
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.SurfaceRequest
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.fold.FoldLayoutMode
import com.foldscan.app.core.fold.FoldPostureState
import com.foldscan.app.core.model.DetectedQuadResult
import com.foldscan.app.core.model.FocusLockState
import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.model.ScannedDocument
import com.foldscan.app.core.model.ScannedPage
import com.foldscan.app.ui.components.FilterChipRow
import com.foldscan.app.ui.components.ModeChipRow
import com.foldscan.app.ui.components.PostureBadge
import com.foldscan.app.ui.components.QuadOverlay
import com.foldscan.app.ui.components.ScannedPageThumbnailStrip
import com.foldscan.app.ui.components.ShutterButton
import com.foldscan.app.ui.components.rememberLoadedBitmap
import com.foldscan.app.ui.theme.FoldColors
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Adaptive Camera Scanner Screen built natively around Samsung Galaxy Z Fold 7 form factors:
 * 1. COVER_COMPACT (6.5" 21:9): One-handed thumb controls at bottom, full viewfinder above.
 * 2. UNFOLDED_DUAL_PANE (8.0" flat): Live CameraX left + instant processed preview/OCR/export right.
 * 3. FLEX_TABLETOP (half-opened horizontal): Unobstructed viewfinder top, ergonomic control deck bottom.
 * 4. BOOK_POSTURE (half-opened vertical): Split across physical vertical crease.
 */
@Composable
fun CameraScannerScreen(
    posture: FoldPostureState,
    hasCameraPermission: Boolean,
    surfaceRequest: SurfaceRequest?,
    torchEnabled: Boolean,
    zoomRatio: Float,
    maxZoom: Float,
    focusLockState: FocusLockState,
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    selectedFilter: ScanFilter,
    autoCaptureEnabled: Boolean,
    isProcessingCapture: Boolean,
    activeDocument: ScannedDocument?,
    selectedPage: ScannedPage?,
    onRequestPermission: () -> Unit,
    onCaptureClick: () -> Unit,
    onToggleTorch: () -> Unit,
    onCycleZoom: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    onTapToFocus: (Offset, Size) -> Unit,
    onRefocusCenter: () -> Unit,
    onSelectCaptureMode: (ScanCaptureMode) -> Unit,
    onSelectFilter: (ScanFilter) -> Unit,
    onToggleAutoCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenReview: (String) -> Unit,
    onImportGallery: () -> Unit,
    onLaunchMlKitScanner: () -> Unit,
    onSelectPage: (String) -> Unit,
    onChangePageFilter: (String, String, ScanFilter) -> Unit,
    onRotatePage: (String, ScannedPage) -> Unit,
    onEditCorners: (String) -> Unit,
    onSplitBookPair: (String, String) -> Unit,
    onCopyOcr: (String) -> Unit,
    onExportPdf: (ScannedDocument) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!hasCameraPermission) {
        CameraPermissionGate(
            posture = posture,
            onRequestPermission = onRequestPermission,
            onOpenLibrary = onOpenLibrary,
            onImportGallery = onImportGallery,
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FoldColors.DeepSlate)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        when (posture.mode) {
            FoldLayoutMode.COVER_COMPACT -> {
                CoverCompactScannerLayout(
                    posture = posture,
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
                    onCaptureClick = onCaptureClick,
                    onToggleTorch = onToggleTorch,
                    onCycleZoom = onCycleZoom,
                    onPinchZoom = onPinchZoom,
                    onTapToFocus = onTapToFocus,
                    onRefocusCenter = onRefocusCenter,
                    onSelectCaptureMode = onSelectCaptureMode,
                    onSelectFilter = onSelectFilter,
                    onToggleAutoCapture = onToggleAutoCapture,
                    onOpenLibrary = onOpenLibrary,
                    onOpenReview = onOpenReview,
                    onImportGallery = onImportGallery,
                    onLaunchMlKitScanner = onLaunchMlKitScanner
                )
            }

            FoldLayoutMode.FLEX_TABLETOP -> {
                FlexTabletopScannerLayout(
                    posture = posture,
                    surfaceRequest = surfaceRequest,
                    torchEnabled = torchEnabled,
                    zoomRatio = zoomRatio,
                    focusLockState = focusLockState,
                    detectedQuad = detectedQuad,
                    captureMode = captureMode,
                    selectedFilter = selectedFilter,
                    autoCaptureEnabled = autoCaptureEnabled,
                    isProcessingCapture = isProcessingCapture,
                    activeDocument = activeDocument,
                    selectedPage = selectedPage,
                    onCaptureClick = onCaptureClick,
                    onToggleTorch = onToggleTorch,
                    onCycleZoom = onCycleZoom,
                    onPinchZoom = onPinchZoom,
                    onTapToFocus = onTapToFocus,
                    onRefocusCenter = onRefocusCenter,
                    onSelectCaptureMode = onSelectCaptureMode,
                    onSelectFilter = onSelectFilter,
                    onToggleAutoCapture = onToggleAutoCapture,
                    onOpenLibrary = onOpenLibrary,
                    onOpenReview = onOpenReview,
                    onSelectPage = onSelectPage,
                    onImportGallery = onImportGallery,
                    onLaunchMlKitScanner = onLaunchMlKitScanner,
                    onExportPdf = onExportPdf
                )
            }

            FoldLayoutMode.UNFOLDED_DUAL_PANE,
            FoldLayoutMode.BOOK_POSTURE -> {
                DualPaneScannerLayout(
                    posture = posture,
                    surfaceRequest = surfaceRequest,
                    torchEnabled = torchEnabled,
                    zoomRatio = zoomRatio,
                    focusLockState = focusLockState,
                    detectedQuad = detectedQuad,
                    captureMode = captureMode,
                    selectedFilter = selectedFilter,
                    autoCaptureEnabled = autoCaptureEnabled,
                    isProcessingCapture = isProcessingCapture,
                    activeDocument = activeDocument,
                    selectedPage = selectedPage,
                    onCaptureClick = onCaptureClick,
                    onToggleTorch = onToggleTorch,
                    onCycleZoom = onCycleZoom,
                    onPinchZoom = onPinchZoom,
                    onTapToFocus = onTapToFocus,
                    onRefocusCenter = onRefocusCenter,
                    onSelectCaptureMode = onSelectCaptureMode,
                    onSelectFilter = onSelectFilter,
                    onToggleAutoCapture = onToggleAutoCapture,
                    onOpenLibrary = onOpenLibrary,
                    onOpenReview = onOpenReview,
                    onImportGallery = onImportGallery,
                    onLaunchMlKitScanner = onLaunchMlKitScanner,
                    onSelectPage = onSelectPage,
                    onChangePageFilter = onChangePageFilter,
                    onRotatePage = onRotatePage,
                    onEditCorners = onEditCorners,
                    onSplitBookPair = onSplitBookPair,
                    onCopyOcr = onCopyOcr,
                    onExportPdf = onExportPdf
                )
            }
        }
    }
}

@Composable
private fun CameraViewfinderStage(
    surfaceRequest: SurfaceRequest?,
    focusLockState: FocusLockState,
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    onTapToFocus: (Offset, Size) -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var stageSizePx by remember { mutableStateOf(IntSize.Zero) }
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

    val transformationInfo by produceState<SurfaceRequest.TransformationInfo?>(null, surfaceRequest) {
        val req = surfaceRequest
        if (req == null) {
            value = null
            return@produceState
        }
        val listener = SurfaceRequest.TransformationInfoListener { info -> value = info }
        req.setTransformationInfoListener(Runnable::run, listener)
        try {
            awaitCancellation()
        } finally {
            req.clearTransformationInfoListener()
        }
    }

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1650)
            focusTapOffset = null
        }
    }

    // Automatic center-of-ID-card AF lock so Z Fold 7 focuses on the card rather than desk background
    var lastAutoAfTimeMs by remember { mutableLongStateOf(0L) }
    var lastAutoAfCenter by remember { mutableStateOf<NormalizedPoint?>(null) }
    LaunchedEffect(captureMode, detectedQuad.quad, detectedQuad.confidence, surfaceRequest, stageSizePx) {
        val req = surfaceRequest ?: return@LaunchedEffect
        val quad = detectedQuad.quad ?: return@LaunchedEffect
        if (captureMode != ScanCaptureMode.ID_CARD || detectedQuad.confidence < 0.54f) return@LaunchedEffect
        if (stageSizePx.width <= 0 || stageSizePx.height <= 0) return@LaunchedEffect
        if (focusLockState == FocusLockState.FOCUSING) return@LaunchedEffect

        val center = quad.center()
        val now = System.currentTimeMillis()
        val movedEnough = lastAutoAfCenter?.let { prev ->
            hypot(prev.x - center.x, prev.y - center.y) > 0.12f
        } ?: true

        if (movedEnough && (now - lastAutoAfTimeMs) >= 1800L) {
            lastAutoAfTimeMs = now
            lastAutoAfCenter = center
            val uiOffset = Offset(center.x * stageSizePx.width, center.y * stageSizePx.height)
            focusTapOffset = uiOffset
            val surfaceCoords = with(coordinateTransformer) { uiOffset.transform() }
            onTapToFocus(surfaceCoords, req.resolution)
        }
    }

    // Use TransformationInfo rotationDegrees & cropRect so Fold 7 unfolded (2184x1968) never stretches!
    val uprightAspect = remember(surfaceRequest, transformationInfo, configuration) {
        val info = transformationInfo
        val res = surfaceRequest?.resolution
        val cropW = info?.cropRect?.width()?.takeIf { it > 0 } ?: res?.width ?: 4
        val cropH = info?.cropRect?.height()?.takeIf { it > 0 } ?: res?.height ?: 3
        val rotated = if (info != null) {
            info.rotationDegrees == 90 || info.rotationDegrees == 270
        } else {
            configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        }
        if (rotated) {
            cropH.toFloat() / max(1, cropW).toFloat()
        } else {
            cropW.toFloat() / max(1, cropH).toFloat()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF05080E)),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .aspectRatio(uprightAspect)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .onSizeChanged { stageSizePx = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2) {
                                val zoomChange = event.calculateZoom()
                                if (abs(zoomChange - 1f) > 0.01f) {
                                    onPinchZoom(zoomChange)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val req = surfaceRequest
            if (req != null) {
                CameraXViewfinder(
                    surfaceRequest = req,
                    coordinateTransformer = coordinateTransformer,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(req, coordinateTransformer) {
                            detectTapGestures { tapCoords ->
                                focusTapOffset = tapCoords
                                val surfaceCoords = with(coordinateTransformer) {
                                    tapCoords.transform()
                                }
                                onTapToFocus(surfaceCoords, req.resolution)
                            }
                        }
                )
            }
            QuadOverlay(
                detectedQuad = detectedQuad,
                captureMode = captureMode,
                tapFocusOffset = focusTapOffset,
                focusLockState = focusLockState,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CoverCompactScannerLayout(
    posture: FoldPostureState,
    surfaceRequest: SurfaceRequest?,
    torchEnabled: Boolean,
    zoomRatio: Float,
    maxZoom: Float,
    focusLockState: FocusLockState,
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    selectedFilter: ScanFilter,
    autoCaptureEnabled: Boolean,
    isProcessingCapture: Boolean,
    activeDocument: ScannedDocument?,
    onCaptureClick: () -> Unit,
    onToggleTorch: () -> Unit,
    onCycleZoom: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    onTapToFocus: (Offset, Size) -> Unit,
    onRefocusCenter: () -> Unit,
    onSelectCaptureMode: (ScanCaptureMode) -> Unit,
    onSelectFilter: (ScanFilter) -> Unit,
    onToggleAutoCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenReview: (String) -> Unit,
    onImportGallery: () -> Unit,
    onLaunchMlKitScanner: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Top minimal utility bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onOpenLibrary,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = FoldColors.SurfaceElevated
                    ),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = stringResource(R.string.action_library), modifier = Modifier.size(18.dp))
                }
                PostureBadge(mode = posture.mode)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onRefocusCenter, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = stringResource(R.string.action_refocus),
                        tint = if (focusLockState == FocusLockState.FOCUSED) FoldColors.EmeraldLock else FoldColors.CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = FoldColors.SurfaceElevated,
                    modifier = Modifier.clickable(onClick = onCycleZoom)
                ) {
                    Text(
                        text = "${String.format("%.1f", zoomRatio)}x",
                        color = FoldColors.CyanAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                IconButton(onClick = onToggleTorch, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = null,
                        tint = if (torchEnabled) FoldColors.AmberReady else FoldColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onLaunchMlKitScanner, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(R.string.action_mlkit_scan),
                        tint = FoldColors.CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Upper Viewfinder
        CameraViewfinderStage(
            surfaceRequest = surfaceRequest,
            focusLockState = focusLockState,
            detectedQuad = detectedQuad,
            captureMode = captureMode,
            onTapToFocus = onTapToFocus,
            onPinchZoom = onPinchZoom,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        )

        // Bottom One-Handed Thumb Zone (tailored for 6.5" 21:9 cover display)
        Surface(
            color = FoldColors.SurfaceDark,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeChipRow(selected = captureMode, onSelect = onSelectCaptureMode)
                FilterChipRow(selected = selectedFilter, onSelect = onSelectFilter)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalIconButton(
                                onClick = onImportGallery,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = FoldColors.SurfaceElevated
                                ),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                            FilledTonalIconButton(
                                onClick = onToggleAutoCapture,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (autoCaptureEnabled) Color(0xFF064E3B) else FoldColors.SurfaceElevated
                                ),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = if (autoCaptureEnabled) FoldColors.EmeraldLock else FoldColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = if (autoCaptureEnabled) stringResource(R.string.auto_capture_on) else stringResource(R.string.auto_capture_off),
                            color = FoldColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    ShutterButton(
                        isBusy = isProcessingCapture,
                        autoCaptureEnabled = autoCaptureEnabled,
                        stabilityProgress = detectedQuad.stabilityProgress,
                        size = 70.dp,
                        onClick = onCaptureClick
                    )

                    BatchPreviewPill(
                        activeDocument = activeDocument,
                        onClick = { activeDocument?.let { onOpenReview(it.id) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun FlexTabletopScannerLayout(
    posture: FoldPostureState,
    surfaceRequest: SurfaceRequest?,
    torchEnabled: Boolean,
    zoomRatio: Float,
    focusLockState: FocusLockState,
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    selectedFilter: ScanFilter,
    autoCaptureEnabled: Boolean,
    isProcessingCapture: Boolean,
    activeDocument: ScannedDocument?,
    selectedPage: ScannedPage?,
    onCaptureClick: () -> Unit,
    onToggleTorch: () -> Unit,
    onCycleZoom: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    onTapToFocus: (Offset, Size) -> Unit,
    onRefocusCenter: () -> Unit,
    onSelectCaptureMode: (ScanCaptureMode) -> Unit,
    onSelectFilter: (ScanFilter) -> Unit,
    onToggleAutoCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenReview: (String) -> Unit,
    onSelectPage: (String) -> Unit,
    onImportGallery: () -> Unit,
    onLaunchMlKitScanner: () -> Unit,
    onExportPdf: (ScannedDocument) -> Unit
) {
    val topWeight = posture.topPaneFraction.coerceIn(0.38f, 0.62f)
    val bottomWeight = 1f - topWeight

    Column(modifier = Modifier.fillMaxSize()) {
        // TOP HALF (Above Fold Hinge): Pure Viewfinder
        Box(
            modifier = Modifier
                .weight(topWeight)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            CameraViewfinderStage(
                surfaceRequest = surfaceRequest,
                focusLockState = focusLockState,
                detectedQuad = detectedQuad,
                captureMode = captureMode,
                onTapToFocus = onTapToFocus,
                onPinchZoom = onPinchZoom,
                modifier = Modifier.fillMaxSize()
            )
            PostureBadge(
                mode = posture.mode,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )
            if (activeDocument != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = FoldColors.CobaltPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clickable { onOpenReview(activeDocument.id) }
                ) {
                    Text(
                        text = stringResource(R.string.action_review_batch, activeDocument.pages.size),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Physical Hinge Clearance Zone (no controls ever placed across the fold)
        Spacer(modifier = Modifier.height(posture.hingeGapDp.dp))

        // BOTTOM HALF (Below Hinge — Tabletop Control Deck)
        Surface(
            color = FoldColors.SurfaceDark,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier
                .weight(bottomWeight)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = onOpenLibrary) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        }
                        FilledTonalIconButton(onClick = onRefocusCenter) {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = stringResource(R.string.action_refocus),
                                tint = if (focusLockState == FocusLockState.FOCUSED) FoldColors.EmeraldLock else FoldColors.CyanAccent
                            )
                        }
                        FilledTonalIconButton(onClick = onToggleTorch) {
                            Icon(
                                if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = null,
                                tint = if (torchEnabled) FoldColors.AmberReady else FoldColors.TextSecondary
                            )
                        }
                        OutlinedButton(onClick = onCycleZoom) {
                            Text("${String.format("%.1f", zoomRatio)}x")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImportGallery) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_import_gallery), fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onLaunchMlKitScanner) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ML Kit", fontSize = 12.sp)
                        }
                    }
                }

                ModeChipRow(selected = captureMode, onSelect = onSelectCaptureMode)
                FilterChipRow(selected = selectedFilter, onSelect = onSelectFilter)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (autoCaptureEnabled) Color(0xFF064E3B) else FoldColors.SurfaceElevated,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onToggleAutoCapture)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = if (autoCaptureEnabled) FoldColors.EmeraldLock else FoldColors.TextSecondary
                            )
                            Text(
                                text = if (autoCaptureEnabled) stringResource(R.string.auto_capture_on)
                                else stringResource(R.string.auto_capture_off),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    ShutterButton(
                        isBusy = isProcessingCapture,
                        autoCaptureEnabled = autoCaptureEnabled,
                        stabilityProgress = detectedQuad.stabilityProgress,
                        size = 76.dp,
                        onClick = onCaptureClick
                    )

                    Spacer(Modifier.width(14.dp))

                    if (activeDocument != null) {
                        Button(
                            onClick = { onExportPdf(activeDocument) },
                            colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_export_pdf), fontSize = 12.sp)
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                if (activeDocument != null && activeDocument.pages.isNotEmpty()) {
                    ScannedPageThumbnailStrip(
                        pages = activeDocument.pages,
                        selectedPageId = selectedPage?.id,
                        onSelectPage = onSelectPage
                    )
                }
            }
        }
    }
}

@Composable
private fun DualPaneScannerLayout(
    posture: FoldPostureState,
    surfaceRequest: SurfaceRequest?,
    torchEnabled: Boolean,
    zoomRatio: Float,
    focusLockState: FocusLockState,
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    selectedFilter: ScanFilter,
    autoCaptureEnabled: Boolean,
    isProcessingCapture: Boolean,
    activeDocument: ScannedDocument?,
    selectedPage: ScannedPage?,
    onCaptureClick: () -> Unit,
    onToggleTorch: () -> Unit,
    onCycleZoom: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    onTapToFocus: (Offset, Size) -> Unit,
    onRefocusCenter: () -> Unit,
    onSelectCaptureMode: (ScanCaptureMode) -> Unit,
    onSelectFilter: (ScanFilter) -> Unit,
    onToggleAutoCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenReview: (String) -> Unit,
    onImportGallery: () -> Unit,
    onLaunchMlKitScanner: () -> Unit,
    onSelectPage: (String) -> Unit,
    onChangePageFilter: (String, String, ScanFilter) -> Unit,
    onRotatePage: (String, ScannedPage) -> Unit,
    onEditCorners: (String) -> Unit,
    onSplitBookPair: (String, String) -> Unit,
    onCopyOcr: (String) -> Unit,
    onExportPdf: (ScannedDocument) -> Unit
) {
    val leftWeight = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) {
        posture.leftPaneFraction
    } else {
        0.52f
    }
    val rightWeight = 1f - leftWeight
    val gapDp = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) posture.hingeGapDp.dp else 10.dp

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // LEFT PANE: Live CameraX Scanner + Controls
        Column(
            modifier = Modifier
                .weight(leftWeight)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(FoldColors.SurfaceDark)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenLibrary,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    PostureBadge(mode = posture.mode)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onRefocusCenter, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.CenterFocusStrong,
                            contentDescription = stringResource(R.string.action_refocus),
                            tint = if (focusLockState == FocusLockState.FOCUSED) FoldColors.EmeraldLock else FoldColors.CyanAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = FoldColors.SurfaceElevated,
                        modifier = Modifier.clickable(onClick = onCycleZoom)
                    ) {
                        Text(
                            text = "${String.format("%.1f", zoomRatio)}x",
                            color = FoldColors.CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(onClick = onToggleTorch, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = null,
                            tint = if (torchEnabled) FoldColors.AmberReady else FoldColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            CameraViewfinderStage(
                surfaceRequest = surfaceRequest,
                focusLockState = focusLockState,
                detectedQuad = detectedQuad,
                captureMode = captureMode,
                onTapToFocus = onTapToFocus,
                onPinchZoom = onPinchZoom,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            ModeChipRow(selected = captureMode, onSelect = onSelectCaptureMode)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        onClick = onToggleAutoCapture,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (autoCaptureEnabled) Color(0xFF064E3B) else FoldColors.SurfaceElevated
                        )
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (autoCaptureEnabled) FoldColors.EmeraldLock else FoldColors.TextSecondary
                        )
                    }
                    FilledTonalIconButton(onClick = onImportGallery) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    }
                    FilledTonalIconButton(onClick = onLaunchMlKitScanner) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = FoldColors.CyanAccent)
                    }
                }

                ShutterButton(
                    isBusy = isProcessingCapture,
                    autoCaptureEnabled = autoCaptureEnabled,
                    stabilityProgress = detectedQuad.stabilityProgress,
                    size = 66.dp,
                    onClick = onCaptureClick
                )

                FilterChipRow(
                    selected = selectedFilter,
                    onSelect = onSelectFilter,
                    modifier = Modifier.width(120.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(gapDp))

        // RIGHT PANE: Instant Live Crop & Enhancement Workbench (8.0" Unfolded Z Fold 7 Signature!)
        Surface(
            modifier = Modifier
                .weight(rightWeight)
                .fillMaxHeight(),
            shape = RoundedCornerShape(18.dp),
            color = FoldColors.SurfaceDark,
            border = androidx.compose.foundation.BorderStroke(1.dp, FoldColors.BorderSubtle)
        ) {
            if (activeDocument == null || selectedPage == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = FoldColors.CyanAccent,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.live_preview_empty_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.live_preview_empty_desc),
                        color = FoldColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    OutlinedButton(onClick = onOpenLibrary) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_library))
                    }
                }
            } else {
                val previewBmp = rememberLoadedBitmap(
                    filePath = selectedPage.processedImagePath,
                    reloadKey = "${selectedPage.filter}_${selectedPage.rotationDegrees}_${selectedPage.corners.hashCode()}",
                    maxDimensionPx = 1500
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeDocument.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.pages_count, activeDocument.pages.size),
                                color = FoldColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { onOpenReview(activeDocument.id) }) {
                                Text(stringResource(R.string.action_review_batch, activeDocument.pages.size))
                            }
                            Button(
                                onClick = { onExportPdf(activeDocument) },
                                colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary)
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF", fontSize = 12.sp)
                            }
                        }
                    }

                    // Live Processed Image Preview
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF060A10)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBmp != null) {
                            val img = remember(previewBmp) { previewBmp.asImageBitmap() }
                            Image(
                                bitmap = img,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Instant Filter Switcher on Right Pane
                    FilterChipRow(
                        selected = selectedPage.filter,
                        onSelect = { newFilter ->
                            onChangePageFilter(activeDocument.id, selectedPage.id, newFilter)
                        }
                    )

                    // Quick Edit & OCR Toolbar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onEditCorners(selectedPage.id) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_edit_corners), fontSize = 11.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onRotatePage(activeDocument.id, selectedPage) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("90°", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { onSplitBookPair(activeDocument.id, selectedPage.id) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("2P", fontSize = 11.sp)
                        }
                    }

                    if (selectedPage.ocrText.isNotBlank()) {
                        Surface(
                            color = FoldColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onCopyOcr(selectedPage.ocrText) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = selectedPage.ocrText.replace("\n", " "),
                                    color = FoldColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy_ocr),
                                    tint = FoldColors.CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    ScannedPageThumbnailStrip(
                        pages = activeDocument.pages,
                        selectedPageId = selectedPage.id,
                        onSelectPage = onSelectPage
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchPreviewPill(
    activeDocument: ScannedDocument?,
    onClick: () -> Unit
) {
    val lastPage = activeDocument?.pages?.lastOrNull()
    val bmp = rememberLoadedBitmap(lastPage?.processedImagePath, maxDimensionPx = 220)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(enabled = activeDocument != null, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(FoldColors.SurfaceElevated)
                .border(
                    width = 1.5.dp,
                    color = if (activeDocument != null) FoldColors.CyanAccent else FoldColors.BorderSubtle,
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                val img = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = FoldColors.TextMuted)
            }
            if (activeDocument != null && activeDocument.pages.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = FoldColors.CobaltPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                ) {
                    Text(
                        text = "${activeDocument.pages.size}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Text(
            text = if (activeDocument != null) stringResource(R.string.action_done) else "",
            color = FoldColors.CyanAccent,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun CameraPermissionGate(
    posture: FoldPostureState,
    onRequestPermission: () -> Unit,
    onOpenLibrary: () -> Unit,
    onImportGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FoldColors.DeepSlate)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PostureBadge(mode = posture.mode)
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.camera_permission_title),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.camera_permission_desc),
            color = FoldColors.TextSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary)
        ) {
            Text(stringResource(R.string.camera_permission_grant))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onImportGallery) {
                Text(stringResource(R.string.action_import_gallery))
            }
            OutlinedButton(onClick = onOpenLibrary) {
                Text(stringResource(R.string.action_library))
            }
        }
    }
}
