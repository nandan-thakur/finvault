package app.finman.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    // ---- Cards ----
    @Query("SELECT * FROM cards ORDER BY label COLLATE NOCASE")
    fun observeCards(): Flow<List<CardEntry>>

    @Query("SELECT * FROM cards ORDER BY label COLLATE NOCASE")
    suspend fun getAllCards(): List<CardEntry>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun getCard(id: Long): CardEntry?

    @Insert
    suspend fun insertCard(entry: CardEntry): Long

    @Update
    suspend fun updateCard(entry: CardEntry)

    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun deleteCard(id: Long)

    // ---- Passwords ----
    @Query("SELECT * FROM passwords ORDER BY title COLLATE NOCASE")
    fun observePasswords(): Flow<List<PasswordEntry>>

    @Query("SELECT * FROM passwords ORDER BY title COLLATE NOCASE")
    suspend fun getAllPasswords(): List<PasswordEntry>

    @Query("SELECT * FROM passwords WHERE id = :id")
    suspend fun getPassword(id: Long): PasswordEntry?

    @Insert
    suspend fun insertPassword(entry: PasswordEntry): Long

    @Update
    suspend fun updatePassword(entry: PasswordEntry)

    @Query("DELETE FROM passwords WHERE id = :id")
    suspend fun deletePassword(id: Long)

    // ---- IDs ----
    @Query("SELECT * FROM ids ORDER BY label COLLATE NOCASE")
    fun observeIds(): Flow<List<IdEntry>>

    @Query("SELECT * FROM ids WHERE id = :id")
    suspend fun getId(id: Long): IdEntry?

    @Query("SELECT * FROM ids")
    suspend fun getAllIds(): List<IdEntry>

    @Insert
    suspend fun insertId(entry: IdEntry): Long

    @Update
    suspend fun updateId(entry: IdEntry)

    @Query("DELETE FROM ids WHERE id = :id")
    suspend fun deleteId(id: Long)
}
