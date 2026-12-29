package com.foldscan.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.ui.theme.FoldColors
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finger-friendly 4-corner manual adjuster with a floating magnifying loupe
 * (essential on Galaxy Z Fold 7 since the Fold 7 has no S Pen digitizer).
 */
@Composable
fun CornerEditorOverlay(
    rawBitmap: Bitmap,
    initialCorners: QuadPoints,
    onApply: (QuadPoints) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var quad by remember(initialCorners) { mutableStateOf(initialCorners) }
    var activeHandleIdx by remember { mutableIntStateOf(-1) }
    val imageBitmap = remember(rawBitmap) { rawBitmap.asImageBitmap() }
    val aspect = rawBitmap.width.toFloat() / max(1, rawBitmap.height).toFloat()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FoldColors.DeepSlate)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            color = FoldColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.corner_editor_hint),
                color = FoldColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
                val heightPx = with(LocalDensity.current) { maxHeight.toPx() }

                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(widthPx, heightPx) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val pts = quad.asList().map {
                                        Offset(it.x * widthPx, it.y * heightPx)
                                    }
                                    var bestIdx = -1
                                    var bestDist = Float.MAX_VALUE
                                    pts.forEachIndexed { idx, p ->
                                        val d = hypot(p.x - start.x, p.y - start.y)
                                        if (d < bestDist && d < 120f) {
                                            bestDist = d
                                            bestIdx = idx
                                        }
                                    }
                                    activeHandleIdx = bestIdx
                                },
                                onDragEnd = { activeHandleIdx = -1 },
                                onDragCancel = { activeHandleIdx = -1 },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (activeHandleIdx !in 0..3) return@detectDragGestures
                                    val pts = quad.asList().toMutableList()
                                    val cur = pts[activeHandleIdx]
                                    val nx = (cur.x + dragAmount.x / max(1f, widthPx)).coerceIn(0.01f, 0.99f)
                                    val ny = (cur.y + dragAmount.y / max(1f, heightPx)).coerceIn(0.01f, 0.99f)
                                    pts[activeHandleIdx] = NormalizedPoint(nx, ny)
                                    quad = QuadPoints(pts[0], pts[1], pts[2], pts[3])
                                }
                            )
                        }
                ) {
                    val pts = quad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path, FoldColors.CyanAccent.copy(alpha = 0.14f))
                    drawPath(path, FoldColors.CyanAccent, style = Stroke(width = 3.dp.toPx()))

                    pts.forEachIndexed { idx, pt ->
                        val isActive = idx == activeHandleIdx
                        drawCircle(
                            color = Color.White,
                            radius = (if (isActive) 15.dp else 12.dp).toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = if (isActive) FoldColors.EmeraldLock else FoldColors.CyanAccent,
                            radius = (if (isActive) 12.dp else 9.dp).toPx(),
                            center = pt
                        )
                    }
                }

                // Floating magnifying loupe when dragging a corner
                if (activeHandleIdx in 0..3) {
                    val activePt = quad.asList()[activeHandleIdx]
                    val loupeSizeDp = 104.dp
                    val loupeSizePx = with(LocalDensity.current) { loupeSizeDp.toPx() }
                    val showRight = activePt.x < 0.5f
                    val loupeAlign = if (showRight) Alignment.TopEnd else Alignment.TopStart

                    Box(
                        modifier = Modifier
                            .align(loupeAlign)
                            .padding(10.dp)
                            .size(loupeSizeDp)
                            .clip(CircleShape)
                            .border(2.5.dp, FoldColors.CyanAccent, CircleShape)
                            .background(Color.Black)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cropW = (rawBitmap.width * 0.24f).roundToInt().coerceAtLeast(32)
                            val cropH = (rawBitmap.height * 0.24f).roundToInt().coerceAtLeast(32)
                            val cx = (activePt.x * rawBitmap.width).roundToInt()
                            val cy = (activePt.y * rawBitmap.height).roundToInt()
                            val left = (cx - cropW / 2).coerceIn(0, max(0, rawBitmap.width - cropW))
                            val top = (cy - cropH / 2).coerceIn(0, max(0, rawBitmap.height - cropH))
                            drawImage(
                                image = imageBitmap,
                                srcOffset = IntOffset(left, top),
                                srcSize = IntSize(min(cropW, rawBitmap.width - left), min(cropH, rawBitmap.height - top)),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(loupeSizePx.roundToInt(), loupeSizePx.roundToInt())
                            )
                            val c = Offset(size.width * 0.5f, size.height * 0.5f)
                            drawLine(FoldColors.CyanAccent, Offset(c.x - 16f, c.y), Offset(c.x + 16f, c.y), 2.dp.toPx())
                            drawLine(FoldColors.CyanAccent, Offset(c.x, c.y - 16f), Offset(c.x, c.y + 16f), 2.dp.toPx())
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = { onApply(quad) },
                colors = ButtonDefaults.buttonColors(containerColor = FoldColors.CyanAccent),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_done))
            }
        }
    }
}
