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
        DocumentEntry::class, ImportedStatement::class, Txn::class,
        BankPassword::class,
    ],
    version = 6,
)
abstract class FinManDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
    abstract fun documentDao(): DocumentDao
    abstract fun financeDao(): FinanceDao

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

        @Volatile
        private var instance: FinManDatabase? = null

        fun get(context: Context): FinManDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context).also { instance = it }
            }

        private fun build(context: Context): FinManDatabase {
            // NOTE: do NOT wipe this array — SupportFactory keeps the reference (no copy).
            val passphrase = CryptoManager.getDbPassphrase(context.applicationContext)
            val factory = SupportFactory(passphrase)
            return Room.databaseBuilder(context.applicationContext, FinManDatabase::class.java, DB_NAME)
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
        }

        fun close() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
