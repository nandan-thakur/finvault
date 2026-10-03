package app.finman.backup

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.api.client.extensions.android.http.AndroidHttp
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File
import app.finman.data.FinManDatabase
import java.io.ByteArrayOutputStream

/**
 * Encrypted backup/restore to the user's Google Drive appDataFolder
 * (hidden from the Drive UI, per-app private).
 *
 * REQUIRES: an OAuth client for this app in Google Cloud Console
 * (package app.finman + debug cert SHA-1), else sign-in fails. The app
 * surfaces the raw error so it's diagnosable.
 */
object DriveBackupManager {
    private const val BACKUP_NAME = "finman-backup.enc"

    fun signInOptions(): GoogleSignInOptions =
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(com.google.android.gms.common.api.Scope(DriveScopes.DRIVE_APPDATA))
            .build()

    fun lastAccount(context: Context): GoogleSignInAccount? =
        GoogleSignIn.getLastSignedInAccount(context)

    private fun drive(context: Context, account: GoogleSignInAccount): Drive {
        val credential = GoogleAccountCredential.usingOAuth2(
            context, listOf(DriveScopes.DRIVE_APPDATA),
        )
        credential.selectedAccount = account.account
        return Drive.Builder(AndroidHttp.newCompatibleTransport(), GsonFactory.getDefaultInstance(), credential)
            .setApplicationName("FinMan")
            .build()
    }

    private fun findBackup(drive: Drive): File? {
        val list = drive.files().list()
            .setSpaces("appDataFolder")
            .setQ("name = '$BACKUP_NAME' and trashed = false")
            .setFields("files(id, name, modifiedTime, size)")
            .execute()
        return list.files.firstOrNull()
    }

    /** Encrypts the DB file and uploads it. Returns a human-readable result. */
    fun backup(context: Context, account: GoogleSignInAccount, passphrase: String): String {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }
        val drive = drive(context, account)
        // Close the DB so the file copy is consistent.
        FinManDatabase.close()
        val dbFile = context.getDatabasePath("finman.db")
        require(dbFile.exists()) { "No vault database found." }
        val plain = dbFile.readBytes()
        val blob = BackupCrypto.encrypt(plain, passphrase)
        val metadata = File().apply {
            name = BACKUP_NAME
            parents = listOf("appDataFolder")
        }
        val content = ByteArrayContent("application/octet-stream", blob)
        val existing = findBackup(drive)
        if (existing != null) {
            drive.files().update(existing.id, File(), content).execute()
        } else {
            drive.files().create(metadata, content).setFields("id").execute()
        }
        return "Backed up ${formatSize(blob.size.toLong())} to Google Drive."
    }

    /** Downloads and decrypts the backup, replacing the local vault. */
    fun restore(context: Context, account: GoogleSignInAccount, passphrase: String): String {
        val drive = drive(context, account)
        val existing = findBackup(drive) ?: throw IllegalStateException("No FinMan backup found in Drive.")
        val out = ByteArrayOutputStream()
        drive.files().get(existing.id).executeMediaAndDownloadTo(out)
        val plain = try {
            BackupCrypto.decrypt(out.toByteArray(), passphrase)
        } catch (e: Exception) {
            throw IllegalStateException("Wrong passphrase or corrupt backup.")
        }
        FinManDatabase.close()
        val dbFile = context.getDatabasePath("finman.db")
        // Keep a safety copy of the current DB before overwriting.
        if (dbFile.exists()) {
            dbFile.copyTo(context.getDatabasePath("finman.db.pre-restore"), overwrite = true)
        }
        dbFile.writeBytes(plain)
        // Drop any -wal/-shm journals from the old DB so the restored file opens cleanly.
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            context.getDatabasePath("finman.db$suffix").delete()
        }
        return "Vault restored from Drive backup."
    }

    fun backupInfo(context: Context, account: GoogleSignInAccount): String? {
        val f = findBackup(drive(context, account)) ?: return null
        return "Last backup: ${f.modifiedTime} (${formatSize(f.getSize() ?: 0)})"
    }

    private fun formatSize(bytes: Long): String =
        if (bytes < 1024 * 1024) "${bytes / 1024} KB" else "%.1f MB".format(bytes / 1048576.0)
}
