package com.foldscan.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.fold.FoldLayoutMode
import com.foldscan.app.core.fold.FoldPostureState
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.core.model.ScannedDocument
import com.foldscan.app.ui.components.PostureBadge
import com.foldscan.app.ui.components.rememberLoadedBitmap
import com.foldscan.app.ui.theme.FoldColors
import java.text.DateFormat
import java.util.Date

@Composable
fun LibraryScreen(
    posture: FoldPostureState,
    documents: List<ScannedDocument>,
    selectedDocument: ScannedDocument?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onStartScan: (ScanCaptureMode) -> Unit,
    onLaunchMlKit: () -> Unit,
    onImportGallery: () -> Unit,
    onSelectDocument: (String) -> Unit,
    onOpenDocumentEditor: (String) -> Unit,
    onContinueScanning: (String) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onExportPdf: (ScannedDocument, PdfExportQuality, Boolean) -> Unit,
    onCopyOcr: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDeleteDoc by remember { mutableStateOf<ScannedDocument?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FoldColors.DeepSlate)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header + Search + Quick Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = FoldColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.library_title),
                        fontSize = 12.sp,
                        color = FoldColors.TextSecondary
                    )
                }
                PostureBadge(mode = posture.mode)
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.library_search_hint), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FoldColors.SurfaceDark,
                    unfocusedContainerColor = FoldColors.SurfaceDark,
                    focusedBorderColor = FoldColors.CyanAccent,
                    unfocusedBorderColor = FoldColors.BorderSubtle
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Quick Scan Launch Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onStartScan(ScanCaptureMode.DOCUMENT) },
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary)
                ) {
                    Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_new_scan))
                }
                FilledTonalButton(onClick = { onStartScan(ScanCaptureMode.BOOK_TWO_PAGE) }) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_book_scan))
                }
                OutlinedButton(onClick = onLaunchMlKit) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp), tint = FoldColors.CyanAccent)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_mlkit_scan))
                }
                OutlinedButton(onClick = onImportGallery) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_gallery))
                }
            }
        }

        if (documents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.DocumentScanner,
                        contentDescription = null,
                        tint = FoldColors.CyanAccent,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.library_empty_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.library_empty_desc),
                        color = FoldColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            when (posture.mode) {
                FoldLayoutMode.UNFOLDED_DUAL_PANE,
                FoldLayoutMode.BOOK_POSTURE -> {
                    val leftWeight = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) posture.leftPaneFraction else 0.46f
                    val gapDp = if (posture.mode == FoldLayoutMode.BOOK_POSTURE) posture.hingeGapDp.dp else 10.dp

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(leftWeight)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(documents, key = { it.id }) { doc ->
                                DocumentCard(
                                    document = doc,
                                    isSelected = doc.id == selectedDocument?.id,
                                    onClick = { onSelectDocument(doc.id) },
                                    onDelete = { pendingDeleteDoc = doc }
                                )
                            }
                        }

                        Spacer(Modifier.width(gapDp))

                        val detailDoc = selectedDocument ?: documents.first()
                        LibraryDetailPane(
                            document = detailDoc,
                            onOpenEditor = { onOpenDocumentEditor(detailDoc.id) },
                            onContinueScan = { onContinueScanning(detailDoc.id) },
                            onExportPdf = { onExportPdf(detailDoc, PdfExportQuality.BALANCED, false) },
                            onSharePdf = { onExportPdf(detailDoc, PdfExportQuality.BALANCED, true) },
                            onCopyOcr = { onCopyOcr(detailDoc.combinedOcrText) },
                            modifier = Modifier
                                .weight(1f - leftWeight)
                                .fillMaxHeight()
                        )
                    }
                }

                FoldLayoutMode.COVER_COMPACT,
                FoldLayoutMode.FLEX_TABLETOP -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(documents, key = { it.id }) { doc ->
                            DocumentCard(
                                document = doc,
                                isSelected = false,
                                onClick = { onOpenDocumentEditor(doc.id) },
                                onDelete = { pendingDeleteDoc = doc }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { pendingDeleteDoc = null },
            containerColor = FoldColors.SurfaceDark,
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_desc, doc.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDocument(doc.id)
                        pendingDeleteDoc = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.DangerRed)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteDoc = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DocumentCard(
    document: ScannedDocument,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbBmp = rememberLoadedBitmap(
        filePath = document.pages.firstOrNull()?.processedImagePath,
        reloadKey = document.updatedAtEpochMs,
        maxDimensionPx = 280
    )
    val dateLabel = remember(document.updatedAtEpochMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(document.updatedAtEpochMs))
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) FoldColors.SurfaceCard else FoldColors.SurfaceDark,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) FoldColors.CyanAccent else FoldColors.BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(FoldColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBmp != null) {
                    val img = remember(thumbBmp) { thumbBmp.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = FoldColors.TextMuted)
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = document.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${stringResource(R.string.pages_count, document.pages.size)} • $dateLabel",
                    color = FoldColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                if (document.combinedOcrText.isNotBlank()) {
                    Text(
                        text = document.combinedOcrText.replace("\n", " "),
                        color = FoldColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = FoldColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun LibraryDetailPane(
    document: ScannedDocument,
    onOpenEditor: () -> Unit,
    onContinueScan: () -> Unit,
    onExportPdf: () -> Unit,
    onSharePdf: () -> Unit,
    onCopyOcr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverBmp = rememberLoadedBitmap(
        filePath = document.pages.firstOrNull()?.processedImagePath,
        reloadKey = document.updatedAtEpochMs,
        maxDimensionPx = 1200
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = FoldColors.SurfaceDark,
        border = androidx.compose.foundation.BorderStroke(1.dp, FoldColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = document.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.pages_count, document.pages.size),
                        color = FoldColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = onOpenEditor,
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary)
                ) {
                    Text(stringResource(R.string.action_review_batch, document.pages.size), fontSize = 12.sp)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF060A10))
                    .clickable(onClick = onOpenEditor),
                contentAlignment = Alignment.Center
            ) {
                if (coverBmp != null) {
                    val img = remember(coverBmp) { coverBmp.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onContinueScan, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_new_scan), fontSize = 11.sp)
                }
                OutlinedButton(onClick = onExportPdf, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_export_pdf), fontSize = 11.sp)
                }
                OutlinedButton(onClick = onSharePdf, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_share), fontSize = 11.sp)
                }
            }

            if (document.combinedOcrText.isNotBlank()) {
                Surface(
                    color = FoldColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onCopyOcr)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = document.combinedOcrText.replace("\n", " "),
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
        }
    }
}
