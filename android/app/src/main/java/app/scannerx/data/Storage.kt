package app.scannerx.data

import androidx.annotation.StringRes
import app.scannerx.R
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

/**
 * 页面图片在磁盘上的布局：`files/pages/<文档ID>/<页面ID>-src.jpg` 为未裁剪的原图，
 * `<页面ID>.jpg` 为应用裁剪、旋转、滤镜后的成品。
 */
class PageStore(private val root: File) {
    fun directory(documentId: String) = File(root, documentId)
    fun source(documentId: String, pageId: String) = File(directory(documentId), "$pageId-src.jpg")
    fun rendered(documentId: String, pageId: String) = File(directory(documentId), "$pageId.jpg")
    fun rendered(page: PageEntity) = rendered(page.documentId, page.id)
    fun source(page: PageEntity) = source(page.documentId, page.id)

    fun removePage(page: PageEntity) {
        source(page).delete()
        rendered(page).delete()
    }

    fun removeDocument(documentId: String) {
        directory(documentId).deleteRecursively()
    }

    fun totalSize(): Long = root.walkBottomUp().filter(File::isFile).sumOf(File::length)
}

/** 导出与工具箱产物使用的临时目录（由 FileProvider 对外分享），每次任务一个独立子目录。 */
class Workspace(context: Context) {
    private val root = File(context.cacheDir, "work")

    fun newDirectory(): File = File(root, UUID.randomUUID().toString()).apply { mkdirs() }

    /** 启动时清空上次运行遗留的临时文件。 */
    fun purge() {
        root.deleteRecursively()
    }

    companion object {
        fun sanitize(name: String): String {
            val cleaned = name.replace(Regex("[/\\\\:?%*|\"<>\\n\\r]"), " ").trim()
            return if (cleaned.isEmpty()) "Document" else cleaned.take(80)
        }
    }
}

enum class ExportQuality(@StringRes val title: Int, val maxDimension: Int?, val jpegQuality: Int) {
    HIGH(R.string.quality_high, null, 90),
    MEDIUM(R.string.quality_medium, 2000, 62),
    LOW(R.string.quality_low, 1400, 42),
}

enum class SortOrder(@StringRes val title: Int) { UPDATED(R.string.sort_updated), CREATED(R.string.sort_created), TITLE(R.string.sort_title) }

data class Settings(
    val importFilter: PageFilter = PageFilter.ENHANCE,
    val autoOcr: Boolean = true,
    val exportQuality: ExportQuality = ExportQuality.HIGH,
    val sortOrder: SortOrder = SortOrder.UPDATED,
    val autoUpdate: Boolean = true,
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private val importFilter = stringPreferencesKey("importFilter")
    private val autoOcr = booleanPreferencesKey("autoOcr")
    private val exportQuality = stringPreferencesKey("exportQuality")
    private val sortOrder = stringPreferencesKey("sortOrder")
    private val autoUpdate = booleanPreferencesKey("autoUpdate")
    private val lastUpdateCheck = longPreferencesKey("lastUpdateCheck")
    private val skippedVersion = stringPreferencesKey("skippedVersion")

    val flow: Flow<Settings> = context.dataStore.data.map { prefs ->
        Settings(
            importFilter = prefs[importFilter]?.let(PageFilter::of) ?: PageFilter.ENHANCE,
            autoOcr = prefs[autoOcr] ?: true,
            exportQuality = ExportQuality.entries.firstOrNull { it.name == prefs[exportQuality] } ?: ExportQuality.HIGH,
            sortOrder = SortOrder.entries.firstOrNull { it.name == prefs[sortOrder] } ?: SortOrder.UPDATED,
            autoUpdate = prefs[autoUpdate] ?: true,
        )
    }

    suspend fun update(settings: Settings) {
        context.dataStore.edit { prefs ->
            prefs[importFilter] = settings.importFilter.name
            prefs[autoOcr] = settings.autoOcr
            prefs[exportQuality] = settings.exportQuality.name
            prefs[sortOrder] = settings.sortOrder.name
            prefs[autoUpdate] = settings.autoUpdate
        }
    }

    // 更新检查的记录：上次检查时间与用户选择跳过的版本。
    suspend fun lastUpdateCheck(): Long = context.dataStore.data.first()[lastUpdateCheck] ?: 0L
    suspend fun setLastUpdateCheck(millis: Long) { context.dataStore.edit { it[lastUpdateCheck] = millis } }
    suspend fun skippedVersion(): String? = context.dataStore.data.first()[skippedVersion]
    suspend fun setSkippedVersion(version: String) { context.dataStore.edit { it[skippedVersion] = version } }
}
