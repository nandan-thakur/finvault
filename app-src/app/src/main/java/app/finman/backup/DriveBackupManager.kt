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
    private const val BACKUP_NAME = "finvault-backup.enc"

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
            .setApplicationName("FinVault")
            .build()
    }

    // New backups use BACKUP_NAME ("finvault-backup.enc"); fall back to the
    // pre-rename name so a Drive backup made before the rename still restores.
    // backup() updates by file id, so an old file keeps updating in place.
    private fun findBackup(drive: Drive): File? {
        for (name in listOf(BACKUP_NAME, "finman-backup.enc")) {
            val list = drive.files().list()
                .setSpaces("appDataFolder")
                .setQ("name = '$name' and trashed = false")
                .setFields("files(id, name, modifiedTime, size)")
                .execute()
            list.files.firstOrNull()?.let { return it }
        }
        return null
    }

    /** Encrypts the full portable container and uploads it. Returns a human-readable result. */
    fun backup(context: Context, account: GoogleSignInAccount, passphrase: String): String {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }
        val drive = drive(context, account)
        // Same FMB2 container as file backups: portable across devices and
        // includes documents. Kept in memory because the Drive API here is
        // byte-array based; very large vaults should use file backup instead.
        val blob = BackupFiles.exportBytes(context, passphrase)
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
        BackupStatus.recordBackup(context, "Drive")
        return "Backed up ${formatSize(blob.size.toLong())} to Google Drive."
    }

    /** Downloads and decrypts the backup, replacing the local vault. */
    fun restore(context: Context, account: GoogleSignInAccount, passphrase: String): String {
        val drive = drive(context, account)
        val existing = findBackup(drive) ?: throw IllegalStateException("No FinVault backup found in Drive.")
        val out = ByteArrayOutputStream()
        drive.files().get(existing.id).executeMediaAndDownloadTo(out)
        val outcome = try {
            BackupFiles.importFrom(context, out.toByteArray(), passphrase)
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Wrong passphrase or corrupt backup.")
        }
        BackupStatus.recordBackup(context, "Drive")
        return outcome.message + " Close and reopen FinVault to see the restored vault."
    }

    fun backupInfo(context: Context, account: GoogleSignInAccount): String? {
        val f = findBackup(drive(context, account)) ?: return null
        return "Last backup: ${f.modifiedTime} (${formatSize(f.getSize() ?: 0)})"
    }

    private fun formatSize(bytes: Long): String =
        if (bytes < 1024 * 1024) "${bytes / 1024} KB" else "%.1f MB".format(bytes / 1048576.0)
}
