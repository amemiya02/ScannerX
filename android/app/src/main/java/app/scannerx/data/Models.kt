package app.scannerx.data

import androidx.annotation.StringRes
import app.scannerx.R
import kotlinx.serialization.Serializable
import kotlin.math.abs

data class Pt(val x: Float, val y: Float)

/** 归一化四边形（0..1），原点在图像左上角，描述文档在原图中的位置。 */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {
    /** 顺时针顺序：左上、右上、右下、左下。 */
    val points: List<Pt> get() = listOf(tl, tr, br, bl)

    val isFull: Boolean
        get() = points.zip(FULL.points).all { (a, b) -> abs(a.x - b.x) < 0.002f && abs(a.y - b.y) < 0.002f }

    /** 鞋带公式；满幅为 1。 */
    val area: Float
        get() {
            val p = points
            var sum = 0f
            for (i in 0 until 4) {
                val a = p[i]
                val b = p[(i + 1) % 4]
                sum += a.x * b.y - b.x * a.y
            }
            return abs(sum) / 2f
        }

    val isConvex: Boolean
        get() {
            val p = points
            var sign = 0f
            for (i in 0 until 4) {
                val a = p[i]
                val b = p[(i + 1) % 4]
                val c = p[(i + 2) % 4]
                val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
                if (abs(cross) < 1e-7f) return false
                if (sign == 0f) sign = cross else if ((cross > 0) != (sign > 0)) return false
            }
            return true
        }

    fun clamped(): Quad {
        fun c(p: Pt) = Pt(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))
        return Quad(c(tl), c(tr), c(br), c(bl))
    }

    /** 图像顺时针旋转 90° 后，同一个四边形在新坐标系中的表示。 */
    fun rotatedClockwise(): Quad {
        fun r(p: Pt) = Pt(1f - p.y, p.x)
        return Quad(r(bl), r(tl), r(tr), r(br))
    }

    fun rotated(quarterTurns: Int): Quad {
        var quad = this
        repeat(((quarterTurns % 4) + 4) % 4) { quad = quad.rotatedClockwise() }
        return quad
    }

    fun with(index: Int, p: Pt): Quad = when (index) {
        0 -> copy(tl = p)
        1 -> copy(tr = p)
        2 -> copy(br = p)
        else -> copy(bl = p)
    }

    fun encode(): String = points.joinToString(";") { "${it.x},${it.y}" }

    companion object {
        val FULL = Quad(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))

        fun decode(value: String?): Quad? {
            val parts = value?.split(";")?.mapNotNull { pair ->
                val xy = pair.split(",").mapNotNull(String::toFloatOrNull)
                if (xy.size == 2) Pt(xy[0], xy[1]) else null
            } ?: return null
            return if (parts.size == 4) Quad(parts[0], parts[1], parts[2], parts[3]) else null
        }
    }
}

enum class PageFilter(@StringRes val title: Int) {
    ORIGINAL(R.string.filter_original),
    ENHANCE(R.string.filter_enhance),
    GRAYSCALE(R.string.filter_grayscale),
    MONO(R.string.filter_mono);

    companion object {
        fun of(name: String?): PageFilter = entries.firstOrNull { it.name == name } ?: ORIGINAL
    }
}

/** OCR 识别出的一行文字，坐标为归一化值，原点在左上角。 */
@Serializable
data class TextLine(val text: String, val left: Float, val top: Float, val width: Float, val height: Float)

/** 把 [moving] 中的元素整体移动到 [before] 之前（`null` 表示末尾），保持它们的相对顺序。 */
fun <T> List<T>.moved(moving: Set<T>, before: T?): List<T> {
    val picked = filter { it in moving }
    val rest = filterNot { it in moving }
    val index = before?.let(rest::indexOf)?.takeIf { it >= 0 } ?: rest.size
    return rest.subList(0, index) + picked + rest.subList(index, rest.size)
}
