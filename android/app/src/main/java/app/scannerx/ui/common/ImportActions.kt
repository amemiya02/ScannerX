package app.scannerx.ui.common

import app.scannerx.R
import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import app.scannerx.data.PageFilter
import app.scannerx.repository
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ImportActions(val scan: () -> Unit, val camera: () -> Unit, val gallery: () -> Unit, val files: () -> Unit)

/**
 * 导入入口：系统文档扫描器（ML Kit，自动找边、矫正）、系统相机、系统照片选择器、系统文件选择器。
 * 扫描器依赖 Google Play 服务；设备上没有或启动失败时退回系统相机，拍完后可手动裁剪。
 * [documentId] 非空时把页面追加到该文档，否则新建文档；完成后回调文档 ID。
 */
@Composable
fun rememberImportActions(documentId: String?, onImported: (String) -> Unit): ImportActions {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val repository = context.repository
    val currentOnImported by rememberUpdatedState(onImported)
    val currentDocumentId by rememberUpdatedState(documentId)

    fun import(uris: List<Uri>, filter: PageFilter?) {
        if (uris.isEmpty()) return
        repository.scope.launch {
            val chosen = filter ?: repository.settings.flow.first().importFilter
            val id = runCatching { repository.importImages(uris, currentDocumentId, filter = chosen) }.getOrNull()
            if (id != null) launch(kotlinx.coroutines.Dispatchers.Main) { currentOnImported(id) }
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pages = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty()
            // 扫描器已完成裁剪与增强，这里按原图保存。
            import(pages.map { it.imageUri }, PageFilter.ORIGINAL)
        }
    }
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val path = pendingPhoto
        pendingPhoto = null
        if (saved && path != null) import(listOf(Uri.fromFile(File(path))), null)
    }
    fun openCamera() {
        val file = File(repository.workspace.newDirectory(), "photo.jpg")
        pendingPhoto = file.path
        runCatching { cameraLauncher.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file)) }
            .onFailure { context.toast(R.string.error_no_camera) }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> import(uris, null) }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        repository.scope.launch {
            val (pdfs, images) = uris.partition { context.contentResolver.getType(it) == "application/pdf" }
            var last: String? = null
            if (images.isNotEmpty()) {
                last = runCatching { repository.importImages(images, currentDocumentId, filter = repository.settings.flow.first().importFilter) }.getOrNull()
            }
            for (uri in pdfs) {
                runCatching {
                    val file = repository.copyToWorkspace(uri, context.getString(R.string.default_file_name) + ".pdf")
                    repository.importPdf(file, file.nameWithoutExtension)
                }.onSuccess { if (it != null) last = it }.onFailure { error ->
                    launch(kotlinx.coroutines.Dispatchers.Main) { context.toast(error.userMessage(context, R.string.error_import_failed)) }
                }
            }
            last?.let { id -> launch(kotlinx.coroutines.Dispatchers.Main) { currentOnImported(id) } }
        }
    }

    return remember {
        ImportActions(
            scan = {
                val options = GmsDocumentScannerOptions.Builder()
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setGalleryImportAllowed(true)
                    .build()
                val host = activity
                if (host != null) {
                    GmsDocumentScanning.getClient(options).getStartScanIntent(host)
                        .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                        .addOnFailureListener { openCamera() }
                } else {
                    openCamera()
                }
            },
            camera = { openCamera() },
            gallery = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            files = { fileLauncher.launch(arrayOf("application/pdf", "image/*")) },
        )
    }
}
