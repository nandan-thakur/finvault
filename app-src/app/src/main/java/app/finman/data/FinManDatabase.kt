package app.finman.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.finman.security.CryptoManager
import net.sqlcipher.database.SupportFactory

/**
 * Encrypted Room database. The SQLCipher passphrase is a random 32-byte value
 * held in the Android Keystore (see [CryptoManager]); it never appears in code,
 * prefs, or logs. Call [close] when the vault locks to drop decrypted pages
 * from memory.
 */
@Database(
    entities = [
        CardEntry::class, PasswordEntry::class, IdEntry::class,
        DocumentEntry::class, SecureNoteEntry::class, BankAccountEntry::class,
    ],
    version = 14,
)
abstract class FinManDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
    abstract fun documentDao(): DocumentDao

    companion object {
        private const val DB_NAME = "finman.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `documents` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `storedName` TEXT NOT NULL,
                        `ownerType` TEXT,
                        `ownerId` INTEGER,
                        `createdAt` INTEGER NOT NULL)""".trimIndent(),
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `statements` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bankName` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `importedAt` INTEGER NOT NULL,
                        `txnCount` INTEGER NOT NULL)""".trimIndent(),
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `txns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `statementId` INTEGER NOT NULL,
                        `date` INTEGER NOT NULL,
                        `description` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `hash` TEXT NOT NULL,
                        `bankName` TEXT NOT NULL)""".trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_txns_hash` ON `txns` (`hash`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ids` ADD COLUMN `address` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `statements` ADD COLUMN `periodStart` INTEGER")
                db.execSQL("ALTER TABLE `statements` ADD COLUMN `periodEnd` INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `bank_passwords` " +
                        "(`bankId` TEXT NOT NULL, `password` TEXT NOT NULL, PRIMARY KEY(`bankId`))",
                )
            }
        }

        /**
         * v6 → v7: statement settings manager. One-password-per-bank
         * (`bank_passwords`) becomes per-card passwords on `statement_cards`;
         * adds `persons` and dormant `gmail_senders`; links statements to cards.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `persons` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL DEFAULT 0)""".trimIndent(),
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `statement_cards` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bankId` TEXT NOT NULL,
                        `bankName` TEXT NOT NULL,
                        `last4` TEXT,
                        `nickname` TEXT,
                        `personId` INTEGER,
                        `password` TEXT,
                        `lastUsedAt` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL)""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_statement_cards_bankId_last4` " +
                        "ON `statement_cards` (`bankId`, `last4`)",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `gmail_senders` (
                        `bankId` TEXT NOT NULL,
                        `sender` TEXT NOT NULL,
                        PRIMARY KEY(`bankId`))""".trimIndent(),
                )
                db.execSQL("ALTER TABLE `statements` ADD COLUMN `cardId` INTEGER")
                val now = System.currentTimeMillis()
                // Default person.
                db.execSQL("INSERT INTO `persons` (`name`, `isDefault`) VALUES ('Me', 1)")
                // Carry each remembered bank password onto one provisional card
                // for that bank (identity refined on next import).
                db.execSQL(
                    """INSERT INTO `statement_cards`
                        (`bankId`, `bankName`, `last4`, `nickname`, `personId`, `password`, `lastUsedAt`, `createdAt`)
                        SELECT `bankId`, `bankId`, NULL, NULL,
                            (SELECT `id` FROM `persons` WHERE `isDefault` = 1),
                            `password`, $now, $now
                        FROM `bank_passwords`""".trimIndent(),
                )
                // Known statement senders (editable later in Settings → Statements).
                val senders = listOf(
                    "icici_cc" to "credit_cards@icici.bank.in",
                    "axis_cc" to "cc.statements@axis.bank.in",
                    "indusind_cc" to "creditcard.estatements@indusind.com",
                    "hdfc_cc" to "Emailstatements.cards@hdfcbank.bank.in",
                    "hsbc_cc" to "creditcardstatement@mail.hsbc.co.in",
                    "sbi_card" to "Statements@sbicard.com",
                )
                for ((bankId, sender) in senders) {
                    db.execSQL(
                        "INSERT OR REPLACE INTO `gmail_senders` (`bankId`, `sender`) VALUES (?, ?)",
                        arrayOf(bankId, sender),
                    )
                }
                db.execSQL("DROP TABLE IF EXISTS `bank_passwords`")
            }
        }

        /** v7 → v8: "needs attention" queue for the Gmail fetcher. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `fetch_attention` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bankId` TEXT NOT NULL,
                        `bankName` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `storedName` TEXT NOT NULL,
                        `subject` TEXT,
                        `reason` TEXT NOT NULL,
                        `receivedAt` INTEGER NOT NULL)""".trimIndent(),
                )
            }
        }

        /**
         * Default Gmail senders for statement fetch. v8 → v9 adds the two
         * bank-account senders. Historical only now: Money was removed in
         * v10 (MIGRATION_9_10 drops `gmail_senders`), so nothing seeds this
         * on fresh installs any more — the list stays for MIGRATION_8_9.
         */
        private val DEFAULT_SENDERS = listOf(
            "icici_cc" to "credit_cards@icici.bank.in",
            "axis_cc" to "cc.statements@axis.bank.in",
            "indusind_cc" to "creditcard.estatements@indusind.com",
            "hdfc_cc" to "Emailstatements.cards@hdfcbank.bank.in",
            "hsbc_cc" to "creditcardstatement@mail.hsbc.co.in",
            "sbi_card" to "Statements@sbicard.com",
            "sbi_bank" to "cbssbi.cas@alerts.sbi.bank.in",
            "dcb_bank" to "bankstatement@dcb.bank.in",
        )

        private fun seedSenders(db: SupportSQLiteDatabase) {
            for ((bankId, sender) in DEFAULT_SENDERS) {
                db.execSQL(
                    "INSERT OR IGNORE INTO `gmail_senders` (`bankId`, `sender`) VALUES (?, ?)",
                    arrayOf(bankId, sender),
                )
            }
        }

        /** v8 → v9: bank-account statement senders for the Gmail fetcher. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // OR IGNORE: only fills in missing rows — a sender address the
                // user customized in Settings is left untouched.
                seedSenders(db)
            }
        }

        /**
         * v9 → v10: Money removed from Finman (moved to Finfolio). Drops the
         * six Money-only tables. Vault tables (cards, passwords, ids,
         * documents) are untouched. DEFAULT_SENDERS / seedSenders above are
         * kept: the historical MIGRATION_8_9 still needs them when a v8
         * database upgrades through v9 on its way to v10.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `fetch_attention`")
                db.execSQL("DROP TABLE IF EXISTS `gmail_senders`")
                db.execSQL("DROP TABLE IF EXISTS `statement_cards`")
                db.execSQL("DROP TABLE IF EXISTS `persons`")
                db.execSQL("DROP TABLE IF EXISTS `txns`")
                db.execSQL("DROP TABLE IF EXISTS `statements`")
            }
        }

        /**
         * v10 → v11: Secure Notes. Adds the `notes` table only; every
         * existing table (cards, passwords, ids, documents) is untouched,
         * so existing vault data survives the upgrade as-is.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `notes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL)""".trimIndent(),
                )
            }
        }

        /**
         * v11 -> v12: card metadata for the fresh design's form fields and
         * filters. Purely additive (four TEXT columns with empty defaults);
         * existing card rows keep every value and read as "unknown" until
         * edited, where the UI pre-fills the derived values.
         */
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `owner` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `bank` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `cardType` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `network` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v13: bank account items (account details + internet-banking credential). */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `bank_accounts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `bankName` TEXT NOT NULL,
                        `accountNumber` TEXT NOT NULL,
                        `ifsc` TEXT NOT NULL DEFAULT '',
                        `branch` TEXT NOT NULL DEFAULT '',
                        `accountType` TEXT NOT NULL DEFAULT '',
                        `holderName` TEXT NOT NULL DEFAULT '',
                        `ibUserId` TEXT NOT NULL DEFAULT '',
                        `ibPassword` TEXT NOT NULL DEFAULT '',
                        `passwordUpdatedAt` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL)""".trimIndent(),
                )
            }
        }

        /**
         * v13 -> v14: document taxonomy + related-person (user scope 21 Nov
         * 2026). Adds `personName`; normalises the pre-v14 free-text
         * categories onto the new vocabulary by exact match only - any other
         * existing label is left untouched and simply groups under itself.
         */
        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `documents` ADD COLUMN `personName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `documents` SET `category` = 'ID' WHERE `category` = 'ID Proof'")
                db.execSQL("UPDATE `documents` SET `category` = 'Cards' WHERE `category` = 'Card Scan'")
                db.execSQL("UPDATE `documents` SET `category` = 'Bank statement' WHERE `category` = 'Statement'")
            }
        }

        @Volatile
        private var instance: FinManDatabase? = null

        fun get(context: Context): FinManDatabase {
            check(!app.finman.backup.VaultRestoreGate.replacing) { "Vault restore is finishing. Try again shortly." }
            return instance ?: synchronized(this) {
                check(!app.finman.backup.VaultRestoreGate.replacing) { "Vault restore is finishing. Try again shortly." }
                instance ?: build(context).also { instance = it }
            }
        }

        private fun build(context: Context, name: String = DB_NAME): FinManDatabase {
            // NOTE: do NOT wipe this array — SupportFactory keeps the reference (no copy).
            val passphrase = CryptoManager.getDbPassphrase(context.applicationContext)
            val factory = SupportFactory(passphrase)
            return Room.databaseBuilder(context.applicationContext, FinManDatabase::class.java, name)
                .openHelperFactory(factory)
                .setQueryExecutor(app.finman.backup.VaultQueryExecutor)
                .setTransactionExecutor(app.finman.backup.VaultQueryExecutor)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        if (name == DB_NAME) app.finman.export.ImportFileJournal.recover(context.applicationContext, db)
                    }
                })
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
                .build()
        }

        fun validateRestore(context: Context, file: java.io.File): List<String> {
            val candidate = build(context, file.absolutePath)
            try {
                // Opening exercises migration availability, Room schema identity and
                // column validation. No destructive fallback is configured.
                candidate.openHelper.writableDatabase.query("PRAGMA quick_check").use {
                    check(it.moveToFirst() && it.getString(0) == "ok") { "Backup database failed its integrity check." }
                }
                val documents = mutableListOf<String>()
                candidate.openHelper.writableDatabase.query("SELECT storedName FROM documents").use { cursor ->
                    while (cursor.moveToNext()) documents += cursor.getString(0)
                }
                candidate.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                return documents
            } catch (e: Exception) {
                throw IllegalStateException("This backup database is not compatible with this app. Your current vault has not changed.", e)
            } finally {
                candidate.close()
            }
        }

        fun close() {
            if (app.finman.backup.VaultRestoreGate.busy) return
            closeForRestore()
        }

        internal fun closeForRestore() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        /**
         * JVM test hook: swaps in an in-memory database (no SQLCipher /
         * Keystore, which Robolectric cannot run) so screenshot and UI
         * tests render the real composables against synthetic rows.
         */
        @androidx.annotation.VisibleForTesting
        internal fun overrideForTesting(db: FinManDatabase?) {
            synchronized(this) { instance = db }
        }
    }
}
