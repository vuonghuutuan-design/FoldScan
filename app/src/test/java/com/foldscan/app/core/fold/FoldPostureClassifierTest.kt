package com.foldscan.app.core.fold

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldPostureClassifierTest {

    @Test
    fun `galaxy z fold 7 cover display resolves to COVER_COMPACT with 21 to 9 aspect`() {
        val state = FoldPostureClassifier.classify(
            windowWidthPx = 1080,
            windowHeightPx = 2520,
            density = 2.625f,
            foldingFeature = null
        )
        assertEquals(FoldLayoutMode.COVER_COMPACT, state.mode)
        assertTrue(state.isCoverAspect)
    }

    @Test
    fun `galaxy z fold 7 unfolded main display resolves to UNFOLDED_DUAL_PANE`() {
        val state = FoldPostureClassifier.classify(
            windowWidthPx = 2184,
            windowHeightPx = 1968,
            density = 3.0f,
            foldingFeature = FoldFeatureSnapshot(
                isHalfOpened = false,
                isHorizontal = false,
                isSeparating = false,
                boundsPx = HingeRectPx(1090, 0, 1094, 1968)
            )
        )
        assertEquals(FoldLayoutMode.UNFOLDED_DUAL_PANE, state.mode)
        assertFalse(state.isCoverAspect)
    }

    @Test
    fun `half opened horizontal hinge triggers FLEX_TABLETOP with safe pane split`() {
        val state = FoldPostureClassifier.classify(
            windowWidthPx = 1968,
            windowHeightPx = 2184,
            density = 3.0f,
            foldingFeature = FoldFeatureSnapshot(
                isHalfOpened = true,
                isHorizontal = true,
                isSeparating = true,
                boundsPx = HingeRectPx(0, 1070, 1968, 1114)
            )
        )
        assertEquals(FoldLayoutMode.FLEX_TABLETOP, state.mode)
        assertTrue(state.topPaneFraction in 0.45f..0.55f)
        assertTrue(state.hingeGapDp >= 14f)
    }

    @Test
    fun `half opened vertical hinge triggers BOOK_POSTURE`() {
        val state = FoldPostureClassifier.classify(
            windowWidthPx = 2184,
            windowHeightPx = 1968,
            density = 3.0f,
            foldingFeature = FoldFeatureSnapshot(
                isHalfOpened = true,
                isHorizontal = false,
                isSeparating = true,
                boundsPx = HingeRectPx(1070, 0, 1114, 1968)
            )
        )
        assertEquals(FoldLayoutMode.BOOK_POSTURE, state.mode)
        assertTrue(state.leftPaneFraction in 0.45f..0.55f)
    }
}
