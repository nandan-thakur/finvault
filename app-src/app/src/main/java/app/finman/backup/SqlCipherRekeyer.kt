package app.finman.backup

import android.content.Context
import app.finman.security.CryptoManager
import net.sqlcipher.database.SQLiteDatabase
import java.io.File

/**
 * Production [BackupContainer.DbRekeyer] on SQLCipher.
 *
 * The vault DB is encrypted with random bytes wrapped by the Android Keystore
 * (CryptoManager), which deliberately cannot leave the device. Portability is
 * achieved by re-keying THROUGH SQLCipher:
 *  - export: open the encrypted DB with the same byte[] passphrase Room uses,
 *    ATTACH a plaintext target (KEY '') and sqlcipher_export into it;
 *  - import: open a fresh LOCAL-encrypted DB with the byte[] passphrase,
 *    ATTACH the staged plaintext (KEY '') and sqlcipher_export back.
 * Binary passphrases therefore never pass through the ATTACH KEY text syntax.
 */
class SqlCipherRekeyer : BackupContainer.DbRekeyer {

    override fun exportPlain(context: Context, destPlain: File) {
        val passphrase = CryptoManager.getDbPassphrase(context.applicationContext)
        val dbFile = context.getDatabasePath("finman.db")
        require(dbFile.exists()) { "No vault database found." }
        destPlain.delete()
        // CREATE_IF_NECESSARY is load-bearing here even though dbFile always
        // exists: an attached database inherits the main connection's open
        // flags, and without SQLITE_OPEN_CREATE the ATTACH of the not-yet-
        // existing plaintext file fails with "unable to open database"
        // (run 44878369357, PortableBackupInstrumentedTest, first real
        // execution of this path - unit tests use FakeRekeyer).
        val db = SQLiteDatabase.openDatabase(dbFile.path, passphrase, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null, null)
        try {
            app.finman.export.ImportFileJournal.recover(context) {
                val referenced = mutableSetOf<String>()
                db.rawQuery("SELECT storedName FROM documents", emptyArray<String>()).use { cursor ->
                    while (cursor.moveToNext()) referenced += cursor.getString(0)
                }
                referenced
            }
            check(app.finman.export.ImportFileJournal.warning == null) { app.finman.export.ImportFileJournal.warning.orEmpty() }
            db.rawExecSQL("ATTACH DATABASE '${sqlPath(destPlain)}' AS plain KEY ''")
            // A stable SQLite transaction supplies one snapshot while Room stays
            // open. Concurrent Room writes wait instead of losing their handle.
            db.beginTransaction()
            try {
                db.rawExecSQL("SELECT sqlcipher_export('plain')")
                db.rawExecSQL("PRAGMA plain.user_version = ${db.version}")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            db.rawExecSQL("DETACH DATABASE plain")
        } finally {
            db.close()
        }
    }

    override fun importPlainToLocalKey(context: Context, plain: File, destEncrypted: File) {
        val passphrase = CryptoManager.getDbPassphrase(context.applicationContext)
        destEncrypted.delete()
        val db = SQLiteDatabase.openDatabase(
            destEncrypted.path,
            passphrase,
            null,
            SQLiteDatabase.CREATE_IF_NECESSARY,
            null,
            null,
        )
        try {
            db.rawExecSQL("ATTACH DATABASE '${sqlPath(plain)}' AS plain KEY ''")
            db.rawExecSQL("SELECT sqlcipher_export('main', 'plain')")
            val version = db.rawQuery("PRAGMA plain.user_version", emptyArray<String>()).use { it.moveToFirst(); it.getInt(0) }
            db.rawExecSQL("PRAGMA main.user_version = $version")
            db.rawExecSQL("DETACH DATABASE plain")
        } finally {
            db.close()
        }
    }

    override fun verifyPlain(context: Context, plain: File): List<String> {
        val db = SQLiteDatabase.openDatabase(plain.path, "", null, SQLiteDatabase.OPEN_READONLY)
        try {
            val tables = mutableListOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name",
                emptyArray(),
            ).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            require(tables.isNotEmpty()) { "Backup database is empty or invalid." }
            return tables
        } finally {
            db.close()
        }
    }

    override fun tableCounts(context: Context, plain: File): Map<String, Int> {
        val db = SQLiteDatabase.openDatabase(plain.path, "", null, SQLiteDatabase.OPEN_READONLY)
        try {
            val counts = linkedMapOf<String, Int>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name",
                emptyArray(),
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    if (BackupContainer.systemTable(name)) continue
                    db.rawQuery("SELECT COUNT(*) FROM \"$name\"", emptyArray<String>()).use { cc ->
                        if (cc.moveToFirst()) counts[name] = cc.getInt(0)
                    }
                }
            }
            return counts
        } finally {
            db.close()
        }
    }

    override fun queryTextColumn(context: Context, plain: File, table: String, column: String): List<String> {
        require(table.all { it.isLetterOrDigit() || it == '_' } && column.all { it.isLetterOrDigit() || it == '_' }) {
            "Unsafe identifier"
        }
        val db = SQLiteDatabase.openDatabase(plain.path, "", null, SQLiteDatabase.OPEN_READONLY)
        try {
            if (!verifyPlain(context, plain).contains(table)) return emptyList()
            val values = mutableListOf<String>()
            db.rawQuery("SELECT \"" + column + "\" FROM \"" + table + "\"", emptyArray<String>()).use { c ->
                while (c.moveToNext()) values.add(c.getString(0))
            }
            return values
        } finally {
            db.close()
        }
    }

    override fun verifyEncrypted(context: Context, encrypted: File) {
        val passphrase = CryptoManager.getDbPassphrase(context.applicationContext)
        val db = SQLiteDatabase.openDatabase(encrypted.path, passphrase, null, SQLiteDatabase.OPEN_READONLY, null, null)
        try {
            db.rawQuery("PRAGMA quick_check", emptyArray<String>()).use { c ->
                require(c.moveToFirst() && c.getString(0) == "ok") {
                    "Restored database failed its integrity check."
                }
            }
        } finally {
            db.close()
        }
        // Integrity alone does not establish that Room can open this schema.
        app.finman.data.FinManDatabase.validateRestore(context, encrypted)
    }

    private fun sqlPath(file: File): String = file.absolutePath.replace("'", "''")
}
