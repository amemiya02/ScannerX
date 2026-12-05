package app.scannerx.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import app.scannerx.R
import app.scannerx.pdf.PdfException

fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ScannerX", text))
    Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show()
}

fun Context.toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

fun Context.toast(@StringRes message: Int) {
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

/** 面向用户的错误文案：[PdfException] 自带资源，其余异常用 [fallback]。 */
fun Throwable.userMessage(context: Context, @StringRes fallback: Int): String =
    if (this is PdfException) context.getString(messageRes, *args) else context.getString(fallback)
