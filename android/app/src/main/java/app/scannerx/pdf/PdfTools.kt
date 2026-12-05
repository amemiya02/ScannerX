package app.scannerx.pdf

import androidx.annotation.StringRes
import app.scannerx.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.scannerx.ocr.TextRecognizer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

enum class CompressionLevel(@StringRes val title: Int, @StringRes val detail: Int, val dpi: Int, val quality: Int) {
    LIGHT(R.string.level_light, R.string.level_light_detail, 150, 72),
    BALANCED(R.string.level_balanced, R.string.level_balanced_detail, 120, 55),
    STRONG(R.string.level_strong, R.string.level_strong_detail, 96, 40),
}

/** 页面整理中的一步：取源文件第 [sourceIndex] 页，并额外顺时针旋转 [quarterTurns] 次 90°。 */
data class PageEdit(val sourceIndex: Int, val quarterTurns: Int = 0)

class PdfInfo(val pageCount: Int, val locked: Boolean)

/**
 * PDF 工具集。渲染走系统的 [PdfRenderer]；结构性操作（合并、拆分、加解密、水印）
 * 走 PDFBox，保留原有的矢量内容与文字。所有函数都是阻塞的，需在后台线程调用。
 */
object PdfTools {
    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (!initialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            initialized = true
        }
    }

    fun open(file: File, password: String = ""): PDDocument = try {
        PDDocument.load(file, password, MemoryUsageSetting.setupMainMemoryOnly(64L * 1024 * 1024))
    } catch (e: InvalidPasswordException) {
        throw if (password.isEmpty()) PdfException(R.string.error_pdf_encrypted, file.name) else PdfException(R.string.error_wrong_password)
    } catch (e: java.io.IOException) {
        throw PdfException(R.string.error_pdf_open, file.name)
    }

    fun inspect(file: File): PdfInfo = try {
        open(file).use { PdfInfo(it.numberOfPages, false) }
    } catch (e: PdfException) {
        if (e.messageRes == R.string.error_pdf_encrypted) PdfInfo(0, true) else throw e
    }

    fun merge(inputs: List<File>, output: File) {
        if (inputs.isEmpty()) throw PdfException(R.string.error_add_files)
        val merger = PDFMergerUtility()
        inputs.forEach(merger::addSource)
        merger.destinationFileName = output.path
        try {
            merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly(128L * 1024 * 1024))
        } catch (e: InvalidPasswordException) {
            throw PdfException(R.string.error_some_encrypted)
        }
    }

    fun extract(input: File, pages: List<Int>, output: File) = reorganize(input, pages.map { PageEdit(it) }, output)

    fun splitAll(input: File, directory: File): List<File> = open(input).use { source ->
        val base = input.nameWithoutExtension
        val digits = source.numberOfPages.toString().length.coerceAtLeast(2)
        (0 until source.numberOfPages).map { index ->
            val file = File(directory, "$base-${(index + 1).toString().padStart(digits, '0')}.pdf")
            PDDocument().use { single ->
                single.importPage(source.getPage(index))
                single.save(file)
            }
            file
        }
    }

    fun reorganize(input: File, plan: List<PageEdit>, output: File) {
        if (plan.isEmpty()) throw PdfException(R.string.error_keep_one_page)
        open(input).use { source ->
            PDDocument().use { target ->
                for (edit in plan) {
                    if (edit.sourceIndex !in 0 until source.numberOfPages) throw PdfException(R.string.error_page_out_of_range)
                    val page = target.importPage(source.getPage(edit.sourceIndex))
                    page.rotation = (((page.rotation + edit.quarterTurns * 90) % 360) + 360) % 360
                }
                target.save(output)
            }
        }
    }

    fun encrypt(input: File, password: String, output: File) {
        if (password.isEmpty()) throw PdfException(R.string.error_enter_password)
        open(input).use { document ->
            val policy = StandardProtectionPolicy(password, password, AccessPermission())
            policy.encryptionKeyLength = 256
            policy.isPreferAES = true
            document.protect(policy)
            document.save(output)
        }
    }

    fun decrypt(input: File, password: String, output: File) {
        open(input, password).use { document ->
            document.isAllSecurityToBeRemoved = true
            document.save(output)
        }
    }

    /** 在每页内容之上平铺半透明斜向文字。原页面内容保持矢量不变。 */
    fun watermark(input: File, text: String, opacity: Float, output: File) {
        if (text.isBlank()) throw PdfException(R.string.error_enter_watermark)
        open(input).use { document ->
            val tile = watermarkTile(text.trim(), opacity)
            val image = LosslessFactory.createFromImage(document, tile)
            val tileWidth = tile.width / 2f
            val tileHeight = tile.height / 2f
            for (page in document.pages) {
                val box = page.mediaBox
                PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    var y = box.lowerLeftY
                    var row = 0
                    while (y < box.upperRightY) {
                        var x = box.lowerLeftX - if (row % 2 == 0) 0f else tileWidth / 2
                        while (x < box.upperRightX) {
                            stream.drawImage(image, x, y, tileWidth, tileHeight)
                            x += tileWidth
                        }
                        y += tileHeight
                        row++
                    }
                }
            }
            document.save(output)
        }
    }

    /** 用系统文字排版把水印画成透明位图（2x），这样任何语言的文字都能正确显示。 */
    private fun watermarkTile(text: String, opacity: Float): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.argb((opacity.coerceIn(0.02f, 1f) * 255).roundToInt(), 110, 115, 130)
        }
        val textWidth = paint.measureText(text)
        val angle = Math.toRadians(30.0)
        val width = ceil(textWidth * Math.cos(angle) + 150).toInt()
        val height = ceil(textWidth * Math.sin(angle) + 190).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            rotate(-30f, width / 2f, height / 2f)
            drawText(text, (width - textWidth) / 2f, height / 2f + paint.textSize / 3f, paint)
        }
        return bitmap
    }

    // MARK: 渲染（系统 PdfRenderer）

    inline fun <T> withRenderer(file: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            val renderer = try {
                PdfRenderer(descriptor)
            } catch (e: SecurityException) {
                throw PdfException(R.string.error_pdf_encrypted, file.name)
            } catch (e: java.io.IOException) {
                throw PdfException(R.string.error_pdf_open, file.name)
            }
            try {
                block(renderer)
            } finally {
                renderer.close()
            }
        }

    /** 把一页渲染为白底位图；[scale] 为每 PDF 点对应的像素数，最长边不超过 [maxDimension]。 */
    fun renderPage(renderer: PdfRenderer, index: Int, scale: Float, maxDimension: Int = 4000): Bitmap =
        renderer.openPage(index).use { page ->
            val limited = minOf(scale, maxDimension / max(page.width, page.height).toFloat())
            val bitmap = Bitmap.createBitmap(
                (page.width * limited).roundToInt().coerceAtLeast(1),
                (page.height * limited).roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            bitmap
        }

    /** 压缩：把每页栅格化为 JPEG 后重建 PDF。有损，文字将不可再选中。若结果不比原件小则保留原件。 */
    fun compress(input: File, level: CompressionLevel, output: File): Boolean {
        withRenderer(input) { renderer ->
            PDDocument().use { document ->
                for (index in 0 until renderer.pageCount) {
                    val (widthPt, heightPt) = renderer.openPage(index).use { it.width.toFloat() to it.height.toFloat() }
                    val bitmap = renderPage(renderer, index, level.dpi / 72f)
                    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, level.quality, it) }.toByteArray()
                    bitmap.recycle()
                    val page = PDPage(PDRectangle(widthPt, heightPt))
                    document.addPage(page)
                    val image = JPEGFactory.createFromStream(document, ByteArrayInputStream(bytes))
                    PDPageContentStream(document, page).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
                }
                document.save(output)
            }
        }
        if (output.length() >= input.length()) {
            input.copyTo(output, overwrite = true)
            return false
        }
        return true
    }

    fun toImages(input: File, directory: File, dpi: Int = 200): List<File> = withRenderer(input) { renderer ->
        val digits = renderer.pageCount.toString().length.coerceAtLeast(2)
        (0 until renderer.pageCount).map { index ->
            val bitmap = renderPage(renderer, index, dpi / 72f)
            val file = File(directory, "${input.nameWithoutExtension}-${(index + 1).toString().padStart(digits, '0')}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
            file
        }
    }

    /** 提取文字；没有文字层的页面（扫描件）自动改用设备端 OCR。 */
    suspend fun extractText(input: File): String {
        val texts = open(input).use { document ->
            val stripper = PDFTextStripper()
            (1..document.numberOfPages).map { number ->
                stripper.startPage = number
                stripper.endPage = number
                stripper.getText(document).trim()
            }.toMutableList()
        }
        if (texts.any(String::isEmpty)) {
            val descriptor = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(descriptor)
            try {
                for (index in texts.indices) {
                    if (texts[index].isNotEmpty()) continue
                    val bitmap = renderPage(renderer, index, 200 / 72f, 2600)
                    texts[index] = TextRecognizer.recognize(bitmap).joinToString("\n") { it.text }
                    bitmap.recycle()
                }
            } finally {
                renderer.close()
                descriptor.close()
            }
        }
        return texts.filter(String::isNotEmpty).joinToString("\n\n")
    }
}
