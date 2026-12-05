package app.scannerx.imaging

import app.scannerx.data.PageFilter
import kotlin.math.max
import kotlin.math.min

/** 纯 Kotlin 的像素级滤镜（ARGB_8888 整型数组），不依赖 Android，可在 JVM 上单测。 */
object ImageOps {
    fun apply(filter: PageFilter, pixels: IntArray, width: Int, height: Int) {
        when (filter) {
            PageFilter.ORIGINAL -> Unit
            PageFilter.ENHANCE -> enhance(pixels, width, height, gray = false)
            PageFilter.GRAYSCALE -> enhance(pixels, width, height, gray = true)
            PageFilter.MONO -> mono(pixels, width, height)
        }
    }

    private fun luminance(c: Int): Int = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8

    /**
     * 纸张背景亮度图：分块取最大亮度（细的深色笔画被抹掉），再做两次 3×3 平滑。
     * 用它去除光照不均和阴影。
     */
    class Background(private val grid: FloatArray, private val gw: Int, private val gh: Int, private val block: Int) {
        fun at(x: Int, y: Int): Float {
            val fx = ((x + 0.5f) / block - 0.5f).coerceIn(0f, gw - 1f)
            val fy = ((y + 0.5f) / block - 0.5f).coerceIn(0f, gh - 1f)
            val x0 = fx.toInt()
            val y0 = fy.toInt()
            val x1 = min(x0 + 1, gw - 1)
            val y1 = min(y0 + 1, gh - 1)
            val tx = fx - x0
            val ty = fy - y0
            val top = grid[y0 * gw + x0] * (1 - tx) + grid[y0 * gw + x1] * tx
            val bottom = grid[y1 * gw + x0] * (1 - tx) + grid[y1 * gw + x1] * tx
            return top * (1 - ty) + bottom * ty
        }
    }

    fun background(pixels: IntArray, width: Int, height: Int): Background {
        val block = max(8, max(width, height) / 64)
        val gw = (width + block - 1) / block
        val gh = (height + block - 1) / block
        var grid = FloatArray(gw * gh)
        for (y in 0 until height) {
            val row = (y / block) * gw
            val offset = y * width
            for (x in 0 until width) {
                val l = luminance(pixels[offset + x]).toFloat()
                val i = row + x / block
                if (l > grid[i]) grid[i] = l
            }
        }
        repeat(2) {
            val next = FloatArray(grid.size)
            for (y in 0 until gh) for (x in 0 until gw) {
                var sum = 0f
                var count = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx
                    val yy = y + dy
                    if (xx in 0 until gw && yy in 0 until gh) {
                        sum += grid[yy * gw + xx]
                        count++
                    }
                }
                next[y * gw + x] = sum / count
            }
            grid = next
        }
        return Background(grid, gw, gh, block)
    }

    /** 文档增强：按背景亮度归一化（提亮纸张、去阴影），再略微提高对比度。 */
    private fun enhance(pixels: IntArray, width: Int, height: Int, gray: Boolean) {
        val background = background(pixels, width, height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                val c = pixels[offset + x]
                val gain = min(2.2f, 248f / max(background.at(x, y), 48f))
                var r = ((c shr 16) and 0xFF) * gain
                var g = ((c shr 8) and 0xFF) * gain
                var b = (c and 0xFF) * gain
                if (gray) {
                    val l = (r * 77 + g * 150 + b * 29) / 256f
                    r = l; g = l; b = l
                }
                pixels[offset + x] = (0xFF shl 24) or (curve(r) shl 16) or (curve(g) shl 8) or curve(b)
            }
        }
    }

    private fun curve(v: Float): Int = ((v - 128f) * 1.18f + 128f).toInt().coerceIn(0, 255)

    /** 自适应黑白：亮度除以背景后拉伸色阶，0.55 以下压黑、0.9 以上推白，中间保留抗锯齿过渡。 */
    private fun mono(pixels: IntArray, width: Int, height: Int) {
        val background = background(pixels, width, height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                val ratio = luminance(pixels[offset + x]) / max(background.at(x, y), 1f)
                val v = ((ratio - 0.55f) / 0.35f * 255f).toInt().coerceIn(0, 255)
                pixels[offset + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
    }
}
