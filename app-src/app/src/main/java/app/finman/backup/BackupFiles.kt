package app.finman.backup

import android.content.Context
import android.net.Uri
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * Manual backup to a user-chosen file (no Google account needed).
 *
 * New backups are FMB2 portable containers (see BackupContainer): the whole
 * vault DB re-keyed for any device, every attached document blob, and safe
 * user preferences — all encrypted with the backup passphrase. Import accepts
 * BOTH formats: FMB1 (legacy same-device DB blob) and FMB2. Also shared by
 * Drive backup/restore.
 */
object BackupFiles {

    data class RestoreOutcome(val message: String, val restartRequired: Boolean)

    /** Current app versionCode without BuildConfig (not generated in this module). */
    private fun appVersionCode(context: Context): Int =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()

    /** Device-bound document encryption adapter for the container. */
    class FileVaultDocCipher(private val context: Context) : BackupContainer.DocCipher {
        override fun listBlobs(): List<Pair<String, Long>> = FileVault.listBlobs(context)
        override fun openDecrypted(storedName: String): InputStream =
            FileVault.openDecryptedStream(context, storedName)
        override fun encryptTo(targetDir: File, storedName: String, input: InputStream): Long =
            FileVault.encryptStreamTo(context, targetDir, storedName, input)
    }

    /** Encrypts the full vault and writes it to [uri]. Returns a status message. */
    fun exportTo(context: Context, uri: Uri, passphrase: String): String {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters." }
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Could not write to the chosen location.")
        val result = out.use {
            BackupContainer.export(
                context,
                BufferedOutputStream(it),
                passphrase,
                SqlCipherRekeyer(),
                FileVaultDocCipher(context),
                appVersionCode(context),
            )
        }
        BackupStatus.recordBackup(context, "File")
        val docs = result.manifest.docs.size
        val docPart = if (docs > 0) ", $docs document${if (docs == 1) "" else "s"}" else ""
        return "Backup saved (${result.bytesWritten / 1024} KB$docPart)."
    }

    /** Full container as bytes (Drive upload; Drive is size-limited by memory). */
    fun exportBytes(context: Context, passphrase: String): ByteArray {
        val buffer = ByteArrayOutputStream()
        BackupContainer.export(
            context,
            BufferedOutputStream(buffer),
            passphrase,
            SqlCipherRekeyer(),
            FileVaultDocCipher(context),
            appVersionCode(context),
        )
        return buffer.toByteArray()
    }

    /** Streaming restore from a picked backup file. Handles FMB1 and FMB2. */
    fun importFromUri(context: Context, uri: Uri, passphrase: String): RestoreOutcome = BackupOperations.exclusive {
        val raw = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not read the backup file.")
        val input = BufferedInputStream(raw)
        when (BackupCrypto.sniffMagic(input)) {
            "FMB1" -> {
                val blob = input.use { it.readBytes() }
                legacyRestore(context, blob, passphrase)
            }
            "FMB2" -> {
                input.use { containerRestore(context, it, passphrase) }
            }
            else -> throw IllegalStateException("Not a FinVault backup file.")
        }
    }

    /** Restore from bytes already in memory (Drive download). Handles FMB1 and FMB2. */
    fun importFrom(context: Context, blob: ByteArray, passphrase: String): RestoreOutcome = BackupOperations.exclusive {
        when {
            BackupCrypto.isV1(blob) -> legacyRestore(context, blob, passphrase)
            blob.size >= 4 && blob.copyOfRange(0, 4).contentEquals(BackupCrypto.MAGIC_V2) ->
                containerRestore(context, ByteArrayInputStream(blob), passphrase)
            else -> throw IllegalStateException("Not a FinVault backup file.")
        }
    }

    /** FMB2: stage, verify, atomically swap. */
    private fun containerRestore(context: Context, input: InputStream, passphrase: String): RestoreOutcome {
        val stagingDir = File(context.filesDir, ".restore_stage")
        val staged = BackupContainer.stageImport(
            context,
            input,
            passphrase,
            SqlCipherRekeyer(),
            FileVaultDocCipher(context),
            stagingDir,
        )
        BackupContainer.commitRestore(
            context,
            staged,
            FileVault.vaultDocsDir(context),
            context.getDatabasePath("finman.db"),
        )
        BackupStatus.recordBackup(context, "File")
        val docs = staged.manifest.docs.size
        val docPart = if (docs > 0) " with $docs document${if (docs == 1) "" else "s"}" else ""
        return RestoreOutcome("Vault restored from backup file$docPart.", restartRequired = true)
    }

    /** FMB1 legacy path: same-device restore of the raw encrypted DB blob. */
    private fun legacyRestore(context: Context, blob: ByteArray, passphrase: String): RestoreOutcome {
        val plain = try {
            BackupCrypto.decrypt(blob, passphrase)
        } catch (e: Exception) {
            throw IllegalStateException("Wrong passphrase or corrupt backup.")
        }
        restoreDbFromPlainBytes(context, plain)
        BackupStatus.recordBackup(context, "File")
        return RestoreOutcome(
            "Vault restored from backup file. (Older backup format: valid only in the original installation. Export a fresh backup for portability.)",
            restartRequired = true,
        )
    }

    /**
     * Deletes leftover staging from an interrupted export/restore (process
     * death, power loss): the transient plaintext SQLite and half-staged
     * restores live only in these private dirs. Called at app start; the
     * .pre-restore safety copies are deliberately kept.
     */
    fun cleanupStaleStaging(context: Context) {
        // Rotation/startup can happen while the worker is exporting. Never
        // remove its live staging or recover a journal another owner is writing.
        BackupOperations.ifIdle {
        RestoreSwap.recover(context.getDatabasePath("finman.db"), File(context.filesDir, "vault_docs"))
        runCatching { File(context.cacheDir, "fmb2_export").deleteRecursively() }
        runCatching { File(context.filesDir, ".restore_stage").deleteRecursively() }
        runCatching { File(context.getDatabasePath("finman.db").parentFile, ".legacy_restore").deleteRecursively() }
        }
    }

    /** Replaces the local DB file with decrypted bytes, keeping a safety copy. */
    fun restoreDbFromPlainBytes(context: Context, plain: ByteArray) = BackupOperations.exclusive {
        VaultRestoreGate.replacing(context) {
            LegacyRestore.install(context.getDatabasePath("finman.db"), FileVault.vaultDocsDir(context), plain,
                validate = { FinManDatabase.validateRestore(context, it) },
                beforeSwap = { FinManDatabase.closeForRestore() })
        }
    }
}
