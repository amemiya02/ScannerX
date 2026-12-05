package app.scannerx.ui.toolbox

import app.scannerx.ui.common.userMessage
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.scannerx.R
import android.app.Application
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.scannerx.data.ExportQuality
import app.scannerx.data.Workspace
import app.scannerx.imaging.PageRenderer
import app.scannerx.pdf.CompressionLevel
import app.scannerx.pdf.PageEdit
import app.scannerx.pdf.PageRanges
import app.scannerx.pdf.PageSize
import app.scannerx.pdf.PdfBuilder
import app.scannerx.pdf.PdfException
import app.scannerx.pdf.PdfPageInput
import app.scannerx.pdf.PdfTools
import app.scannerx.repository
import app.scannerx.ui.common.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class InputFile(val id: String, val file: File, val size: Long, val pageCount: Int, val locked: Boolean) {
    val name: String get() = file.name
}

/** 页面整理里的一页：来自源文件第 [sourceIndex] 页，额外旋转 [quarterTurns] 次。 */
data class OrganizerPage(val key: String, val sourceIndex: Int, val quarterTurns: Int = 0)

sealed interface ToolResult {
    data class Files(val files: List<File>, val note: String?) : ToolResult
    data class Text(val text: String) : ToolResult
}

class ToolViewModel(application: Application, val tool: Tool) : AndroidViewModel(application) {
    private val repository = application.repository
    private val app: Application get() = getApplication()

    var inputs by mutableStateOf(emptyList<InputFile>())
        private set
    var running by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var result by mutableStateOf<ToolResult?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    // 各工具的选项
    var splitEachPage by mutableStateOf(false)
    var range by mutableStateOf("")
    var level by mutableStateOf(CompressionLevel.BALANCED)
    var password by mutableStateOf("")
    var watermarkText by mutableStateOf("")
    var watermarkOpacity by mutableFloatStateOf(0.18f)
    var organizerPages by mutableStateOf(emptyList<OrganizerPage>())
    var selection by mutableStateOf(emptySet<String>())

    val canRun: Boolean
        get() = !running && when (tool) {
            Tool.MERGE -> inputs.size >= 2
            Tool.SPLIT -> inputs.isNotEmpty() && (splitEachPage || range.isNotBlank())
            Tool.ORGANIZE -> organizerPages.isNotEmpty()
            Tool.ENCRYPT, Tool.DECRYPT -> inputs.isNotEmpty() && password.isNotEmpty()
            Tool.WATERMARK -> inputs.isNotEmpty() && watermarkText.isNotBlank()
            else -> inputs.isNotEmpty()
        }

    fun addPdfs(uris: List<Uri>) = load {
        for (uri in uris) addPdf(repository.copyToWorkspace(uri, app.getString(R.string.default_file_name) + ".pdf"))
    }

    fun addDocument(documentId: String) = load {
        addPdf(repository.exportPdf(documentId, ExportQuality.HIGH, PageSize.FIT, searchable = true))
    }

    fun addImages(uris: List<Uri>) = load {
        val directory = repository.workspace.newDirectory()
        val added = uris.mapIndexedNotNull { index, uri ->
            runCatching {
                val file = File(directory, app.getString(R.string.tool_image_name, inputs.size + index + 1) + ".jpg")
                PageRenderer.writeJpeg(PageRenderer.decode(getApplication(), uri), file, 90)
                InputFile(UUID.randomUUID().toString(), file, file.length(), 1, false)
            }.getOrNull()
        }
        inputs = inputs + added
    }

    private suspend fun addPdf(file: File) {
        PdfTools.init(getApplication())
        val info = PdfTools.inspect(file)
        if (info.locked && tool != Tool.DECRYPT) throw PdfException(R.string.error_pdf_encrypted, file.name)
        val input = InputFile(UUID.randomUUID().toString(), file, file.length(), info.pageCount, info.locked)
        if (tool.multipleInputs) {
            inputs = inputs + input
        } else {
            inputs = listOf(input)
            if (tool == Tool.ORGANIZE) {
                closeRenderer()
                organizerPages = (0 until info.pageCount).map { OrganizerPage(UUID.randomUUID().toString(), it) }
                selection = emptySet()
            }
        }
    }

    private fun load(block: suspend () -> Unit) {
        viewModelScope.launch {
            loading = true
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                message = e.userMessage(app, R.string.error_read_file)
            } finally {
                loading = false
            }
        }
    }

    fun remove(id: String) {
        inputs = inputs.filterNot { it.id == id }
    }

    fun move(from: Int, to: Int) {
        inputs = inputs.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun reset() {
        result = null
        inputs = emptyList()
        organizerPages = emptyList()
        selection = emptySet()
        password = ""
        range = ""
        closeRenderer()
    }

    fun run() {
        if (!canRun) return
        viewModelScope.launch {
            running = true
            try {
                result = withContext(Dispatchers.Default) { execute() }
            } catch (e: PdfException) {
                message = e.userMessage(app, R.string.error_read_file)
            } catch (e: Exception) {
                message = app.getString(R.string.error_tool_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                running = false
            }
        }
    }

    private fun plural(@PluralsRes id: Int, count: Int) = app.resources.getQuantityString(id, count, count)

    private suspend fun execute(): ToolResult {
        PdfTools.init(getApplication())
        val directory = repository.workspace.newDirectory()
        val first = inputs.first()
        val base = first.file.nameWithoutExtension
        fun output(@StringRes suffix: Int) = File(directory, Workspace.sanitize("$base-${app.getString(suffix)}") + ".pdf")
        return when (tool) {
            Tool.MERGE -> output(R.string.tool_merge_suffix).let { out ->
                PdfTools.merge(inputs.map(InputFile::file), out)
                ToolResult.Files(listOf(out), app.getString(R.string.result_merged, inputs.size, inputs.sumOf(InputFile::pageCount)))
            }
            Tool.SPLIT -> if (splitEachPage) {
                val files = PdfTools.splitAll(first.file, directory)
                ToolResult.Files(files, plural(R.plurals.result_split, files.size))
            } else {
                val pages = PageRanges.parse(range, first.pageCount)
                output(R.string.tool_split_suffix).let { out ->
                    PdfTools.extract(first.file, pages, out)
                    ToolResult.Files(listOf(out), plural(R.plurals.result_extracted, pages.size))
                }
            }
            Tool.ORGANIZE -> output(R.string.tool_organize_suffix).let { out ->
                PdfTools.reorganize(first.file, organizerPages.map { PageEdit(it.sourceIndex, it.quarterTurns) }, out)
                ToolResult.Files(listOf(out), plural(R.plurals.total_pages, organizerPages.size))
            }
            Tool.COMPRESS -> output(R.string.tool_compress_suffix).let { out ->
                val smaller = PdfTools.compress(first.file, level, out)
                val note = if (smaller) {
                    val saved = 100 - out.length() * 100 / first.size.coerceAtLeast(1)
                    app.getString(R.string.result_compressed, formatBytes(first.size), formatBytes(out.length()), saved.toInt())
                } else {
                    app.getString(R.string.result_already_small)
                }
                ToolResult.Files(listOf(out), note)
            }
            Tool.ENCRYPT -> output(R.string.tool_encrypt_suffix).let { out ->
                PdfTools.encrypt(first.file, password, out)
                ToolResult.Files(listOf(out), app.getString(R.string.result_encrypted))
            }
            Tool.DECRYPT -> output(R.string.tool_decrypt_suffix).let { out ->
                PdfTools.decrypt(first.file, password, out)
                ToolResult.Files(listOf(out), app.getString(R.string.result_decrypted))
            }
            Tool.WATERMARK -> output(R.string.tool_watermark_suffix).let { out ->
                PdfTools.watermark(first.file, watermarkText, watermarkOpacity, out)
                ToolResult.Files(listOf(out), plural(R.plurals.result_watermarked, first.pageCount))
            }
            Tool.TO_IMAGES -> PdfTools.toImages(first.file, directory).let { ToolResult.Files(it, plural(R.plurals.result_images, it.size)) }
            Tool.FROM_IMAGES -> File(directory, app.getString(R.string.tool_from_images_file) + ".pdf").let { out ->
                PdfBuilder.build(getApplication(), inputs.map { PdfPageInput(it.file) }, PageSize.FIT, false, null, out)
                ToolResult.Files(listOf(out), plural(R.plurals.total_pages, inputs.size))
            }
            Tool.EXTRACT_TEXT -> ToolResult.Text(PdfTools.extractText(first.file))
        }
    }

    suspend fun importToLibrary(file: File): String? = repository.importPdf(file, file.nameWithoutExtension)

    // MARK: 页面整理的缩略图（系统 PdfRenderer，同一时刻只能打开一页，所以串行渲染）

    private val thumbnails = LruCache<Int, ImageBitmap>(80)
    private val rendererMutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    suspend fun thumbnail(sourceIndex: Int): ImageBitmap? {
        thumbnails.get(sourceIndex)?.let { return it }
        val file = inputs.firstOrNull()?.file ?: return null
        return withContext(Dispatchers.Default) {
            rendererMutex.withLock {
                thumbnails.get(sourceIndex)?.let { return@withLock it }
                runCatching {
                    val active = renderer ?: run {
                        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                        descriptor = fd
                        PdfRenderer(fd).also { renderer = it }
                    }
                    PdfTools.renderPage(active, sourceIndex, 0.5f, 360).asImageBitmap().also { thumbnails.put(sourceIndex, it) }
                }.getOrNull()
            }
        }
    }

    private fun closeRenderer() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
        descriptor = null
        thumbnails.evictAll()
    }

    override fun onCleared() = closeRenderer()
}
