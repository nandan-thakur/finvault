package app.finman.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Escapes a user query for use inside a SQL LIKE pattern: `%`, `_` and `\`
 * are literal characters in the query, not wildcards. Callers must pass the
 * escaped value as `:q`.
 */
fun escapeLike(input: String): String =
    input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

@Dao
interface VaultDao {
    // ---- Cards ----
    @Query("SELECT * FROM cards ORDER BY label COLLATE NOCASE")
    fun observeCards(): Flow<List<CardEntry>>

    @Query("SELECT * FROM cards ORDER BY label COLLATE NOCASE")
    suspend fun getAllCards(): List<CardEntry>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun getCard(id: Long): CardEntry?

    @Query("SELECT * FROM cards WHERE id = :id")
    fun getCardBlocking(id: Long): CardEntry?

    @Query("SELECT id FROM cards")
    fun getCardIdsBlocking(): List<Long>

    /**
     * Search cards by nickname, cardholder name, or (digits-only) card number,
     * so "1008" finds the card ending in 1008. `:q` must be [escapeLike]-escaped;
     * `:digits` is the digits-only form of the query (empty when the query has
     * no digits, which disables the number clause). Network / bank are derived
     * in the UI, not columns, so they are matched in-memory on top of this.
     */
    @Query(
        "SELECT * FROM cards WHERE " +
            "(label LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(holderName LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(:digits <> '' AND number LIKE '%' || :digits || '%' ESCAPE '\\') " +
            "ORDER BY label COLLATE NOCASE",
    )
    fun searchCards(q: String, digits: String): Flow<List<CardEntry>>

    @Insert
    suspend fun insertCard(entry: CardEntry): Long

    /** Synchronous IO-thread import transaction, guarded against backup/restore. */
    @Insert
    fun insertCardBlocking(entry: CardEntry): Long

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

    @Query("SELECT * FROM passwords WHERE id = :id")
    fun getPasswordBlocking(id: Long): PasswordEntry?

    @Query("SELECT id FROM passwords")
    fun getPasswordIdsBlocking(): List<Long>

    /** Search logins by title, domain/URL, or username. `:q` must be [escapeLike]-escaped. */
    @Query(
        "SELECT * FROM passwords WHERE " +
            "(title LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(url LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(username LIKE '%' || :q || '%' ESCAPE '\\') " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun searchPasswords(q: String): Flow<List<PasswordEntry>>

    @Insert
    suspend fun insertPassword(entry: PasswordEntry): Long

    /** Synchronous IO-thread import transaction, guarded against backup/restore. */
    @Insert
    fun insertPasswordBlocking(entry: PasswordEntry): Long

    @Update
    suspend fun updatePassword(entry: PasswordEntry)

    @Query("DELETE FROM passwords WHERE id = :id")
    suspend fun deletePassword(id: Long)

    // ---- IDs ----
    @Query("SELECT * FROM ids ORDER BY label COLLATE NOCASE")
    fun observeIds(): Flow<List<IdEntry>>

    @Query("SELECT * FROM ids WHERE id = :id")
    suspend fun getId(id: Long): IdEntry?

    @Query("SELECT * FROM ids WHERE id = :id")
    fun getIdBlocking(id: Long): IdEntry?

    @Query("SELECT id FROM ids")
    fun getIdIdsBlocking(): List<Long>

    @Query("SELECT * FROM ids")
    suspend fun getAllIds(): List<IdEntry>

    /** Search IDs by label, type (Aadhaar/PAN/…), name on the ID, or number. */
    @Query(
        "SELECT * FROM ids WHERE " +
            "(label LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(idType LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(nameOnId LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(:digits <> '' AND idNumber LIKE '%' || :digits || '%' ESCAPE '\\') " +
            "ORDER BY label COLLATE NOCASE",
    )
    fun searchIds(q: String, digits: String): Flow<List<IdEntry>>

    @Insert
    suspend fun insertId(entry: IdEntry): Long

    /** Synchronous IO-thread import transaction, guarded against backup/restore. */
    @Insert
    fun insertIdBlocking(entry: IdEntry): Long

    @Update
    suspend fun updateId(entry: IdEntry)

    @Query("DELETE FROM ids WHERE id = :id")
    suspend fun deleteId(id: Long)

    // ---- Secure notes ----
    @Query("SELECT * FROM notes ORDER BY title COLLATE NOCASE")
    fun observeNotes(): Flow<List<SecureNoteEntry>>

    @Query("SELECT * FROM notes ORDER BY title COLLATE NOCASE")
    suspend fun getAllNotes(): List<SecureNoteEntry>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getNote(id: Long): SecureNoteEntry?

    /** Search notes by title or body. `:q` must be [escapeLike]-escaped. */
    @Query(
        "SELECT * FROM notes WHERE " +
            "(title LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(body LIKE '%' || :q || '%' ESCAPE '\\') " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun searchNotes(q: String): Flow<List<SecureNoteEntry>>

    @Insert
    suspend fun insertNote(entry: SecureNoteEntry): Long

    /** Synchronous IO-thread import transaction, guarded against backup/restore. */
    @Insert
    fun insertNoteBlocking(entry: SecureNoteEntry): Long

    @Update
    suspend fun updateNote(entry: SecureNoteEntry)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    // ---- Bank accounts ----
    @Query("SELECT * FROM bank_accounts ORDER BY label COLLATE NOCASE")
    fun observeBankAccounts(): Flow<List<BankAccountEntry>>

    @Query("SELECT * FROM bank_accounts ORDER BY label COLLATE NOCASE")
    suspend fun getAllBankAccounts(): List<BankAccountEntry>

    @Query("SELECT * FROM bank_accounts WHERE id = :id")
    suspend fun getBankAccount(id: Long): BankAccountEntry?

    /**
     * Search bank accounts by label, bank, holder, IFSC/branch, or
     * (digits-only) account number. `:q` must be [escapeLike]-escaped;
     * `:digits` disables the number clause when empty.
     */
    @Query(
        "SELECT * FROM bank_accounts WHERE " +
            "(label LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(bankName LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(holderName LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(ifsc LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(branch LIKE '%' || :q || '%' ESCAPE '\\') OR " +
            "(:digits <> '' AND accountNumber LIKE '%' || :digits || '%' ESCAPE '\\') " +
            "ORDER BY label COLLATE NOCASE",
    )
    fun searchBankAccounts(q: String, digits: String): Flow<List<BankAccountEntry>>

    @Insert
    suspend fun insertBankAccount(entry: BankAccountEntry): Long

    /** Synchronous IO-thread import transaction, guarded against backup/restore. */
    @Insert
    fun insertBankAccountBlocking(entry: BankAccountEntry): Long

    @Update
    suspend fun updateBankAccount(entry: BankAccountEntry)

    @Query("DELETE FROM bank_accounts WHERE id = :id")
    suspend fun deleteBankAccount(id: Long)
}
