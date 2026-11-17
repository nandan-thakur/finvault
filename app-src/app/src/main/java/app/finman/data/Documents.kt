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
 * A user document stored encrypted in the vault: ID proofs, card scans,
 * statements, or anything else. The file bytes live AES-GCM-encrypted under
 * the app's private files dir (see FileVault); this row is just metadata.
 */
@Entity(tableName = "documents")
data class DocumentEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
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

    @Query("SELECT * FROM documents WHERE ownerType = :type AND ownerId = :id ORDER BY createdAt DESC")
    fun observeForOwner(type: String, id: Long): Flow<List<DocumentEntry>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: Long): DocumentEntry?

    /** Search documents by name or category. `:q` must be [escapeLike]-escaped. */
    @Query(
        "SELECT * FROM documents WHERE " +
            "(name LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(category LIKE '%' || :q || '%' ESCAPE '\\') " +
            "ORDER BY createdAt DESC",
    )
    fun searchDocuments(q: String): Flow<List<DocumentEntry>>

    @Insert
    suspend fun insert(entry: DocumentEntry): Long

    @Update
    suspend fun update(entry: DocumentEntry)

    @Delete
    suspend fun delete(entry: DocumentEntry)
}
