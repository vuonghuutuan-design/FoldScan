package com.foldscan.app.core.imaging

import com.foldscan.app.core.model.NormalizedPoint
import com.foldscan.app.core.model.QuadPoints
import com.foldscan.app.core.model.ScanFilter
import com.foldscan.app.core.ocr.OcrEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentImagingAndOcrTest {

    private fun packArgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun createSyntheticDocumentPixels(w: Int = 320, h: Int = 240): IntArray {
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val shade = (145 + (x.toFloat() / w) * 90).toInt().coerceIn(130, 240)
                val isInk = y in 105..125 && x in 70..250
                pixels[y * w + x] = if (isInk) {
                    packArgb(24, 24, 28)
                } else {
                    packArgb(shade, (shade * 0.96f).toInt(), (shade * 0.88f).toInt())
                }
            }
        }
        return pixels
    }

    @Test
    fun `magic color eliminates warm paper shadow while preserving dark ink`() {
        val w = 320
        val h = 240
        val pixels = createSyntheticDocumentPixels(w, h)
        DocumentFilterEngine.applyFilterToPixels(pixels, w, h, ScanFilter.MAGIC_COLOR)

        val shadowPaper = pixels[30 * w + 24]
        val ink = pixels[115 * w + 160]

        val paperLuma = (((shadowPaper ushr 16) and 0xFF) + ((shadowPaper ushr 8) and 0xFF) + (shadowPaper and 0xFF)) / 3
        val inkLuma = (((ink ushr 16) and 0xFF) + ((ink ushr 8) and 0xFF) + (ink and 0xFF)) / 3

        assertTrue("Paper should normalize bright white (>=220), got $paperLuma", paperLuma >= 220)
        assertTrue("Ink should remain dark (<110), got $inkLuma", inkLuma < 110)
    }

    @Test
    fun `crisp bw adaptive threshold produces clean black ink on white paper`() {
        val w = 320
        val h = 240
        val pixels = createSyntheticDocumentPixels(w, h)
        DocumentFilterEngine.applyFilterToPixels(pixels, w, h, ScanFilter.CRISP_BW)

        val paperR = (pixels[30 * w + 24] ushr 16) and 0xFF
        val inkR = (pixels[115 * w + 160] ushr 16) and 0xFF

        assertTrue("B&W paper should be white (>=240), got $paperR", paperR >= 240)
        assertTrue("B&W ink should be near black (<=40), got $inkR", inkR <= 40)
    }

    @Test
    fun `grayscale filter keeps RGB channels identical`() {
        val w = 160
        val h = 120
        val pixels = createSyntheticDocumentPixels(w, h)
        DocumentFilterEngine.applyFilterToPixels(pixels, w, h, ScanFilter.GRAYSCALE)

        val c = pixels[40 * w + 80]
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        assertEquals(r, g)
        assertEquals(g, b)
    }

    @Test
    fun `perspective target dimensions preserve aspect ratio and cap max side`() {
        val corners = QuadPoints(
            topLeft = NormalizedPoint(0.10f, 0.10f),
            topRight = NormalizedPoint(0.90f, 0.10f),
            bottomRight = NormalizedPoint(0.90f, 0.90f),
            bottomLeft = NormalizedPoint(0.10f, 0.90f)
        )
        val (outW, outH) = DocumentPerspectiveProcessor.computeTargetDimensions(
            srcWidth = 4000,
            srcHeight = 3000,
            corners = corners,
            maxOutputSidePx = 2400
        )
        assertEquals(2400, outW)
        assertEquals(1800, outH)
    }

    @Test
    fun `book split regions divide horizontal spread with clean spine gutter trim`() {
        val (left, right) = DocumentPerspectiveProcessor.computeBookSplitRegions(
            width = 2000,
            height = 1400,
            gutterTrimFraction = 0.015f
        )
        assertEquals(0, left.x)
        assertEquals(970, left.width)
        assertEquals(1030, right.x)
        assertEquals(970, right.width)
        assertEquals(1400, left.height)
        assertEquals(1400, right.height)
    }

    @Test
    fun `quad validation rejects degenerate triangles or out of bounds polygons`() {
        val degenerate = QuadPoints(
            topLeft = NormalizedPoint(0.5f, 0.5f),
            topRight = NormalizedPoint(0.51f, 0.5f),
            bottomRight = NormalizedPoint(0.51f, 0.51f),
            bottomLeft = NormalizedPoint(0.5f, 0.51f)
        )
        assertFalse(degenerate.isValid())
        assertTrue(QuadPoints.FULL_FRAME.isValid())
    }

    @Test
    fun `ocr title suggestion extracts clean vietnamese document heading`() {
        val sampleOcr = "---\n12\nHợp đồng thuê văn phòng 2026\nĐiều 1: Bên cho thuê..."
        assertEquals("Hợp đồng thuê văn phòng 2026", OcrEngine.suggestTitleFromOcr(sampleOcr))
    }
}
