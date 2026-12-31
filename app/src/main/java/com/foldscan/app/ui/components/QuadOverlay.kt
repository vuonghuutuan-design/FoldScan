package com.foldscan.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldscan.app.R
import com.foldscan.app.core.model.DetectedQuadResult
import com.foldscan.app.core.model.FocusLockState
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.ui.theme.FoldColors
import kotlin.math.max

/**
 * Draws the live detected document / ID card outline, ID alignment reticle,
 * book spine split guide, real AF lock indicator, and auto-capture stability ring.
 */
@Composable
fun QuadOverlay(
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    tapFocusOffset: Offset?,
    focusLockState: FocusLockState,
    modifier: Modifier = Modifier
) {
    val quad = detectedQuad.quad
    val isLocked = quad != null && detectedQuad.confidence >= 0.52f
    val borderColor by animateColorAsState(
        targetValue = when {
            detectedQuad.stabilityProgress > 0.1f -> FoldColors.EmeraldLock
            isLocked -> FoldColors.CyanAccent
            else -> Color.White.copy(alpha = 0.5f)
        },
        animationSpec = tween(180),
        label = "quadColor"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = detectedQuad.stabilityProgress,
        animationSpec = tween(120),
        label = "stability"
    )
    val reticleColor by animateColorAsState(
        targetValue = when (focusLockState) {
            FocusLockState.FOCUSED -> FoldColors.EmeraldLock
            FocusLockState.FAILED -> FoldColors.DangerRed
            FocusLockState.FOCUSING, FocusLockState.IDLE -> FoldColors.AmberReady
        },
        animationSpec = tween(150),
        label = "reticleColor"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Always show subtle ISO/ID-1 alignment guide in ID_CARD mode when searching
            if (captureMode == ScanCaptureMode.ID_CARD && !isLocked) {
                val guide = QuadPoints.idCardGuide(w / max(1f, h))
                val gLeft = guide.topLeft.x * w
                val gTop = guide.topLeft.y * h
                val gW = (guide.topRight.x - guide.topLeft.x) * w
                val gH = (guide.bottomLeft.y - guide.topLeft.y) * h

                // Subtle dim around guide area
                drawRect(Color.Black.copy(alpha = 0.34f), Offset(0f, 0f), Size(w, gTop))
                drawRect(Color.Black.copy(alpha = 0.34f), Offset(0f, gTop + gH), Size(w, h - gTop - gH))
                drawRect(Color.Black.copy(alpha = 0.34f), Offset(0f, gTop), Size(gLeft, gH))
                drawRect(Color.Black.copy(alpha = 0.34f), Offset(gLeft + gW, gTop), Size(w - gLeft - gW, gH))

                drawRoundRect(
                    color = FoldColors.CyanAccent.copy(alpha = 0.85f),
                    topLeft = Offset(gLeft, gTop),
                    size = Size(gW, gH),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                    )
                )
            }

            if (quad != null) {
                val tl = Offset(quad.topLeft.x * w, quad.topLeft.y * h)
                val tr = Offset(quad.topRight.x * w, quad.topRight.y * h)
                val br = Offset(quad.bottomRight.x * w, quad.bottomRight.y * h)
                val bl = Offset(quad.bottomLeft.x * w, quad.bottomLeft.y * h)

                val path = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(
                    path = path,
                    color = borderColor.copy(alpha = 0.12f)
                )
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
                )

                val cornerRadius = 6.dp.toPx()
                listOf(tl, tr, br, bl).forEach { pt ->
                    drawCircle(color = Color.White, radius = cornerRadius + 1.5.dp.toPx(), center = pt)
                    drawCircle(color = borderColor, radius = cornerRadius, center = pt)
                }

                if (captureMode == ScanCaptureMode.BOOK_TWO_PAGE) {
                    val midTop = Offset((tl.x + tr.x) * 0.5f, (tl.y + tr.y) * 0.5f)
                    val midBottom = Offset((bl.x + br.x) * 0.5f, (bl.y + br.y) * 0.5f)
                    drawLine(
                        color = FoldColors.AmberReady,
                        start = midTop,
                        end = midBottom,
                        strokeWidth = 2.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                }
            } else if (captureMode != ScanCaptureMode.ID_CARD) {
                val insetX = w * 0.08f
                val insetY = h * 0.10f
                val cornerLen = 28.dp.toPx()
                val stroke = 2.5.dp.toPx()
                val guideColor = Color.White.copy(alpha = 0.5f)

                drawLine(guideColor, Offset(insetX, insetY), Offset(insetX + cornerLen, insetY), stroke)
                drawLine(guideColor, Offset(insetX, insetY), Offset(insetX, insetY + cornerLen), stroke)
                drawLine(guideColor, Offset(w - insetX, insetY), Offset(w - insetX - cornerLen, insetY), stroke)
                drawLine(guideColor, Offset(w - insetX, insetY), Offset(w - insetX, insetY + cornerLen), stroke)
                drawLine(guideColor, Offset(w - insetX, h - insetY), Offset(w - insetX - cornerLen, h - insetY), stroke)
                drawLine(guideColor, Offset(w - insetX, h - insetY), Offset(w - insetX, h - insetY - cornerLen), stroke)
                drawLine(guideColor, Offset(insetX, h - insetY), Offset(insetX + cornerLen, h - insetY), stroke)
                drawLine(guideColor, Offset(insetX, h - insetY), Offset(insetX, h - insetY - cornerLen), stroke)

                if (captureMode == ScanCaptureMode.BOOK_TWO_PAGE) {
                    drawLine(
                        color = FoldColors.AmberReady.copy(alpha = 0.85f),
                        start = Offset(w * 0.5f, insetY),
                        end = Offset(w * 0.5f, h - insetY),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                }
            }

            // Tap-to-focus reticle reflecting live AF status
            if (tapFocusOffset != null) {
                val outerR = if (focusLockState == FocusLockState.FOCUSED) 22.dp.toPx() else 26.dp.toPx()
                drawCircle(
                    color = reticleColor,
                    radius = outerR,
                    center = tapFocusOffset,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                drawCircle(
                    color = reticleColor,
                    radius = 3.dp.toPx(),
                    center = tapFocusOffset
                )
            }

            // Auto-capture stability progress ring
            if (animatedProgress > 0.05f) {
                val ringRadius = 30.dp.toPx()
                val center = Offset(w * 0.5f, h * 0.5f)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = ringRadius + 4.dp.toPx(),
                    center = center
                )
                drawArc(
                    color = FoldColors.EmeraldLock,
                    startAngle = -90f,
                    sweepAngle = animatedProgress * 360f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = Size(ringRadius * 2, ringRadius * 2),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        val statusText = when {
            focusLockState == FocusLockState.FOCUSING -> stringResource(R.string.focusing_label)
            focusLockState == FocusLockState.FAILED -> stringResource(R.string.focus_failed_label)
            detectedQuad.stabilityProgress > 0.15f -> stringResource(R.string.steady_hold)
            isLocked && captureMode == ScanCaptureMode.ID_CARD -> stringResource(R.string.id_locked)
            isLocked -> stringResource(R.string.document_locked)
            captureMode == ScanCaptureMode.ID_CARD -> stringResource(R.string.align_id_card)
            else -> stringResource(R.string.align_document)
        }
        val statusColor = when {
            focusLockState == FocusLockState.FAILED -> FoldColors.AmberReady
            focusLockState == FocusLockState.FOCUSED -> FoldColors.EmeraldLock
            isLocked -> FoldColors.CyanAccent
            else -> Color.White
        }
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.68f)
        ) {
            Text(
                text = statusText,
                color = statusColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}
