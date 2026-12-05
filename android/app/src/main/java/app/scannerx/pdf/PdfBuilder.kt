package app.scannerx.pdf

import androidx.annotation.StringRes
import app.scannerx.R
import android.content.Context
import android.graphics.BitmapFactory
import app.scannerx.data.TextLine
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale

enum class PageSize(@StringRes val title: Int) { FIT(R.string.page_size_fit), A4(R.string.page_size_a4), LETTER(R.string.page_size_letter) }

class PdfPageInput(val jpeg: File, val lines: List<TextLine> = emptyList())

/**
 * 由页面 JPEG 生成 PDF。JPEG 数据原样嵌入（不重新编码）；可搜索文字层用
 * 渲染模式 3（不可见）和一个不含字形的 CID 字体写入，任何语言都能被搜索和复制。
 */
object PdfBuilder {
    private const val A4_WIDTH = 595.28f
    private const val A4_HEIGHT = 841.89f
    private val fontKey = COSName.getPDFName("FGL")

    fun build(context: Context, pages: List<PdfPageInput>, pageSize: PageSize, searchable: Boolean, title: String?, output: File) {
        if (pages.isEmpty()) throw PdfException(R.string.error_no_pages)
        PDDocument().use { document ->
            title?.let { document.documentInformation.title = it }
            document.documentInformation.creator = "ScannerX"
            val font = if (searchable && pages.any { it.lines.isNotEmpty() }) glyphlessFont(context, document) else null
            for (input in pages) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(input.jpeg.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) continue
                val (pageRect, imageRect) = layout(bounds.outWidth.toFloat(), bounds.outHeight.toFloat(), pageSize)
                val page = PDPage(pageRect)
                document.addPage(page)
                val image = input.jpeg.inputStream().use { JPEGFactory.createFromStream(document, it) }
                PDPageContentStream(document, page).use { stream ->
                    stream.drawImage(image, imageRect[0], imageRect[1], imageRect[2], imageRect[3])
                    if (font != null && input.lines.isNotEmpty()) {
                        val resources = page.resources.cosObject
                        val fonts = resources.getDictionaryObject(COSName.FONT) as? COSDictionary
                            ?: COSDictionary().also { resources.setItem(COSName.FONT, it) }
                        fonts.setItem(fontKey, font)
                        @Suppress("DEPRECATION")
                        stream.appendRawCommands(textLayer(input.lines, imageRect))
                    }
                }
            }
            if (document.numberOfPages == 0) throw PdfException(R.string.error_no_pages)
            document.save(output)
        }
    }

    /** 返回页面尺寸与图像在页面内的矩形 [x, y, w, h]（PDF 坐标，原点左下）。 */
    private fun layout(width: Float, height: Float, pageSize: PageSize): Pair<PDRectangle, FloatArray> {
        val landscape = width > height
        if (pageSize == PageSize.FIT) {
            val w = if (landscape) A4_HEIGHT else A4_WIDTH
            val h = w * height / width
            return PDRectangle(w, h) to floatArrayOf(0f, 0f, w, h)
        }
        val (shortSide, longSide) = if (pageSize == PageSize.A4) A4_WIDTH to A4_HEIGHT else 612f to 792f
        val pw = if (landscape) longSide else shortSide
        val ph = if (landscape) shortSide else longSide
        val scale = minOf(pw / width, ph / height)
        val w = width * scale
        val h = height * scale
        return PDRectangle(pw, ph) to floatArrayOf((pw - w) / 2, (ph - h) / 2, w, h)
    }

    private fun textLayer(lines: List<TextLine>, rect: FloatArray): String {
        val out = StringBuilder("q\nBT\n3 Tr\n")
        for (line in lines) {
            val units = line.text.length // UTF-16 码元数；字体里每个码元宽 0.5em
            if (units == 0) continue
            val boxWidth = line.width * rect[2]
            val boxHeight = line.height * rect[3]
            if (boxWidth <= 0 || boxHeight <= 0) continue
            val x = rect[0] + line.left * rect[2]
            val baseline = rect[1] + rect[3] - (line.top + line.height) * rect[3] + boxHeight * 0.2f
            val fontSize = boxHeight
            val stretch = boxWidth / (units * 0.5f * fontSize) * 100f
            val hex = buildString {
                for (ch in line.text) append(String.format(Locale.US, "%04X", ch.code))
            }
            out.append(String.format(Locale.US, "/FGL %.2f Tf\n%.2f Tz\n1 0 0 1 %.2f %.2f Tm\n<%s> Tj\n", fontSize, stretch, x, baseline, hex))
        }
        out.append("ET\nQ\n")
        return out.toString()
    }

    /** 与 Tesseract 的可搜索 PDF 相同的做法：Type0 / Identity-H 字体，所有 CID 映射到同一个空字形。 */
    private fun glyphlessFont(context: Context, document: PDDocument): COSDictionary {
        val ttf = context.assets.open("glyphless.ttf").use { it.readBytes() }
        val fontFile = PDStream(document, ByteArrayInputStream(ttf), COSName.FLATE_DECODE)
        fontFile.cosObject.setInt(COSName.LENGTH1, ttf.size)

        val descriptor = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT_DESC)
            setName(COSName.FONT_NAME, "GlyphLessFont")
            setInt(COSName.FLAGS, 5)
            setItem(COSName.FONT_BBOX, COSArray().apply { listOf(0, 0, 500, 1000).forEach { add(COSInteger.get(it.toLong())) } })
            setInt(COSName.ITALIC_ANGLE, 0)
            setInt(COSName.ASCENT, 1000)
            setInt(COSName.DESCENT, -1)
            setInt(COSName.CAP_HEIGHT, 1000)
            setInt(COSName.STEM_V, 80)
            setItem(COSName.FONT_FILE2, fontFile)
        }
        val systemInfo = COSDictionary().apply {
            setString(COSName.REGISTRY, "Adobe")
            setString(COSName.ORDERING, "Identity")
            setInt(COSName.SUPPLEMENT, 0)
        }
        val cidToGid = PDStream(document, ByteArrayInputStream(ByteArray(131072)), COSName.FLATE_DECODE)
        val descendant = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT)
            setItem(COSName.SUBTYPE, COSName.CID_FONT_TYPE2)
            setName(COSName.BASE_FONT, "GlyphLessFont")
            setItem(COSName.CIDSYSTEMINFO, systemInfo)
            setItem(COSName.FONT_DESC, descriptor)
            setInt(COSName.DW, 500)
            setItem(COSName.CID_TO_GID_MAP, cidToGid)
        }
        val cmap = """
            /CIDInit /ProcSet findresource begin
            12 dict begin
            begincmap
            /CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def
            /CMapName /Adobe-Identify-UCS def
            /CMapType 2 def
            1 begincodespacerange
            <0000> <FFFF>
            endcodespacerange
            1 beginbfrange
            <0000> <FFFF> <0000>
            endbfrange
            endcmap
            CMapName currentdict /CMap defineresource pop
            end
            end
        """.trimIndent()
        val toUnicode = PDStream(document, ByteArrayInputStream(cmap.toByteArray(Charsets.US_ASCII)), COSName.FLATE_DECODE)
        return COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT)
            setItem(COSName.SUBTYPE, COSName.TYPE0)
            setName(COSName.BASE_FONT, "GlyphLessFont")
            setItem(COSName.ENCODING, COSName.IDENTITY_H)
            setItem(COSName.DESCENDANT_FONTS, COSArray().apply { add(descendant) })
            setItem(COSName.TO_UNICODE, toUnicode)
        }
    }
}
