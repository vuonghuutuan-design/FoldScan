package com.foldscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.fold.FoldLayoutMode
import com.foldscan.app.core.imaging.BitmapUtils
import com.foldscan.app.core.model.PdfExportQuality
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.model.ScannedPage
import com.foldscan.app.ui.theme.FoldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberLoadedBitmap(
    filePath: String?,
    reloadKey: Any? = null,
    maxDimensionPx: Int = 1400
): Bitmap? {
    val state by produceState<Bitmap?>(initialValue = null, filePath, reloadKey, maxDimensionPx) {
        value = if (filePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                BitmapUtils.decodeSampledBitmapFromFile(filePath, maxDimensionPx)
            }
        }
    }
    return state
}

@Composable
fun PostureBadge(
    mode: FoldLayoutMode,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = when (mode) {
            FoldLayoutMode.FLEX_TABLETOP -> Color(0xFF064E3B)
            FoldLayoutMode.UNFOLDED_DUAL_PANE -> Color(0xFF0C4A6E)
            FoldLayoutMode.BOOK_POSTURE -> Color(0xFF312E81)
            FoldLayoutMode.COVER_COMPACT -> FoldColors.SurfaceCard
        },
        label = "postureBg"
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = androidx.compose.foundation.BorderStroke(1.dp, FoldColors.CyanAccent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (mode == FoldLayoutMode.BOOK_POSTURE) {
                    Icons.AutoMirrored.Rounded.MenuBook
                } else {
                    Icons.Rounded.AutoAwesome
                },
                contentDescription = null,
                tint = FoldColors.CyanAccent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(mode.badgeRes),
                color = FoldColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ShutterButton(
    isBusy: Boolean,
    autoCaptureEnabled: Boolean,
    stabilityProgress: Float,
    size: Dp = 72.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = !isBusy, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.5.dp.toPx()
            drawCircle(
                color = if (autoCaptureEnabled) FoldColors.CyanAccent.copy(alpha = 0.45f)
                else Color.White.copy(alpha = 0.55f),
                style = Stroke(width = stroke)
            )
            if (stabilityProgress > 0.02f) {
                drawArc(
                    color = FoldColors.EmeraldLock,
                    startAngle = -90f,
                    sweepAngle = stabilityProgress * 360f,
                    useCenter = false,
                    style = Stroke(width = stroke + 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Surface(
            modifier = Modifier.size(size - 14.dp),
            shape = CircleShape,
            color = if (isBusy) FoldColors.TextMuted else Color.White
        ) {
            if (isBusy) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = FoldColors.DeepSlate
                    )
                }
            }
        }
    }
}

@Composable
fun ModeChipRow(
    selected: ScanCaptureMode,
    onSelect: (ScanCaptureMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ScanCaptureMode.entries.forEach { mode ->
            val isSelected = mode == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(mode) },
                label = {
                    Text(
                        text = stringResource(mode.labelRes),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = FoldColors.CobaltPrimary,
                    selectedLabelColor = Color.White,
                    containerColor = FoldColors.SurfaceElevated,
                    labelColor = FoldColors.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = FoldColors.BorderSubtle
                )
            )
        }
    }
}

@Composable
fun FilterChipRow(
    selected: ScanFilter,
    onSelect: (ScanFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ScanFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        text = stringResource(filter.labelRes),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = FoldColors.CyanAccent,
                    selectedLabelColor = Color(0xFF042233),
                    containerColor = FoldColors.SurfaceElevated,
                    labelColor = FoldColors.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = FoldColors.BorderSubtle
                )
            )
        }
    }
}

@Composable
fun ScannedPageThumbnailStrip(
    pages: List<ScannedPage>,
    selectedPageId: String?,
    onSelectPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
            val isSelected = page.id == selectedPageId
            val bmp = rememberLoadedBitmap(
                filePath = page.processedImagePath,
                reloadKey = "${page.filter}_${page.rotationDegrees}_${page.corners.hashCode()}",
                maxDimensionPx = 280
            )
            Box(
                modifier = Modifier
                    .height(64.dp)
                    .aspectRatio(0.74f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) FoldColors.CyanAccent else FoldColors.BorderSubtle,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .background(FoldColors.SurfaceCard)
                    .clickable { onSelectPage(page.id) }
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
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = FoldColors.TextMuted,
                        modifier = Modifier
                            .size(22.dp)
                            .align(Alignment.Center)
                    )
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                ) {
                    Text(
                        text = "${index + 1}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportDocumentBottomSheet(
    documentTitle: String,
    pageCount: Int,
    selectedQuality: PdfExportQuality,
    onQualityChange: (PdfExportQuality) -> Unit,
    isExporting: Boolean,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onSaveJpegs: () -> Unit,
    onShareJpegs: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = FoldColors.SurfaceDark,
        contentColor = FoldColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.export_pdf_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$documentTitle • ${stringResource(R.string.pages_count, pageCount)}",
                color = FoldColors.TextSecondary,
                fontSize = 13.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfExportQuality.entries.forEach { q ->
                    val selected = q == selectedQuality
                    FilterChip(
                        selected = selected,
                        onClick = { onQualityChange(q) },
                        label = { Text(stringResource(q.labelRes), fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = FoldColors.CyanAccent,
                            selectedLabelColor = Color(0xFF042233)
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSavePdf,
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CobaltPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_export_pdf))
                }
                Button(
                    onClick = onSharePdf,
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = FoldColors.EmeraldLock),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_share))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveJpegs,
                    enabled = !isExporting,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_export_jpeg))
                }
                OutlinedButton(
                    onClick = onShareJpegs,
                    enabled = !isExporting,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("JPEG")
                }
            }

            if (isExporting) {
                Row(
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
