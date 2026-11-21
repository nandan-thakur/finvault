package app.finman.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.finman.security.AutoBackupKey
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic automatic backup: exports the full vault as an encrypted FMB2
 * container into the user-picked folder and records the outcome for the
 * Security screen. Encrypted with the in-app recovery key so no user
 * presence is needed. Inexact by platform design (Doze, OEM battery
 * managers) - the configured time is a target.
 *
 * Safety rules: the container is built in a temp file and only copied out
 * once complete; a failed copy deletes its own partial target file; a
 * failed run never replaces or removes any existing backup. This feature
 * never deletes complete backups - no automatic retention.
 */
class AutoBackupWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    /** Folder abstraction so the backup core is unit-testable without SAF. */
    interface BackupTarget {
        fun writable(): Boolean
        /** Opens a new file for writing; null when creation failed. */
        fun create(name: String): OutputStream?
        fun names(): List<String>
        fun delete(name: String): Boolean
    }

    /** Production target: a user-picked SAF folder. */
    class SafBackupTarget(context: Context, treeUri: Uri) : BackupTarget {
        private val resolver = context.contentResolver
        private val folder = DocumentFile.fromTreeUri(context, treeUri)

        override fun writable(): Boolean = folder != null && folder.canWrite()

        override fun create(name: String): OutputStream? {
            val file = folder?.createFile("application/octet-stream", name) ?: return null
            return resolver.openOutputStream(file.uri, "wt")
        }

        override fun names(): List<String> =
            folder?.listFiles()?.mapNotNull { it.name } ?: emptyList()

        override fun delete(name: String): Boolean =
            folder?.listFiles()?.firstOrNull { it.name == name }?.delete() ?: false
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val config = AutoBackupConfig.get(context)
        if (!config.enabled || config.folderUri == null || !AutoBackupKey.exists(context)) {
            return@withContext Result.success()
        }
        try {
            val message = runBackup(context, config)
            AutoBackupConfig.recordSuccess(context, message)
            Result.success()
        } catch (e: Exception) {
            AutoBackupConfig.recordFailure(context, e.message ?: "Backup failed.")
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "finman_auto_backup"

        /** Schedules (or replaces) the periodic job from the saved config. */
        fun schedule(context: Context) {
            val config = AutoBackupConfig.get(context)
            if (!config.enabled) {
                cancel(context)
                return
            }
            val periodDays = when (config.frequency) {
                AutoBackupConfig.Frequency.DAILY -> 1L
                AutoBackupConfig.Frequency.WEEKLY -> 7L
            }
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(periodDays, TimeUnit.DAYS)
                .setInitialDelay(initialDelay(config), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        private fun initialDelay(config: AutoBackupConfig.Config): Long =
            AutoBackupSchedule.initialDelayMillis(
                Calendar.getInstance(), config.hour, config.minute,
            )

        /**
         * One manual run ("Back up now") through the same code path as the
         * scheduled job. Returns the status message; throws on failure.
         */
        suspend fun runNow(context: Context): String = withContext(Dispatchers.IO) {
            val config = AutoBackupConfig.get(context)
            require(config.folderUri != null) { "Choose a backup folder first." }
            val message = runBackup(context, config)
            AutoBackupConfig.recordSuccess(context, message)
            message
        }

        /**
         * Full backup into the configured folder. Exported via [rekeyer] /
         * [docCipher] (production defaults are the device SQLCipher +
         * FileVault; tests inject fakes). Never leaves a partial target
         * file, and never deletes or replaces any existing backup.
         */
        internal fun runBackup(
            context: Context,
            config: AutoBackupConfig.Config,
            rekeyer: BackupContainer.DbRekeyer = SqlCipherRekeyer(),
            docCipher: BackupContainer.DocCipher = BackupFiles.FileVaultDocCipher(context),
            target: BackupTarget = SafBackupTarget(context, Uri.parse(config.folderUri)),
        ): String {
            require(target.writable()) { "Backup folder is no longer accessible or writable." }

            val passphrase = AutoBackupKey.requireKey(context)
            // Unique name decided by us, never left to the storage provider:
            // a same-minute collision gets -2, -3, ... so nothing is overwritten.
            val existing = target.names().toSet()
            val baseName = AutoBackupSchedule.fileName(System.currentTimeMillis())
            var name = baseName
            var n = 2
            while (name in existing) {
                name = baseName.removeSuffix(AutoBackupSchedule.FILE_SUFFIX) +
                    "-$n" + AutoBackupSchedule.FILE_SUFFIX
                n++
            }

            // Export to a temp file first so a failure never leaves a partial
            // container in the user's folder or replaces the last good backup.
            val tmp = File(context.cacheDir, "autobackup-tmp.fmb2")
            val bytes: Long
            try {
                val result = tmp.outputStream().use {
                    BackupContainer.export(
                        context,
                        BufferedOutputStream(it),
                        passphrase,
                        rekeyer,
                        docCipher,
                        context.packageManager
                            .getPackageInfo(context.packageName, 0).longVersionCode.toInt(),
                    )
                }
                bytes = result.bytesWritten

                val out = target.create(name)
                    ?: throw IllegalStateException("Couldn't create the backup file.")
                var copied = false
                try {
                    out.use { tmp.inputStream().use { input -> input.copyTo(it) } }
                    copied = true
                } finally {
                    if (!copied) target.delete(name)
                }
            } finally {
                tmp.delete()
            }

            return "Automatic backup saved ($name, ${bytes / 1024} KB)."
        }
    }
}
