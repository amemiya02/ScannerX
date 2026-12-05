package app.scannerx.pdf

import androidx.annotation.StringRes
import app.scannerx.R

/** 面向用户的错误：携带字符串资源而不是写死的文案，由界面按当前语言取出。 */
class PdfException(@StringRes val messageRes: Int, vararg val args: Any) : Exception("PdfException($messageRes)")

object PageRanges {
    /**
     * 解析 "1-3, 5, 8-" 这样的页码范围，返回从 0 开始、去重并保持书写顺序的页索引。
     * 支持中英文逗号、顿号、空格分隔，以及 "8-" 表示到末页。
     */
    fun parse(text: String, pageCount: Int): List<Int> {
        val tokens = text.split(',', '，', '、', ' ', ';', '；').map(String::trim).filter(String::isNotEmpty)
        if (tokens.isEmpty()) throw PdfException(R.string.error_range_empty)
        val result = LinkedHashSet<Int>()
        for (token in tokens) {
            val parts = token.split('-', '–', '~', '～').map(String::trim)
            val (first, last) = when (parts.size) {
                1 -> parts[0].toIntOrNull() to parts[0].toIntOrNull()
                2 -> parts[0].toIntOrNull() to if (parts[1].isEmpty()) pageCount else parts[1].toIntOrNull()
                else -> null to null
            }
            if (first == null || last == null) throw PdfException(R.string.error_range_token, token)
            if (first < 1 || last > pageCount || first > last) throw PdfException(R.string.error_range_bounds, token, pageCount)
            for (page in first..last) result += page - 1
        }
        return result.toList()
    }
}
