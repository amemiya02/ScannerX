package app.scannerx.ocr

import android.graphics.Bitmap
import app.scannerx.data.TextLine
import app.scannerx.imaging.PageRenderer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** ML Kit 设备端文字识别（中文 + 拉丁文字，模型随应用打包，不联网）。 */
object TextRecognizer {
    private val client by lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }

    suspend fun recognize(file: File): List<TextLine> = recognize(PageRenderer.decode(file, 2600))

    suspend fun recognize(bitmap: Bitmap): List<TextLine> = suspendCancellableCoroutine { continuation ->
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        client.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val lines = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    if (line.text.isBlank()) return@mapNotNull null
                    TextLine(line.text, box.left / w, box.top / h, box.width() / w, box.height() / h)
                }
                continuation.resume(lines)
            }
            .addOnFailureListener { continuation.resumeWithException(it) }
    }
}
