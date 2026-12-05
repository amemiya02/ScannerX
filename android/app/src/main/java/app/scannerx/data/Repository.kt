package app.scannerx.data

import app.scannerx.pdf.PdfException
import android.text.format.DateUtils
import androidx.annotation.StringRes
import app.scannerx.R
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.scannerx.imaging.PageRenderer
import app.scannerx.ocr.TextRecognizer
import app.scannerx.pdf.PageSize
import app.scannerx.pdf.PdfBuilder
import app.scannerx.pdf.PdfPageInput
import app.scannerx.pdf.PdfTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 长任务的进度，用于全局的处理中浮层。 */
data class Progress(@StringRes val title: Int, val done: Int, val total: Int)

class Repository(
    private val context: Context,
    private val dao: ScanDao,
    val store: PageStore,
    val workspace: Workspace,
    val settings: SettingsStore,
) {
    /** 应用级作用域：导入、渲染、OCR 不随界面销毁而中断。 */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val progress = MutableStateFlow<Progress?>(null)
    /** 正在识别文字的文档 ID。 */
    val recognizing = MutableStateFlow<Set<String>>(emptySet())
    private val ocrMutex = Mutex()

    fun documents(): Flow<List<DocumentWithPages>> = dao.observeDocuments()
    fun document(id: String): Flow<DocumentWithPages?> = dao.observeDocument(id)
    suspend fun documentNow(id: String): DocumentWithPages? = dao.document(id)
    suspend fun documentsCount(): Int = dao.documentCount()
    suspend fun pageNow(id: String): PageEntity? = dao.page(id)

    // MARK: 创建与导入

    private fun defaultTitle(): String {
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME
        return context.getString(R.string.default_title, DateUtils.formatDateTime(context, System.currentTimeMillis(), flags))
    }

    suspend fun createDocument(title: String? = null): String {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.insert(DocumentEntity(id, title?.takeIf(String::isNotBlank) ?: defaultTitle(), now, now))
        return id
    }

    /**
     * 把一组图片导入为页面。[documentId] 为空时新建文档。返回文档 ID；
     * 一张都没导入成功且文档是新建的，则删除空文档并返回 null。
     */
    suspend fun importImages(uris: List<Uri>, documentId: String? = null, title: String? = null, filter: PageFilter = PageFilter.ORIGINAL): String? =
        importBitmaps(uris.size, documentId, title, filter) { index -> PageRenderer.decode(context, uris[index]) }

    suspend fun importBitmaps(
        count: Int,
        documentId: String? = null,
        title: String? = null,
        filter: PageFilter = PageFilter.ORIGINAL,
        load: suspend (Int) -> Bitmap,
    ): String? = withContext(Dispatchers.Default) {
        if (count == 0) return@withContext documentId
        val id = documentId ?: createDocument(title)
        var added = 0
        try {
            for (index in 0 until count) {
                progress.value = Progress(R.string.progress_processing, index, count)
                val bitmap = runCatching { load(index) }.getOrNull() ?: continue
                val pageId = UUID.randomUUID().toString()
                val source = store.source(id, pageId)
                PageRenderer.writeJpeg(bitmap, source, 92)
                if (filter == PageFilter.ORIGINAL) {
                    PageRenderer.renderToFile(source, store.rendered(id, pageId), null, 0, filter)
                } else {
                    PageRenderer.writeJpeg(PageRenderer.render(bitmap, null, 0, filter), store.rendered(id, pageId), 88)
                }
                bitmap.recycle()
                dao.insert(PageEntity(pageId, id, dao.maxPosition(id) + 1, filter.name, 0, null, null, null, 0))
                added++
            }
        } finally {
            progress.value = null
        }
        if (added == 0 && documentId == null) {
            deleteDocument(id)
            return@withContext null
        }
        dao.touch(id, System.currentTimeMillis())
        if (settings.flow.first().autoOcr) recognize(id)
        id
    }

    /** 把 PDF 的每一页栅格化（200 dpi）后导入为一个新文档。 */
    suspend fun importPdf(file: File, title: String): String? = withContext(Dispatchers.Default) {
        PdfTools.withRenderer(file) { renderer ->
            importBitmaps(renderer.pageCount, title = title) { index -> PdfTools.renderPage(renderer, index, 200 / 72f, PageRenderer.MAX_SOURCE_DIMENSION) }
        }
    }

    /** 把内容 URI 复制到工作目录，返回本地文件。 */
    suspend fun copyToWorkspace(uri: Uri, fallbackName: String): File = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: fallbackName
        val file = File(workspace.newDirectory(), Workspace.sanitize(name))
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use(input::copyTo) }
            ?: throw PdfException(R.string.error_read_file)
        file
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /** 在全局浮层下执行一个短任务。 */
    suspend fun <T> busy(@StringRes title: Int, block: suspend () -> T): T {
        progress.value = Progress(title, 0, 1)
        try {
            return block()
        } finally {
            progress.value = null
        }
    }

    // MARK: 编辑

    suspend fun updatePage(pageId: String, quad: Quad?, quarterTurns: Int, filter: PageFilter) = withContext(Dispatchers.Default) {
        val page = dao.page(pageId) ?: return@withContext
        val geometryChanged = quad != page.pageQuad || quarterTurns != page.quarterTurns
        PageRenderer.renderToFile(store.source(page), store.rendered(page), quad, quarterTurns, filter)
        dao.update(
            page.copy(
                quad = quad?.takeUnless(Quad::isFull)?.encode(),
                quarterTurns = ((quarterTurns % 4) + 4) % 4,
                filter = filter.name,
                revision = page.revision + 1,
                text = if (geometryChanged) null else page.text,
                lines = if (geometryChanged) null else page.lines,
            ),
        )
        dao.touch(page.documentId, System.currentTimeMillis())
        if (geometryChanged && settings.flow.first().autoOcr) recognize(page.documentId)
    }

    suspend fun rename(documentId: String, title: String) {
        if (title.isNotBlank()) dao.rename(documentId, title.trim(), System.currentTimeMillis())
    }

    suspend fun reorder(documentId: String, pageIds: List<String>) {
        dao.reorder(pageIds)
        dao.touch(documentId, System.currentTimeMillis())
    }

    suspend fun deletePage(pageId: String) = withContext(Dispatchers.IO) {
        val page = dao.page(pageId) ?: return@withContext
        dao.deletePage(pageId)
        store.removePage(page)
        dao.document(page.documentId)?.let { reorder(page.documentId, it.ordered.map(PageEntity::id)) }
    }

    suspend fun deleteDocument(documentId: String) = withContext(Dispatchers.IO) {
        dao.deleteDocument(documentId)
        store.removeDocument(documentId)
    }

    // MARK: 文字识别

    fun recognize(documentId: String, force: Boolean = false) {
        scope.launch {
            recognizing.update { it + documentId }
            try {
                ocrMutex.withLock {
                    val pages = dao.document(documentId)?.ordered.orEmpty()
                    for (page in pages) {
                        if (page.text != null && !force) continue
                        val lines = runCatching { TextRecognizer.recognize(store.rendered(page)) }
                            .onFailure { android.util.Log.w("ScannerX", "Text recognition failed", it) }
                            .getOrNull() ?: continue
                        // 带上 revision：识别期间页面若被重新裁剪，旧结果不会写回。
                        dao.setText(page.id, page.revision, lines.joinToString("\n") { it.text }, Json.encodeToString(lines))
                    }
                }
            } finally {
                recognizing.update { it - documentId }
            }
        }
    }

    // MARK: 导出

    suspend fun exportPdf(documentId: String, quality: ExportQuality, pageSize: PageSize, searchable: Boolean): File = withContext(Dispatchers.Default) {
        val document = dao.document(documentId) ?: throw PdfException(R.string.error_document_missing)
        val directory = workspace.newDirectory()
        val inputs = document.ordered.mapIndexed { index, page ->
            PdfPageInput(exportImage(page, quality, File(directory, ".page-$index.jpg")), if (searchable) page.textLines else emptyList())
        }
        val output = File(directory, Workspace.sanitize(document.document.title) + ".pdf")
        PdfTools.init(context)
        PdfBuilder.build(context, inputs, pageSize, searchable, document.document.title, output)
        directory.listFiles { file -> file.name.startsWith(".page-") }?.forEach(File::delete)
        output
    }

    suspend fun exportImages(documentId: String, quality: ExportQuality): List<File> = withContext(Dispatchers.Default) {
        val document = dao.document(documentId) ?: return@withContext emptyList()
        val directory = workspace.newDirectory()
        val base = Workspace.sanitize(document.document.title)
        document.ordered.mapIndexed { index, page ->
            val target = File(directory, "$base-${(index + 1).toString().padStart(2, '0')}.jpg")
            val exported = exportImage(page, quality, target)
            if (exported != target) exported.copyTo(target, overwrite = true)
            target
        }
    }

    suspend fun exportText(documentId: String): File = withContext(Dispatchers.IO) {
        val document = dao.document(documentId) ?: throw PdfException(R.string.error_document_missing)
        File(workspace.newDirectory(), Workspace.sanitize(document.document.title) + ".txt").apply { writeText(document.fullText) }
    }

    /** 原始画质直接复用成品文件；其余档位缩小并重新压缩到 [scratch]。 */
    private fun exportImage(page: PageEntity, quality: ExportQuality, scratch: File): File {
        val rendered = store.rendered(page)
        val max = quality.maxDimension ?: return rendered
        val bitmap = PageRenderer.decode(rendered, max)
        PageRenderer.writeJpeg(bitmap, scratch, quality.jpegQuality)
        bitmap.recycle()
        return scratch
    }
}
