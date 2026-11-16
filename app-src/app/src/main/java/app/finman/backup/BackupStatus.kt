package app.finman.backup

import android.content.Context

/** Tracks when the last successful backup happened (any method) and how. */
object BackupStatus {
    private const val PREFS = "finman_backup"
    private const val KEY_LAST = "last_backup_at"
    private const val KEY_METHOD = "last_backup_method"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getLastBackupAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST, 0)

    /** "File" or "Drive" — null when no backup has ever been recorded. */
    fun getLastBackupMethod(context: Context): String? =
        prefs(context).getString(KEY_METHOD, null)

    fun recordBackup(context: Context, method: String = "File") {
        prefs(context).edit()
            .putLong(KEY_LAST, System.currentTimeMillis())
            .putString(KEY_METHOD, method)
            .apply()
    }
}
