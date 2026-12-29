package com.foldscan.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.fold.FoldLayoutMode
import com.foldscan.app.core.fold.FoldPostureState
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.model.ScannedDocument
import com.foldscan.app.core.model.ScannedPage
import com.foldscan.app.ui.components.BeforeAfterCompareView
import com.foldscan.app.ui.components.CornerEditorOverlay
import com.foldscan.app.ui.components.ExportDocumentBottomSheet
import com.foldscan.app.ui.components.FilterChipRow
import com.foldscan.app.ui.components.PostureBadge
import com.foldscan.app.ui.components.ScannedPageThumbnailStrip
import com.foldscan.app.ui.components.rememberLoadedBitmap
import com.foldscan.app.ui.theme.FoldColors

@Composable
fun DocumentReviewScreen(
    posture: FoldPostureState,
    document: ScannedDocument,
    selectedPage: ScannedPage,
    editingCornersPageId: String?,
    isProcessing: Boolean,
    isOcrRunning: Boolean,
    isExporting: Boolean,
    onBack: () -> Unit,
    onAddMorePages: () -> Unit,
    onSelectPage: (String) -> Unit,
    onChangePageFilter: (String, String, ScanFilter) -> Unit,
    onApplyFilterToAll: (String, ScanFilter) -> Unit,
    onRotatePage: (String, ScannedPage) -> Unit,
    onStartEditCorners: (String?) -> Unit,
    onApplyCorners: (String, String, QuadPoints) -> Unit,
    onSplitBookPair: (String, String) -> Unit,
    onMovePage: (String, Int, Int) -> Unit,
    onDeletePage: (String, String) -> Unit,
    onRenameDocument: (String, String) -> Unit,
    onRunOcr: (String, String) -> Unit,
    onCopyOcr: (String) -> Unit,
    onExportPdf: (ScannedDocument, PdfExportQuality, Boolean) -> Unit,
    onExportJpegs: (ScannedDocument) -> Unit,
    onShareJpegs: (ScannedDocument) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCompare by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var selectedPdfQuality by remember { mutableStateOf(PdfExportQuality.BALANCED) }

    val editingPage = remember(editingCornersPageId, document.pages) {
        document.pages.firstOrNull { it.id == editingCornersPageId }
    }
    if (editingPage != null) {
        val rawBmp = rememberLoadedBitmap(
            filePath = editingPage.rawImagePath,
            reloadKey = editingPage.id,
            maxDimensionPx = 2000
        )
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(FoldColors.DeepSlate)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            if (rawBmp != null) {
                CornerEditorOverlay(
                    rawBitmap = rawBmp,
                    initialCorners = editingPage.corners,
                    onApply = { newQuad ->
                        onApplyCorners(document.id, editingPage.id, newQuad)
                    },
                    onCancel = { onStartEditCorners(null) }
                )
            } else {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
        return
    }

    val processedBmp = rememberLoadedBitmap(
        filePath = selectedPage.processedImagePath,
        reloadKey = "${selectedPage.id}_${selectedPage.filter}_${selectedPage.rotationDegrees}_${selectedPage.corners.hashCode()}",
        maxDimensionPx = 1800
    )
    val rawBmpForCompare = if (showCompare) {
        rememberLoadedBitmap(
            filePath = selectedPage.rawImagePath,
            reloadKey = "${selectedPage.id}_raw",
            maxDimensionPx = 1400
        )
    } else null

    val pageIdx = document.pages.indexOfFirst { it.id == selectedPage.id }.coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FoldColors.DeepSlate)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRenameDialog = true }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = document.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.action_rename),
                            tint = FoldColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.page_label, pageIdx + 1, document.pages.size),
                        color = FoldColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (posture.mode != FoldLayoutMode.COVER_COMPACT) {
                    PostureBadge(mode = posture.mode)
                }
                IconButton(onClick = onAddMorePages) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, tint = FoldColors.CyanAccent)
                }
                Button(
                    onClick = { showExportSheet = true },
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_export_pdf), fontSize = 12.sp)
                }
            }
        }

        // Body adapts to Z Fold 7 Posture
        when (posture.mode) {
            FoldLayoutMode.UNFOLDED_DUAL_PANE,
            FoldLayoutMode.BOOK_POSTURE -> {
                val leftWeight = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) posture.leftPaneFraction else 0.56f
                val gapDp = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) posture.hingeGapDp.dp else 10.dp

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    // Left Pane: Large Page Stage + Filmstrip
                    Column(
                        modifier = Modifier
                            .weight(leftWeight)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PageStageCard(
                            processedBmp = processedBmp,
                            rawBmpForCompare = rawBmpForCompare,
                            showCompare = showCompare,
                            isProcessing = isProcessing,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        PageStripWithReorder(
                            document = document,
                            selectedPage = selectedPage,
                            pageIdx = pageIdx,
                            onSelectPage = onSelectPage,
                            onMovePage = onMovePage
                        )
                    }

                    Spacer(Modifier.width(gapDp))

                    // Right Pane: Filters + Page Editing Tools + Offline OCR Inspector
                    Surface(
                        modifier = Modifier
                            .weight(1f - leftWeight)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(18.dp),
                        color = FoldColors.SurfaceDark,
                        border = androidx.compose.foundation.BorderStroke(1.dp, FoldColors.BorderSubtle)
                    ) {
                        ReviewToolsAndOcrPanel(
                            document = document,
                            selectedPage = selectedPage,
                            showCompare = showCompare,
                            isOcrRunning = isOcrRunning,
                            onToggleCompare = { showCompare = !showCompare },
                            onChangeFilter = { onChangePageFilter(document.id, selectedPage.id, it) },
                            onApplyFilterToAll = { onApplyFilterToAll(document.id, selectedPage.filter) },
                            onStartEditCorners = { onStartEditCorners(selectedPage.id) },
                            onRotatePage = { onRotatePage(document.id, selectedPage) },
                            onSplitBookPair = { onSplitBookPair(document.id, selectedPage.id) },
                            onDeletePage = { onDeletePage(document.id, selectedPage.id) },
                            onRunOcr = { onRunOcr(document.id, selectedPage.id) },
                            onCopyOcr = onCopyOcr,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            }

            FoldLayoutMode.FLEX_TABLETOP -> {
                val topWeight = posture.topPaneFraction.coerceIn(0.40f, 0.62f)
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PageStageCard(
                        processedBmp = processedBmp,
                        rawBmpForCompare = rawBmpForCompare,
                        showCompare = showCompare,
                        isProcessing = isProcessing,
                        modifier = Modifier
                            .weight(topWeight)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(posture.hingeGapDp.dp))
                    Surface(
                        color = FoldColors.SurfaceDark,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        modifier = Modifier
                            .weight(1f - topWeight)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PageStripWithReorder(
                                document = document,
                                selectedPage = selectedPage,
                                pageIdx = pageIdx,
                                onSelectPage = onSelectPage,
                                onMovePage = onMovePage
                            )
                            ReviewToolsAndOcrPanel(
                                document = document,
                                selectedPage = selectedPage,
                                showCompare = showCompare,
                                isOcrRunning = isOcrRunning,
                                onToggleCompare = { showCompare = !showCompare },
                                onChangeFilter = { onChangePageFilter(document.id, selectedPage.id, it) },
                                onApplyFilterToAll = { onApplyFilterToAll(document.id, selectedPage.filter) },
                                onStartEditCorners = { onStartEditCorners(selectedPage.id) },
                                onRotatePage = { onRotatePage(document.id, selectedPage) },
                                onSplitBookPair = { onSplitBookPair(document.id, selectedPage.id) },
                                onDeletePage = { onDeletePage(document.id, selectedPage.id) },
                                onRunOcr = { onRunOcr(document.id, selectedPage.id) },
                                onCopyOcr = onCopyOcr
                            )
                        }
                    }
                }
            }

            FoldLayoutMode.COVER_COMPACT -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PageStageCard(
                        processedBmp = processedBmp,
                        rawBmpForCompare = rawBmpForCompare,
                        showCompare = showCompare,
                        isProcessing = isProcessing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp)
                    )
                    PageStripWithReorder(
                        document = document,
                        selectedPage = selectedPage,
                        pageIdx = pageIdx,
                        onSelectPage = onSelectPage,
                        onMovePage = onMovePage
                    )
                    ReviewToolsAndOcrPanel(
                        document = document,
                        selectedPage = selectedPage,
                        showCompare = showCompare,
                        isOcrRunning = isOcrRunning,
                        onToggleCompare = { showCompare = !showCompare },
                        onChangeFilter = { onChangePageFilter(document.id, selectedPage.id, it) },
                        onApplyFilterToAll = { onApplyFilterToAll(document.id, selectedPage.filter) },
                        onStartEditCorners = { onStartEditCorners(selectedPage.id) },
                        onRotatePage = { onRotatePage(document.id, selectedPage) },
                        onSplitBookPair = { onSplitBookPair(document.id, selectedPage.id) },
                        onDeletePage = { onDeletePage(document.id, selectedPage.id) },
                        onRunOcr = { onRunOcr(document.id, selectedPage.id) },
                        onCopyOcr = onCopyOcr
                    )
                }
            }
        }
    }

    if (showExportSheet) {
        ExportDocumentBottomSheet(
            documentTitle = document.title,
            pageCount = document.pages.size,
            selectedQuality = selectedPdfQuality,
            onQualityChange = { selectedPdfQuality = it },
            isExporting = isExporting,
            onSavePdf = {
                onExportPdf(document, selectedPdfQuality, false)
                showExportSheet = false
            },
            onSharePdf = {
                onExportPdf(document, selectedPdfQuality, true)
                showExportSheet = false
            },
            onSaveJpegs = {
                onExportJpegs(document)
                showExportSheet = false
            },
            onShareJpegs = {
                onShareJpegs(document)
                showExportSheet = false
            },
            onDismiss = { showExportSheet = false }
        )
    }

    if (showRenameDialog) {
        var titleDraft by remember(document.title) { mutableStateOf(document.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = FoldColors.SurfaceDark,
            title = { Text(stringResource(R.string.rename_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.rename_hint)) }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameDocument(document.id, titleDraft)
                        showRenameDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PageStageCard(
    processedBmp: android.graphics.Bitmap?,
    rawBmpForCompare: android.graphics.Bitmap?,
    showCompare: Boolean,
    isProcessing: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF060A10)),
        contentAlignment = Alignment.Center
    ) {
        if (showCompare && rawBmpForCompare != null && processedBmp != null) {
            BeforeAfterCompareView(
                beforeBitmap = rawBmpForCompare,
                afterBitmap = processedBmp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            )
        } else if (processedBmp != null) {
            val img = remember(processedBmp) { processedBmp.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            )
        }

        if (isProcessing) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.processing_page), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun PageStripWithReorder(
    document: ScannedDocument,
    selectedPage: ScannedPage,
    pageIdx: Int,
    onSelectPage: (String) -> Unit,
    onMovePage: (String, Int, Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (document.pages.size > 1) {
            IconButton(
                onClick = { onMovePage(document.id, pageIdx, pageIdx - 1) },
                enabled = pageIdx > 0,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
            }
        }
        ScannedPageThumbnailStrip(
            pages = document.pages,
            selectedPageId = selectedPage.id,
            onSelectPage = onSelectPage,
            modifier = Modifier.weight(1f)
        )
        if (document.pages.size > 1) {
            IconButton(
                onClick = { onMovePage(document.id, pageIdx, pageIdx + 1) },
                enabled = pageIdx < document.pages.lastIndex,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ReviewToolsAndOcrPanel(
    document: ScannedDocument,
    selectedPage: ScannedPage,
    showCompare: Boolean,
    isOcrRunning: Boolean,
    onToggleCompare: () -> Unit,
    onChangeFilter: (ScanFilter) -> Unit,
    onApplyFilterToAll: () -> Unit,
    onStartEditCorners: () -> Unit,
    onRotatePage: () -> Unit,
    onSplitBookPair: () -> Unit,
    onDeletePage: () -> Unit,
    onRunOcr: () -> Unit,
    onCopyOcr: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilterChipRow(selected = selectedPage.filter, onSelect = onChangeFilter)

        if (document.pages.size > 1) {
            TextButton(onClick = onApplyFilterToAll) {
                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_apply_all), fontSize = 12.sp)
            }
        }

        // Primary Page Edit Tools
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onStartEditCorners, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_edit_corners), fontSize = 11.sp, maxLines = 1)
            }
            OutlinedButton(onClick = onRotatePage, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_rotate), fontSize = 11.sp, maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onSplitBookPair, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_split_book), fontSize = 11.sp, maxLines = 1)
            }
            FilledTonalButton(
                onClick = onToggleCompare,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_compare), fontSize = 11.sp, maxLines = 1)
            }
            IconButton(onClick = onDeletePage) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = FoldColors.DangerRed)
            }
        }

        // Offline On-Device OCR Section
        Surface(
            color = FoldColors.SurfaceElevated,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Rounded.TextSnippet,
                            contentDescription = null,
                            tint = FoldColors.CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.ocr_title),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (selectedPage.ocrText.isNotBlank()) {
                            TextButton(onClick = { onCopyOcr(document.combinedOcrText.ifBlank { selectedPage.ocrText }) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_copy_ocr), fontSize = 11.sp)
                            }
                        } else {
                            TextButton(onClick = onRunOcr, enabled = !isOcrRunning) {
                                Text(stringResource(R.string.action_run_ocr), fontSize = 11.sp)
                            }
                        }
                    }
                }

                when {
                    isOcrRunning -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.ocr_running), color = FoldColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    selectedPage.ocrText.isBlank() -> {
                        Text(
                            text = stringResource(R.string.ocr_empty),
                            color = FoldColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                    else -> {
                        SelectionContainer {
                            Text(
                                text = selectedPage.ocrText,
                                color = FoldColors.TextPrimary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
