package app.scannerx.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import app.scannerx.data.PageFilter
import app.scannerx.data.Quad
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** 页面图像管线：解码（按需缩小）→ 透视矫正 → 旋转 → 滤镜 → JPEG。全部应在后台线程调用。 */
object PageRenderer {
    const val MAX_SOURCE_DIMENSION = 3200

    fun decode(context: Context, uri: Uri, maxDimension: Int? = MAX_SOURCE_DIMENSION): Bitmap =
        decode(ImageDecoder.createSource(context.contentResolver, uri), maxDimension)

    fun decode(file: File, maxDimension: Int? = null): Bitmap = decode(ImageDecoder.createSource(file), maxDimension)

    private fun decode(source: ImageDecoder.Source, maxDimension: Int?): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            val longest = max(info.size.width, info.size.height)
            if (maxDimension != null && longest > maxDimension) {
                val scale = maxDimension.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }

    fun render(source: Bitmap, quad: Quad?, quarterTurns: Int, filter: PageFilter): Bitmap {
        var bitmap = if (quad != null && !quad.isFull) perspective(source, quad) else source
        bitmap = rotate(bitmap, quarterTurns)
        if (filter != PageFilter.ORIGINAL) {
            if (!bitmap.isMutable || bitmap === source) bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            ImageOps.apply(filter, pixels, w, h)
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        }
        return bitmap
    }

    /** 用系统的 `Matrix.setPolyToPoly` 求四点透视变换，把四边形拉正为矩形。 */
    fun perspective(source: Bitmap, quad: Quad): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val p = quad.points.map { floatArrayOf(it.x * w, it.y * h) }
        fun distance(a: FloatArray, b: FloatArray) = hypot(a[0] - b[0], a[1] - b[1])
        val outW = max(distance(p[0], p[1]), distance(p[3], p[2])).roundToInt().coerceIn(1, MAX_SOURCE_DIMENSION)
        val outH = max(distance(p[0], p[3]), distance(p[1], p[2])).roundToInt().coerceIn(1, MAX_SOURCE_DIMENSION)
        val src = floatArrayOf(p[0][0], p[0][1], p[1][0], p[1][1], p[2][0], p[2][1], p[3][0], p[3][1])
        val dst = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return source
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return output
    }

    fun rotate(bitmap: Bitmap, quarterTurns: Int): Bitmap {
        val turns = ((quarterTurns % 4) + 4) % 4
        if (turns == 0) return bitmap
        val matrix = Matrix().apply { postRotate(90f * turns) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** 先写临时文件再改名，保证读者永远看不到半张图。 */
    fun writeJpeg(bitmap: Bitmap, file: File, quality: Int) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    fun renderToFile(source: File, target: File, quad: Quad?, quarterTurns: Int, filter: PageFilter) {
        val identity = (quad == null || quad.isFull) && quarterTurns % 4 == 0 && filter == PageFilter.ORIGINAL
        if (identity) {
            // 没有任何编辑时直接复制，避免二次有损压缩。
            val temp = File(target.parentFile, "${target.name}.tmp")
            source.copyTo(temp, overwrite = true)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            return
        }
        writeJpeg(render(decode(source), quad, quarterTurns, filter), target, 88)
    }
}
