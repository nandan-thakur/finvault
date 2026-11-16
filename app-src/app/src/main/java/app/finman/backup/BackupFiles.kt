package app.finman.backup

import android.content.Context
import android.net.Uri
import app.finman.data.FinManDatabase

/**
 * Manual backup to a user-chosen file (no Google account needed): the DB is
 * encrypted with the backup passphrase via [BackupCrypto] and written to the
 * picked location. Import reverses it. Also shared by Drive restore.
 */
object BackupFiles {
    /** Encrypts the vault DB and writes it to [uri]. Returns a status message. */
    fun exportTo(context: Context, uri: Uri, passphrase: String): String {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }
        FinManDatabase.close()
        val dbFile = context.getDatabasePath("finman.db")
        require(dbFile.exists()) { "No vault database found." }
        val blob = BackupCrypto.encrypt(dbFile.readBytes(), passphrase)
        context.contentResolver.openOutputStream(uri)?.use { it.write(blob) }
            ?: throw IllegalStateException("Could not write to the chosen location.")
        BackupStatus.recordBackup(context, "File")
        return "Backup saved (${blob.size / 1024} KB)."
    }

    /** Reads an encrypted backup file and returns the raw bytes (still encrypted). */
    fun readBackupFile(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read the backup file.")

    /** Decrypts with the passphrase and replaces the local vault DB. */
    fun importFrom(context: Context, blob: ByteArray, passphrase: String): String {
        val plain = try {
            BackupCrypto.decrypt(blob, passphrase)
        } catch (e: Exception) {
            throw IllegalStateException("Wrong passphrase or corrupt backup.")
        }
        restoreDbFromPlainBytes(context, plain)
        BackupStatus.recordBackup(context, "File")
        return "Vault restored from backup file."
    }

    /** Replaces the local DB file with decrypted bytes, keeping a safety copy. */
    fun restoreDbFromPlainBytes(context: Context, plain: ByteArray) {
        FinManDatabase.close()
        val dbFile = context.getDatabasePath("finman.db")
        if (dbFile.exists()) {
            dbFile.copyTo(context.getDatabasePath("finman.db.pre-restore"), overwrite = true)
        }
        dbFile.writeBytes(plain)
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            context.getDatabasePath("finman.db$suffix").delete()
        }
    }
}
