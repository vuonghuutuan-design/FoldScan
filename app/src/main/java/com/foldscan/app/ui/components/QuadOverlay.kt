package com.foldscan.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import com.foldscan.app.core.model.ScanCaptureMode
import com.foldscan.app.ui.theme.FoldColors

/**
 * Draws the live detected document outline, corner handles, book spine split guide,
 * and auto-capture stability ring directly over the viewfinder.
 */
@Composable
fun QuadOverlay(
    detectedQuad: DetectedQuadResult,
    captureMode: ScanCaptureMode,
    tapFocusOffset: Offset?,
    modifier: Modifier = Modifier
) {
    val quad = detectedQuad.quad
    val isLocked = quad != null && detectedQuad.confidence >= 0.55f
    val borderColor by animateColorAsState(
        targetValue = when {
            detectedQuad.stabilityProgress > 0.1f -> FoldColors.EmeraldLock
            isLocked -> FoldColors.CyanAccent
            else -> Color.White.copy(alpha = 0.45f)
        },
        animationSpec = tween(180),
        label = "quadColor"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = detectedQuad.stabilityProgress,
        animationSpec = tween(120),
        label = "stability"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (quad != null) {
                val tl = Offset(quad.topLeft.x * w, quad.topLeft.y * h)
                val tr = Offset(quad.topRight.x * w, quad.topRight.y * h)
                val br = Offset(quad.bottomRight.x * w, quad.bottomRight.y * h)
                val bl = Offset(quad.bottomLeft.x * w, quad.bottomLeft.y * h)

                // Soft tint inside detected paper
                val path = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(
                    path = path,
                    color = borderColor.copy(alpha = 0.11f)
                )
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
                )

                // Corner anchor circles
                val cornerRadius = 6.dp.toPx()
                listOf(tl, tr, br, bl).forEach { pt ->
                    drawCircle(color = Color.White, radius = cornerRadius + 1.5.dp.toPx(), center = pt)
                    drawCircle(color = borderColor, radius = cornerRadius, center = pt)
                }

                // Book 2-Page Spine Guide connecting mid-top and mid-bottom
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
            } else {
                // Subtle guide frame when no paper is locked yet
                val insetX = w * 0.08f
                val insetY = h * 0.10f
                val cornerLen = 28.dp.toPx()
                val stroke = 2.5.dp.toPx()
                val guideColor = Color.White.copy(alpha = 0.5f)

                // Top-left
                drawLine(guideColor, Offset(insetX, insetY), Offset(insetX + cornerLen, insetY), stroke)
                drawLine(guideColor, Offset(insetX, insetY), Offset(insetX, insetY + cornerLen), stroke)
                // Top-right
                drawLine(guideColor, Offset(w - insetX, insetY), Offset(w - insetX - cornerLen, insetY), stroke)
                drawLine(guideColor, Offset(w - insetX, insetY), Offset(w - insetX, insetY + cornerLen), stroke)
                // Bottom-right
                drawLine(guideColor, Offset(w - insetX, h - insetY), Offset(w - insetX - cornerLen, h - insetY), stroke)
                drawLine(guideColor, Offset(w - insetX, h - insetY), Offset(w - insetX, h - insetY - cornerLen), stroke)
                // Bottom-left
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

            // Tap-to-focus reticle
            if (tapFocusOffset != null) {
                drawCircle(
                    color = FoldColors.AmberReady,
                    radius = 24.dp.toPx(),
                    center = tapFocusOffset,
                    style = Stroke(width = 2.dp.toPx())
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
                    size = androidx.compose.ui.geometry.Size(ringRadius * 2, ringRadius * 2),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Top floating status chip
        val statusText = when {
            detectedQuad.stabilityProgress > 0.15f -> stringResource(R.string.steady_hold)
            isLocked -> stringResource(R.string.document_locked)
            else -> stringResource(R.string.align_document)
        }
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.62f)
        ) {
            Text(
                text = statusText,
                color = if (isLocked) FoldColors.CyanAccent else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}
