package app.finman.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.finman.security.CryptoManager
import net.sqlcipher.database.SupportFactory

/**
 * Encrypted Room database. The SQLCipher passphrase is a random 32-byte value
 * held in the Android Keystore (see [CryptoManager]); it never appears in code,
 * prefs, or logs. Call [close] when the vault locks to drop decrypted pages
 * from memory.
 */
@Database(entities = [CardEntry::class, PasswordEntry::class, IdEntry::class], version = 1)
abstract class FinManDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        private const val DB_NAME = "finman.db"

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
