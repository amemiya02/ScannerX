package app.scannerx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.scannerx.data.PageFilter
import app.scannerx.data.Pt
import app.scannerx.data.Quad
import app.scannerx.data.TextLine
import app.scannerx.imaging.PageRenderer
import app.scannerx.ocr.TextRecognizer
import app.scannerx.pdf.CompressionLevel
import app.scannerx.pdf.PageEdit
import app.scannerx.pdf.PageSize
import app.scannerx.pdf.PdfBuilder
import app.scannerx.pdf.PdfException
import app.scannerx.pdf.PdfPageInput
import app.scannerx.pdf.PdfTools
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfToolsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dir: File

    @Before fun setUp() {
        PdfTools.init(context)
        dir = File(context.cacheDir, "test-${System.nanoTime()}").apply { mkdirs() }
    }

    /** 用系统 PdfDocument 生成带真实文字的 PDF，每页写着 "<label> page N"。 */
    private fun samplePdf(name: String, pages: Int, label: String = name, width: Int = 400, height: Int = 600): File {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f; color = Color.BLACK }
        repeat(pages) { index ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, index + 1).create())
            page.canvas.drawText("$label page ${index + 1}", 40f, 80f, paint)
            document.finishPage(page)
        }
        val file = File(dir, "$name.pdf")
        file.outputStream().use(document::writeTo)
        document.close()
        return file
    }

    private fun pageTexts(file: File, password: String = ""): List<String> = PdfTools.open(file, password).use { document ->
        val stripper = PDFTextStripper()
        (1..document.numberOfPages).map {
            stripper.startPage = it
            stripper.endPage = it
            stripper.getText(document).trim()
        }
    }

    private fun textImage(lines: List<String>, file: File): File {
        val bitmap = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 72f; color = Color.BLACK }
        lines.forEachIndexed { index, line -> canvas.drawText(line, 80f, 160f + index * 150f, paint) }
        PageRenderer.writeJpeg(bitmap, file, 92)
        return file
    }

    @Test fun mergeKeepsAllPagesInOrderWithText() {
        val out = File(dir, "merged.pdf")
        PdfTools.merge(listOf(samplePdf("alpha", 2), samplePdf("beta", 3)), out)
        assertEquals(listOf("alpha page 1", "alpha page 2", "beta page 1", "beta page 2", "beta page 3"), pageTexts(out))
    }

    @Test fun extractAndSplit() {
        val source = samplePdf("doc", 5)
        val out = File(dir, "extract.pdf")
        PdfTools.extract(source, listOf(4, 0), out)
        assertEquals(listOf("doc page 5", "doc page 1"), pageTexts(out))
        val parts = PdfTools.splitAll(source, File(dir, "split").apply { mkdirs() })
        assertEquals(5, parts.size)
        assertEquals(listOf("doc page 3"), pageTexts(parts[2]))
    }

    @Test fun reorganizeReordersAndRotates() {
        val out = File(dir, "organized.pdf")
        PdfTools.reorganize(samplePdf("doc", 3), listOf(PageEdit(2, 1), PageEdit(0, 0)), out)
        // 旋转后的页面，文字提取器会按竖排逐字换行，比较时忽略空白。
        assertEquals(listOf("docpage3", "docpage1"), pageTexts(out).map { it.filterNot(Char::isWhitespace) })
        PdfTools.open(out).use {
            assertEquals(90, it.getPage(0).rotation)
            assertEquals(0, it.getPage(1).rotation)
        }
        // 系统渲染器应把旋转后的页面报告为横向。
        PdfTools.withRenderer(out) { renderer ->
            val bitmap = PdfTools.renderPage(renderer, 0, 1f)
            assertTrue(bitmap.width > bitmap.height)
        }
    }

    @Test fun encryptThenDecryptRoundTrips() {
        val source = samplePdf("secret", 2)
        val locked = File(dir, "locked.pdf")
        PdfTools.encrypt(source, "pass-密码-123", locked)
        assertTrue(PdfTools.inspect(locked).locked)
        assertThrows(PdfException::class.java) { PdfTools.open(locked).close() }
        assertThrows(PdfException::class.java) { PdfTools.decrypt(locked, "wrong", File(dir, "x.pdf")) }
        // 系统渲染器也打不开加密后的文件。
        assertThrows(PdfException::class.java) { PdfTools.withRenderer(locked) { it.pageCount } }

        val unlocked = File(dir, "unlocked.pdf")
        PdfTools.decrypt(locked, "pass-密码-123", unlocked)
        assertFalse(PdfTools.inspect(unlocked).locked)
        PdfTools.open(unlocked).use { assertFalse(it.isEncrypted) }
        assertEquals(listOf("secret page 1", "secret page 2"), pageTexts(unlocked))
        assertEquals(2, PdfTools.withRenderer(unlocked) { it.pageCount })
    }

    @Test fun watermarkKeepsTextAndDrawsOverPage() {
        val source = samplePdf("report", 2)
        val out = File(dir, "marked.pdf")
        PdfTools.watermark(source, "机密 CONFIDENTIAL", 0.4f, out)
        assertEquals(listOf("report page 1", "report page 2"), pageTexts(out))
        // 页面右下角原本是空白，加水印后应出现非白色像素。
        fun inkedPixels(file: File): Int = PdfTools.withRenderer(file) { renderer ->
            val bitmap = PdfTools.renderPage(renderer, 0, 1f)
            var count = 0
            for (y in bitmap.height / 2 until bitmap.height) for (x in 0 until bitmap.width) if (bitmap.getPixel(x, y) != Color.WHITE) count++
            count
        }
        assertEquals(0, inkedPixels(source))
        assertTrue(inkedPixels(out) > 500)
    }

    @Test fun compressRasterizesAndShrinksImageHeavyPdf() {
        // 先造一个内嵌大图的 PDF。
        val photo = Bitmap.createBitmap(2400, 3200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(photo)
        val paint = Paint()
        for (i in 0 until 4000) {
            paint.color = Color.rgb((i * 37) % 255, (i * 91) % 255, (i * 53) % 255)
            canvas.drawCircle((i * 131 % 2400).toFloat(), (i * 197 % 3200).toFloat(), 60f, paint)
        }
        val jpeg = File(dir, "photo.jpg").also { PageRenderer.writeJpeg(photo, it, 95) }
        val big = File(dir, "big.pdf")
        PdfBuilder.build(context, listOf(PdfPageInput(jpeg), PdfPageInput(jpeg)), PageSize.FIT, false, null, big)

        val out = File(dir, "small.pdf")
        assertTrue(PdfTools.compress(big, CompressionLevel.STRONG, out))
        assertTrue("${out.length()} vs ${big.length()}", out.length() < big.length() / 2)
        assertEquals(2, PdfTools.inspect(out).pageCount)
    }

    @Test fun compressKeepsOriginalWhenItWouldGrow() {
        val tiny = samplePdf("tiny", 1)
        val out = File(dir, "tiny-out.pdf")
        assertFalse(PdfTools.compress(tiny, CompressionLevel.LIGHT, out))
        assertEquals(tiny.length(), out.length())
    }

    @Test fun toImagesWritesOneJpegPerPageAtRequestedDensity() {
        val images = PdfTools.toImages(samplePdf("doc", 3, width = 360, height = 720), File(dir, "img").apply { mkdirs() }, dpi = 144)
        assertEquals(3, images.size)
        val bitmap = PageRenderer.decode(images[0])
        assertEquals(720, bitmap.width)
        assertEquals(1440, bitmap.height)
    }

    @Test fun searchablePdfEmbedsInvisibleTextIncludingChinese() {
        val jpeg = textImage(listOf("placeholder"), File(dir, "blank.jpg"))
        // 用一张纯白图，确保文字层本身不可见。
        Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }.also { PageRenderer.writeJpeg(it, jpeg, 90) }
        val lines = listOf(
            TextLine("Hello ScannerX 2026", 0.1f, 0.1f, 0.6f, 0.05f),
            TextLine("可搜索的中文文字层", 0.1f, 0.3f, 0.5f, 0.05f),
        )
        val out = File(dir, "searchable.pdf")
        PdfBuilder.build(context, listOf(PdfPageInput(jpeg, lines)), PageSize.A4, true, "标题", out)

        val text = pageTexts(out).single()
        assertTrue(text, text.contains("Hello ScannerX 2026"))
        assertTrue(text, text.contains("可搜索的中文文字层"))

        // 系统渲染器渲染出来必须仍是一张白纸。
        PdfTools.withRenderer(out) { renderer ->
            val bitmap = PdfTools.renderPage(renderer, 0, 1f)
            assertEquals(595, bitmap.width)
            var dark = 0
            for (y in 0 until bitmap.height step 2) for (x in 0 until bitmap.width step 2) if (Color.red(bitmap.getPixel(x, y)) < 200) dark++
            assertEquals(0, dark)
        }

        // 不带文字层时不应有文字。
        val plain = File(dir, "plain.pdf")
        PdfBuilder.build(context, listOf(PdfPageInput(jpeg, lines)), PageSize.FIT, false, null, plain)
        assertEquals("", pageTexts(plain).single())
    }

    @Test fun ocrReadsChineseAndEnglish() = runTest {
        val image = textImage(listOf("ScannerX Document 2026", "本地文档扫描工具"), File(dir, "ocr.jpg"))
        val lines = TextRecognizer.recognize(image)
        val text = lines.joinToString("\n") { it.text }
        assertTrue(text, text.contains("ScannerX"))
        assertTrue(text, text.contains("文档"))
        assertTrue(lines.all { it.left in 0f..1f && it.top in 0f..1f && it.width > 0 && it.height > 0 })
    }

    @Test fun extractTextFallsBackToOcrForScannedPages() = runTest {
        val image = textImage(listOf("Invoice Number 20261205"), File(dir, "scan.jpg"))
        val scanned = File(dir, "scanned.pdf")
        PdfBuilder.build(context, listOf(PdfPageInput(image)), PageSize.FIT, false, null, scanned)
        val merged = File(dir, "mixed.pdf")
        PdfTools.merge(listOf(samplePdf("typed", 1), scanned), merged)
        val text = PdfTools.extractText(merged)
        assertTrue(text, text.contains("typed page 1"))
        assertTrue(text, text.contains("20261205"))
    }

    @Test fun perspectiveCropAndRotationProduceExpectedGeometry() {
        // 左半红、右半蓝的图；裁出右半部分后应全是蓝色，再顺时针转 90° 后宽高互换。
        val source = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            drawColor(Color.RED)
            drawRect(200f, 0f, 400f, 200f, Paint().apply { color = Color.BLUE })
        }
        val rightHalf = Quad(Pt(0.5f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0.5f, 1f))
        val cropped = PageRenderer.render(source, rightHalf, 0, PageFilter.ORIGINAL)
        assertEquals(200, cropped.width)
        assertEquals(200, cropped.height)
        assertEquals(Color.BLUE, cropped.getPixel(100, 100))
        assertEquals(Color.BLUE, cropped.getPixel(8, 100))

        val rotated = PageRenderer.render(source, null, 1, PageFilter.ORIGINAL)
        assertEquals(200, rotated.width)
        assertEquals(400, rotated.height)
        // 顺时针旋转后，原来的左侧（红）在上方，右侧（蓝）在下方。
        assertEquals(Color.RED, rotated.getPixel(100, 50))
        assertEquals(Color.BLUE, rotated.getPixel(100, 350))
    }
}
