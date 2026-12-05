package app.scannerx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/** 演示用：生成几份像真实扫描件的示例文档，方便检查界面。 */
object SampleSeeder {
    private class Sample(val title: Int, val pages: List<Int>)

    private val samples = listOf(
        Sample(R.string.sample_report_title, listOf(R.string.sample_report_p1, R.string.sample_report_p2, R.string.sample_report_p3)),
        Sample(R.string.sample_lease_title, listOf(R.string.sample_lease_p1, R.string.sample_lease_p2)),
        Sample(R.string.sample_meeting_title, listOf(R.string.sample_meeting_p1)),
        Sample(R.string.sample_receipt_title, listOf(R.string.sample_receipt_p1)),
        Sample(R.string.sample_checkup_title, listOf(R.string.sample_checkup_p1, R.string.sample_checkup_p2)),
    )

    suspend fun seed(context: Context) {
        val repository = context.repository
        if (repository.documentsCount() > 0) return
        for (sample in samples.reversed()) {
            repository.importBitmaps(sample.pages.size, title = context.getString(sample.title)) { index ->
                page(context.getString(sample.pages[index]).split("\n"), index == 0)
            }
        }
    }

    private fun page(lines: List<String>, first: Boolean): Bitmap {
        val width = 1240
        val height = 1754
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(253, 253, 251))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 36, 44) }
        var y = 190f
        lines.forEachIndexed { index, raw ->
            val heading = index == 0 && first
            // 以 "# " 开头的行是小节标题。
            val section = !heading && raw.startsWith("# ")
            val line = raw.removePrefix("# ")
            paint.typeface = Typeface.create(Typeface.DEFAULT, if (heading || section) Typeface.BOLD else Typeface.NORMAL)
            paint.textSize = if (heading) 64f else if (section) 42f else 36f
            if (section) y += 26f
            canvas.drawText(line, 120f, y, paint)
            y += if (heading) 130f else 78f
            if (heading) {
                paint.strokeWidth = 3f
                canvas.drawLine(120f, y - 70f, width - 120f, y - 70f, paint)
            }
        }
        return bitmap
    }
}
