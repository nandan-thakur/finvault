package app.finman.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A statement PDF the user imported. [periodStart]/[periodEnd] are the billing-cycle
 * bounds in millis (end exclusive), null when the layout didn't print a period. */
@Entity(tableName = "statements")
data class ImportedStatement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankName: String,
    val fileName: String,
    val importedAt: Long,
    val txnCount: Long,
    val periodStart: Long? = null,
    val periodEnd: Long? = null,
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

/** A statement PDF password the user chose to remember, keyed by bank spec id
 * (e.g. "hdfc_cc"). Stored in the encrypted vault database; only the final
 * password is kept, never the name/DOB/mobile it was derived from. */
@Entity(tableName = "bank_passwords")
data class BankPassword(
    @PrimaryKey val bankId: String,
    val password: String,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBankPassword(p: BankPassword)

    @Query("SELECT password FROM bank_passwords WHERE bankId = :bankId")
    suspend fun getBankPassword(bankId: String): String?

    @Query("DELETE FROM bank_passwords WHERE bankId = :bankId")
    suspend fun deleteBankPassword(bankId: String)

    @Query("SELECT MIN(date) AS min, MAX(date) AS max FROM txns WHERE statementId = :statementId")
    suspend fun txnDateBounds(statementId: Long): DateBounds?

    @Query("SELECT COUNT(*) FROM txns WHERE hash = :hash")
    suspend fun hashExists(hash: String): Int

    @Query("DELETE FROM txns WHERE statementId = :statementId")
    suspend fun deleteTxnsOf(statementId: Long)

    @Query("DELETE FROM statements WHERE id = :id")
    suspend fun deleteStatement(id: Long)
}
