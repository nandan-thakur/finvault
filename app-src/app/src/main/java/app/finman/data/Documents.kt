package app.finman.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Canonical document category vocabulary (user scope 21 Nov 2026): a fixed
 * set of everyday types, plus "Other" which carries a free-text custom type
 * entered by the user (stored verbatim in [DocumentEntry.category]).
 */
object DocumentCategories {
    val STANDARD = listOf(
        "ID",
        "Cards",
        "Bank statement",
        "Insurance",
        "Bill",
        "Medical prescription",
        "Medical report",
        "Financial doc",
    )
    const val OTHER = "Other"

    /** Chip order shown in the add-document form. */
    val CHOICES = STANDARD + OTHER

    /** Display label for grouping: the category itself (custom types group under their own text). */
    fun groupKey(category: String): String = category.ifBlank { OTHER }
}

/** Grouping modes for the Documents home (user scope 21 Nov 2026). */
enum class DocumentView(val label: String) {
    BY_CATEGORY("By category"),
    BY_PERSON("By person"),
}

/**
 * A user document stored encrypted in the vault: ID proofs, card scans,
 * statements, or anything else. The file bytes live AES-GCM-encrypted under
 * the app's private files dir (see FileVault); this row is just metadata.
 */
@Entity(tableName = "documents")
data class DocumentEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /**
     * Display label of the document's category: one of [DocumentCategories.STANDARD],
     * [DocumentCategories.OTHER], or a free-text custom type the user entered
     * under "Other". Pre-v14 rows keep their old labels unless the v14
     * migration normalised an exact match.
     */
    val category: String,
    /** Person the document relates to (free text, e.g. "Me", "Asha"). Empty = unassigned. */
    val personName: String = "",
    val mimeType: String,
    val sizeBytes: Long,
    /** Encrypted blob filename under filesDir/vault_docs. Opaque, random. */
    val storedName: String,
    /** Optional owner: "CARD", "PASSWORD", "ID", or null for standalone. */
    val ownerType: String?,
    val ownerId: Long?,
    val createdAt: Long,
)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DocumentEntry>>

    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    suspend fun getAll(): List<DocumentEntry>

    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    fun getAllBlocking(): List<DocumentEntry>

    @Query("SELECT * FROM documents WHERE ownerType = :type AND ownerId = :id ORDER BY createdAt DESC")
    fun observeForOwner(type: String, id: Long): Flow<List<DocumentEntry>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: Long): DocumentEntry?

    @Query("SELECT * FROM documents WHERE id = :id")
    fun getByIdBlocking(id: Long): DocumentEntry?

    /** Search documents by name, category or person. `:q` must be [escapeLike]-escaped. */
    @Query(
        "SELECT * FROM documents WHERE " +
            "(name LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(category LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(personName LIKE '%' || :q || '%' ESCAPE '\\') " +
            "ORDER BY createdAt DESC",
    )
    fun searchDocuments(q: String): Flow<List<DocumentEntry>>

    @Insert
    suspend fun insert(entry: DocumentEntry): Long

    @Insert
    fun insertBlocking(entry: DocumentEntry): Long

    @Update
    suspend fun update(entry: DocumentEntry)

    @Update
    fun updateBlocking(entry: DocumentEntry): Int

    @Delete
    suspend fun delete(entry: DocumentEntry)
}
