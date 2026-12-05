package app.scannerx.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")],
)
data class PageEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val position: Int,
    val filter: String,
    /** 顺时针旋转的 90° 次数。 */
    val quarterTurns: Int,
    val quad: String?,
    /** OCR 结果；null 表示尚未识别，空串表示识别过但没有文字。 */
    val text: String?,
    val lines: String?,
    /** 每次重新渲染后自增，用于让图片缓存失效。 */
    val revision: Int,
) {
    val pageFilter: PageFilter get() = PageFilter.of(filter)
    val pageQuad: Quad? get() = Quad.decode(quad)
    val textLines: List<TextLine>
        get() = lines?.let { runCatching { Json.decodeFromString<List<TextLine>>(it) }.getOrNull() } ?: emptyList()
    val cacheKey: String get() = "$id-$revision"
}

data class DocumentWithPages(
    @Embedded val document: DocumentEntity,
    @Relation(parentColumn = "id", entityColumn = "documentId") val pages: List<PageEntity>,
) {
    val ordered: List<PageEntity> by lazy { pages.sortedBy { it.position } }
    val fullText: String get() = ordered.mapNotNull { it.text?.takeIf(String::isNotBlank) }.joinToString("\n\n")

    fun matches(query: String): Boolean =
        document.title.contains(query, ignoreCase = true) || pages.any { it.text?.contains(query, ignoreCase = true) == true }
}

@Dao
interface ScanDao {
    @Transaction
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeDocuments(): Flow<List<DocumentWithPages>>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeDocument(id: String): Flow<DocumentWithPages?>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun document(id: String): DocumentWithPages?

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun page(id: String): PageEntity?

    @Query("SELECT * FROM pages WHERE id = :id")
    fun observePage(id: String): Flow<PageEntity?>

    @Query("SELECT COALESCE(MAX(position), -1) FROM pages WHERE documentId = :documentId")
    suspend fun maxPosition(documentId: String): Int

    @Insert
    suspend fun insert(document: DocumentEntity)

    @Insert
    suspend fun insert(page: PageEntity)

    @Update
    suspend fun update(page: PageEntity)

    @Query("UPDATE pages SET position = :position WHERE id = :id")
    suspend fun setPosition(id: String, position: Int)

    @Transaction
    suspend fun reorder(ids: List<String>) {
        ids.forEachIndexed { index, id -> setPosition(id, index) }
    }

    @Query("UPDATE pages SET text = :text, lines = :lines WHERE id = :id AND revision = :revision")
    suspend fun setText(id: String, revision: Int, text: String?, lines: String?)

    @Query("UPDATE documents SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE documents SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun deletePage(id: String)

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun documentCount(): Int
}

@Database(entities = [DocumentEntity::class, PageEntity::class], version = 1, exportSchema = false)
abstract class ScanDatabase : RoomDatabase() {
    abstract fun dao(): ScanDao
}
