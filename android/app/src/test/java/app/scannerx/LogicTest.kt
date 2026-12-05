package app.scannerx

import app.scannerx.data.PageFilter
import app.scannerx.data.Pt
import app.scannerx.data.Quad
import app.scannerx.data.Workspace
import app.scannerx.data.moved
import app.scannerx.imaging.ImageOps
import app.scannerx.pdf.PageRanges
import app.scannerx.pdf.PdfException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadTest {
    private val quad = Quad(Pt(0.1f, 0.2f), Pt(0.9f, 0.15f), Pt(0.85f, 0.8f), Pt(0.05f, 0.9f))

    private fun assertClose(a: Quad, b: Quad) {
        a.points.zip(b.points).forEach { (p, q) ->
            assertEquals(p.x, q.x, 1e-5f)
            assertEquals(p.y, q.y, 1e-5f)
        }
    }

    @Test fun fullQuadHasUnitAreaAndIsConvex() {
        assertEquals(1f, Quad.FULL.area, 1e-6f)
        assertTrue(Quad.FULL.isConvex)
        assertTrue(Quad.FULL.isFull)
        assertFalse(quad.isFull)
    }

    @Test fun clockwiseRotationMovesTopLeftToTopRight() {
        // 原图左上角顺时针转 90° 后位于右上角。
        val rotated = Quad.FULL.rotatedClockwise()
        assertClose(Quad.FULL, rotated)
        val r = quad.rotatedClockwise()
        assertEquals(1f - quad.tl.y, r.tr.x, 1e-6f)
        assertEquals(quad.tl.x, r.tr.y, 1e-6f)
        assertEquals(1f - quad.bl.y, r.tl.x, 1e-6f)
    }

    @Test fun fourRotationsAreIdentityAndInverseRoundTrips() {
        assertClose(quad, quad.rotated(4))
        for (turns in 0..3) assertClose(quad, quad.rotated(turns).rotated(4 - turns))
        assertClose(quad.rotated(3), quad.rotated(-1))
    }

    @Test fun rotationPreservesAreaAndConvexity() {
        for (turns in 1..3) {
            assertEquals(quad.area, quad.rotated(turns).area, 1e-5f)
            assertTrue(quad.rotated(turns).isConvex)
        }
    }

    @Test fun selfIntersectingQuadIsNotConvex() {
        assertFalse(Quad(Pt(0f, 0f), Pt(1f, 1f), Pt(1f, 0f), Pt(0f, 1f)).isConvex)
    }

    @Test fun encodeDecodeRoundTrips() {
        assertClose(quad, Quad.decode(quad.encode())!!)
        assertEquals(null, Quad.decode("garbage"))
        assertEquals(null, Quad.decode(null))
    }

    @Test fun clampKeepsPointsInside() {
        val clamped = Quad(Pt(-0.2f, 0f), Pt(1.4f, 0f), Pt(1f, 1.3f), Pt(0f, 1f)).clamped()
        assertTrue(clamped.points.all { it.x in 0f..1f && it.y in 0f..1f })
    }
}

class PageRangesTest {
    @Test fun parsesSinglesRangesAndOpenEnd() {
        assertEquals(listOf(0, 1, 2, 4), PageRanges.parse("1-3, 5", 10))
        assertEquals(listOf(7, 8, 9), PageRanges.parse("8-", 10))
        assertEquals(listOf(2), PageRanges.parse(" 3 ", 3))
    }

    @Test fun acceptsChinesePunctuationAndKeepsOrderWithoutDuplicates() {
        assertEquals(listOf(4, 0, 1), PageRanges.parse("5，1-2、1", 6))
    }

    @Test fun rejectsOutOfRangeAndGarbage() {
        assertThrows(PdfException::class.java) { PageRanges.parse("0", 5) }
        assertThrows(PdfException::class.java) { PageRanges.parse("4-9", 5) }
        assertThrows(PdfException::class.java) { PageRanges.parse("3-1", 5) }
        assertThrows(PdfException::class.java) { PageRanges.parse("abc", 5) }
        assertThrows(PdfException::class.java) { PageRanges.parse("  ", 5) }
    }
}

class ReorderTest {
    @Test fun movesBeforeTargetKeepingRelativeOrder() {
        val list = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "d", "b", "c", "e"), list.moved(setOf("d"), before = "b"))
        assertEquals(listOf("a", "c", "b", "d", "e"), list.moved(setOf("b", "d"), before = "e"))
        assertEquals(listOf("b", "c", "e", "a", "d"), list.moved(setOf("a", "d"), before = null))
    }
}

class WorkspaceTest {
    @Test fun sanitizesFileNames() {
        assertEquals("a b c", Workspace.sanitize("a/b:c"))
        assertEquals("Document", Workspace.sanitize(" // "))
        assertEquals(80, Workspace.sanitize("x".repeat(200)).length)
    }
}

class ImageOpsTest {
    /** 一张左亮右暗（模拟阴影）的纸，上面有深色细笔画。 */
    private fun shadedPaper(width: Int, height: Int): IntArray = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        val paper = 235 - 110 * x / width
        val stroke = y % 24 in 10..12 && x % 40 < 28
        val v = if (stroke) paper / 5 else paper
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }

    private fun gray(c: Int) = c and 0xFF

    @Test fun monoFlattensShadowAndKeepsStrokes() {
        val w = 400
        val h = 300
        val pixels = shadedPaper(w, h)
        ImageOps.apply(PageFilter.MONO, pixels, w, h)
        // 亮处与暗处的纸面都应接近纯白，笔画接近纯黑。
        for (x in listOf(34, 370)) {
            assertTrue("paper at x=$x was ${gray(pixels[5 * w + x])}", gray(pixels[5 * w + x]) > 235)
        }
        for (x in listOf(10, 330)) {
            assertTrue("stroke at x=$x was ${gray(pixels[11 * w + x])}", gray(pixels[11 * w + x]) < 40)
        }
    }

    @Test fun enhanceBrightensShadedPaperButKeepsContrast() {
        val w = 400
        val h = 300
        val pixels = shadedPaper(w, h)
        val before = gray(pixels[5 * w + 370])
        ImageOps.apply(PageFilter.ENHANCE, pixels, w, h)
        val paper = gray(pixels[5 * w + 370])
        val stroke = gray(pixels[11 * w + 330])
        assertTrue(paper > before + 60)
        assertTrue(paper - stroke > 150)
    }

    @Test fun grayscaleProducesNeutralPixelsAndOriginalIsUntouched() {
        val pixels = IntArray(64 * 64) { (0xFF shl 24) or (200 shl 16) or (120 shl 8) or 40 }
        val copy = pixels.copyOf()
        ImageOps.apply(PageFilter.ORIGINAL, copy, 64, 64)
        assertTrue(pixels.contentEquals(copy))
        ImageOps.apply(PageFilter.GRAYSCALE, copy, 64, 64)
        val c = copy[100]
        assertEquals((c shr 16) and 0xFF, (c shr 8) and 0xFF)
        assertEquals((c shr 8) and 0xFF, c and 0xFF)
    }
}
