package com.foldscan.app.core.fold

import androidx.annotation.StringRes
import androidx.window.layout.FoldingFeature
import com.foldscan.app.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Distinct physical form factors & postures for Samsung Galaxy Z Fold 7:
 * - COVER_COMPACT: Folded 6.5" 21:9 cover display (one-handed quick scan)
 * - UNFOLDED_DUAL_PANE: Unfolded 8.0" flat display (split camera/library + live preview)
 * - FLEX_TABLETOP: Half-opened horizontally (viewfinder/preview top, control deck bottom)
 * - BOOK_POSTURE: Half-opened vertically (split left/right around vertical crease)
 */
enum class FoldLayoutMode(@StringRes val badgeRes: Int) {
    COVER_COMPACT(R.string.posture_cover),
    UNFOLDED_DUAL_PANE(R.string.posture_flat),
    FLEX_TABLETOP(R.string.posture_flex),
    BOOK_POSTURE(R.string.posture_book)
}

data class HingeRectPx(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = max(0, right - left)
    val height: Int get() = max(0, bottom - top)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

data class FoldFeatureSnapshot(
    val isHalfOpened: Boolean,
    val isHorizontal: Boolean,
    val isSeparating: Boolean,
    val boundsPx: HingeRectPx
)

data class FoldPostureState(
    val mode: FoldLayoutMode = FoldLayoutMode.COVER_COMPACT,
    val windowWidthPx: Int = 1080,
    val windowHeightPx: Int = 2520,
    val density: Float = 3f,
    val hingeBoundsPx: HingeRectPx? = null,
    val isCoverAspect: Boolean = true
) {
    val windowWidthDp: Int get() = (windowWidthPx / max(1f, density)).roundToInt()
    val windowHeightDp: Int get() = (windowHeightPx / max(1f, density)).roundToInt()

    /**
     * Normalized split ratio (0f..1f) where the top pane ends in FLEX_TABLETOP
     * or left pane ends in BOOK_POSTURE / UNFOLDED_DUAL_PANE.
     */
    val topPaneFraction: Float
        get() {
            val hinge = hingeBoundsPx ?: return 0.52f
            if (windowHeightPx <= 0) return 0.52f
            return (hinge.top.toFloat() / windowHeightPx.toFloat()).coerceIn(0.35f, 0.65f)
        }

    val leftPaneFraction: Float
        get() {
            val hinge = hingeBoundsPx ?: return 0.50f
            if (windowWidthPx <= 0) return 0.50f
            return (hinge.left.toFloat() / windowWidthPx.toFloat()).coerceIn(0.38f, 0.62f)
        }

    val hingeGapDp: Float
        get() {
            val hinge = hingeBoundsPx ?: return 0f
            val px = if (mode == FoldLayoutMode.FLEX_TABLETOP) hinge.height else hinge.width
            return max(12f, px / max(1f, density))
        }
}

object FoldPostureClassifier {

    /**
     * Pure classification logic tested against Galaxy Z Fold 7 screen metrics:
     * - Cover screen: 1080x2520 px (~411dp x 960dp, 21:9 aspect ratio)
     * - Unfolded main screen: 2184x1968 px (~728dp x 656dp, ~1.11:1 aspect ratio)
     */
    fun classify(
        windowWidthPx: Int,
        windowHeightPx: Int,
        density: Float,
        foldingFeature: FoldFeatureSnapshot?
    ): FoldPostureState {
        val safeDensity = max(1f, density)
        val widthDp = windowWidthPx / safeDensity
        val heightDp = windowHeightPx / safeDensity
        val aspectRatio = max(windowWidthPx, windowHeightPx).toFloat() /
            max(1, min(windowWidthPx, windowHeightPx)).toFloat()
        val isCoverAspect = widthDp < 600f && aspectRatio >= 1.85f

        val mode = when {
            foldingFeature != null && foldingFeature.isHalfOpened -> {
                if (foldingFeature.isHorizontal) {
                    FoldLayoutMode.FLEX_TABLETOP
                } else {
                    FoldLayoutMode.BOOK_POSTURE
                }
            }
            widthDp >= 590f -> FoldLayoutMode.UNFOLDED_DUAL_PANE
            else -> FoldLayoutMode.COVER_COMPACT
        }

        return FoldPostureState(
            mode = mode,
            windowWidthPx = windowWidthPx,
            windowHeightPx = windowHeightPx,
            density = safeDensity,
            hingeBoundsPx = foldingFeature?.boundsPx,
            isCoverAspect = isCoverAspect
        )
    }

    fun fromPlatformFeature(feature: FoldingFeature): FoldFeatureSnapshot {
        val b = feature.bounds
        return FoldFeatureSnapshot(
            isHalfOpened = feature.state == FoldingFeature.State.HALF_OPENED,
            isHorizontal = feature.orientation == FoldingFeature.Orientation.HORIZONTAL,
            isSeparating = feature.isSeparating,
            boundsPx = HingeRectPx(b.left, b.top, b.right, b.bottom)
        )
    }
}
