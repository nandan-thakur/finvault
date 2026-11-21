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
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic automatic backup: exports the full vault as an encrypted FMB2
 * container into the user-picked folder, prunes old backups, and records the
 * outcome for the Security screen. Encrypted with the in-app recovery key so
 * no user presence is needed. Inexact by platform design (Doze, OEM battery
 * managers) — the configured time is a target.
 */
class AutoBackupWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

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
            val (periodDays, delay) = when (config.frequency) {
                AutoBackupConfig.Frequency.DAILY -> 1L to initialDelay(context, config)
                AutoBackupConfig.Frequency.WEEKLY -> 7L to initialDelay(context, config)
            }
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(periodDays, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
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

        private fun initialDelay(context: Context, config: AutoBackupConfig.Config): Long =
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

        private fun runBackup(context: Context, config: AutoBackupConfig.Config): String {
            val folderUri = Uri.parse(config.folderUri)
            val folder = DocumentFile.fromTreeUri(context, folderUri)
                ?: throw IllegalStateException("Backup folder is no longer accessible.")
            require(folder.canWrite()) { "Backup folder is no longer writable." }

            val passphrase = AutoBackupKey.requireKey(context)
            val name = AutoBackupSchedule.fileName(System.currentTimeMillis())

            // Export to a temp file first so a failure never leaves a partial
            // container in the user's folder.
            val tmp = File(context.cacheDir, "autobackup-tmp.fmb2")
            val bytes: Long
            try {
                val result = tmp.outputStream().use {
                    BackupContainer.export(
                        context,
                        BufferedOutputStream(it),
                        passphrase,
                        SqlCipherRekeyer(),
                        BackupFiles.FileVaultDocCipher(context),
                        context.packageManager
                            .getPackageInfo(context.packageName, 0).longVersionCode.toInt(),
                    )
                }
                bytes = result.bytesWritten

                val target = folder.createFile("application/octet-stream", name)
                    ?: throw IllegalStateException("Couldn't create the backup file.")
                context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                } ?: throw IllegalStateException("Couldn't write the backup file.")
            } finally {
                tmp.delete()
            }

            // Prune to the newest keepCount backups; only our naming scheme.
            val existing = folder.listFiles().mapNotNull { it.name }
            AutoBackupSchedule.prune(existing, config.keepCount).forEach { stale ->
                folder.listFiles().firstOrNull { it.name == stale }?.delete()
            }

            return "Automatic backup saved ($name, ${bytes / 1024} KB)."
        }
    }
}
