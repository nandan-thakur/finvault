package app.finman.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** A statement PDF the user imported. [periodStart]/[periodEnd] are the billing-cycle
 * bounds in millis (end exclusive), null when the layout didn't print a period.
 * [cardId] links to the [StatementCard] it was imported for (null for imports
 * that predate card tracking). */
@Entity(tableName = "statements")
data class ImportedStatement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankName: String,
    val fileName: String,
    val importedAt: Long,
    val txnCount: Long,
    val periodStart: Long? = null,
    val periodEnd: Long? = null,
    val cardId: Long? = null,
)

/**
 * One normalized transaction. [amountPaise] is signed: negative = money out
 * (debit/spend), positive = money in (credit/income). [hash] dedupes re-imports.
 */
@Entity(
    tableName = "txns",
    indices = [Index(value = ["hash"], unique = true)],
)
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val statementId: Long,
    val date: Long, // epoch millis at local midnight
    val description: String,
    val amountPaise: Long,
    val category: String,
    val hash: String,
    val bankName: String,
)

/** A person whose cards FinMan tracks. "Me" is seeded by default; family members
 * get their own entries so multi-person statements attribute correctly. */
@Entity(tableName = "persons")
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isDefault: Boolean = false,
)

/**
 * One tracked credit card (later: bank account). Identity is bank + auto-detected
 * last digits; [nickname] is the optional user label ("Regalia"). Holds the one
 * saved statement password for this card — the encrypted DB is the only place a
 * password lives, and it is never displayed, only "Saved ✓".
 * [lastUsedAt] orders password tries most-recently-used first.
 */
@Entity(
    tableName = "statement_cards",
    indices = [Index(value = ["bankId", "last4"])],
)
data class StatementCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankId: String,
    val bankName: String,
    val last4: String?,
    val nickname: String?,
    val personId: Long?,
    val password: String?,
    val lastUsedAt: Long = 0,
    val createdAt: Long,
)

/** A Gmail sender address a bank sends statements from — dormant config for the
 * future fetcher. Prefilled with the known senders; editable. */
@Entity(tableName = "gmail_senders")
data class GmailSender(
    @PrimaryKey val bankId: String,
    val sender: String,
)

/** A Gmail-fetched statement that couldn't be imported unattended and needs the
 * user: unlock failures (password unknown/changed) and parse failures. The PDF
 * is kept in the app-private fetch dir ([storedName]); deleting the row should
 * delete the file too. */
@Entity(tableName = "fetch_attention")
data class FetchAttention(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankId: String,
    val bankName: String,
    val fileName: String,
    val storedName: String,
    val subject: String?,
    /** "unlock" (password didn't work) or "parse" (no transactions recognized). */
    val reason: String,
    val receivedAt: Long,
)

/** Min/max txn dates for one statement (nulls when it has no txns). */
data class DateBounds(val min: Long?, val max: Long?)

@Dao
interface FinanceDao {
    @Insert
    suspend fun insertStatement(s: ImportedStatement): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTxns(txns: List<Txn>): List<Long>

    @Query("SELECT * FROM statements ORDER BY importedAt DESC")
    fun observeStatements(): Flow<List<ImportedStatement>>

    @Query("SELECT * FROM txns WHERE date >= :from AND date < :to ORDER BY date DESC")
    fun observeTxnsInRange(from: Long, to: Long): Flow<List<Txn>>

    @Query("SELECT DISTINCT bankName FROM txns ORDER BY bankName")
    fun observeDistinctBanks(): Flow<List<String>>

    @Query("SELECT * FROM statements WHERE id = :id")
    suspend fun getStatement(id: Long): ImportedStatement?

    @Query("SELECT COUNT(*) FROM statements WHERE bankName = :bank AND fileName = :file")
    suspend fun statementExists(bank: String, file: String): Int

    @Query("UPDATE statements SET cardId = :cardId WHERE id = :id")
    suspend fun setStatementCard(id: Long, cardId: Long?)

    // ---- Persons ----
    @Insert
    suspend fun insertPerson(p: Person): Long

    @Query("SELECT * FROM persons ORDER BY isDefault DESC, name")
    fun observePersons(): Flow<List<Person>>

    @Query("SELECT * FROM persons ORDER BY isDefault DESC, name")
    suspend fun getPersons(): List<Person>

    @Update
    suspend fun updatePerson(p: Person)

    @Query("DELETE FROM persons WHERE id = :id")
    suspend fun deletePerson(id: Long)

    @Query("SELECT COUNT(*) FROM statement_cards WHERE personId = :personId")
    suspend fun cardCountForPerson(personId: Long): Int

    @Query("UPDATE statement_cards SET personId = :personId WHERE personId = :fromId")
    suspend fun reassignCards(fromId: Long, personId: Long?)

    // ---- Statement cards ----
    @Insert
    suspend fun insertCard(c: StatementCard): Long

    @Query("SELECT * FROM statement_cards ORDER BY bankName, last4")
    fun observeCards(): Flow<List<StatementCard>>

    @Query("SELECT * FROM statement_cards WHERE bankId = :bankId ORDER BY lastUsedAt DESC")
    suspend fun cardsForBank(bankId: String): List<StatementCard>

    @Query("SELECT * FROM statement_cards WHERE id = :id")
    suspend fun getCard(id: Long): StatementCard?

    @Update
    suspend fun updateCard(c: StatementCard)

    @Query("DELETE FROM statement_cards WHERE id = :id")
    suspend fun deleteCard(id: Long)

    /** Unlink a card from its statements (transactions are untouched). */
    @Query("UPDATE statements SET cardId = NULL WHERE cardId = :cardId")
    suspend fun unlinkCard(cardId: Long)

    // ---- Gmail senders (which inbox address each bank's statements come from) ----
    @Query("SELECT * FROM gmail_senders ORDER BY bankId")
    fun observeSenders(): Flow<List<GmailSender>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSender(s: GmailSender)

    @Query("SELECT * FROM gmail_senders")
    suspend fun getSenders(): List<GmailSender>

    // ---- Fetch attention queue ----
    @Insert
    suspend fun insertAttention(a: FetchAttention): Long

    @Query("SELECT * FROM fetch_attention ORDER BY receivedAt DESC")
    fun observeAttention(): Flow<List<FetchAttention>>

    @Query("DELETE FROM fetch_attention WHERE id = :id")
    suspend fun deleteAttention(id: Long)

    @Query("SELECT MIN(date) AS min, MAX(date) AS max FROM txns WHERE statementId = :statementId")
    suspend fun txnDateBounds(statementId: Long): DateBounds?

    @Query("SELECT COUNT(*) FROM txns WHERE hash = :hash")
    suspend fun hashExists(hash: String): Int

    @Query("DELETE FROM txns WHERE statementId = :statementId")
    suspend fun deleteTxnsOf(statementId: Long)

    @Query("DELETE FROM statements WHERE id = :id")
    suspend fun deleteStatement(id: Long)
}
