package app.finman.backup

import android.content.Context

/** Tracks when the last successful backup happened (any method). */
object BackupStatus {
    private const val PREFS = "finman_backup"
    private const val KEY_LAST = "last_backup_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getLastBackupAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST, 0)

    fun recordBackup(context: Context) {
        prefs(context).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }
}
