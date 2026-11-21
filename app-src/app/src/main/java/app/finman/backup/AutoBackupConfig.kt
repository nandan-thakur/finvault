package app.finman.backup

import android.content.Context

/**
 * Configuration and last-run status for periodic automatic backups: an
 * encrypted FMB2 container written to a user-picked folder on a daily/weekly
 * cadence, encrypted with the in-app recovery key (see AutoBackupKey).
 *
 * Everything is disabled until the user completes the Security-settings
 * setup (recovery key + folder + schedule). WorkManager scheduling is
 * inexact under Doze and OEM battery managers; the configured time is a
 * target.
 *
 * This feature only ever CREATES backups. It never deletes files: no
 * automatic retention, so old recovery copies stay until the user removes
 * them in their own file manager.
 */
object AutoBackupConfig {
    private const val PREFS = "finman_autobackup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FOLDER_URI = "folder_uri"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_SUCCESS_AT = "last_success_at"
    private const val KEY_SUCCESS_MESSAGE = "last_success_message"
    private const val KEY_FAILURE_AT = "last_failure_at"
    private const val KEY_FAILURE_MESSAGE = "last_failure_message"

    enum class Frequency { DAILY, WEEKLY }

    data class Config(
        val enabled: Boolean = false,
        val folderUri: String? = null,
        val frequency: Frequency = Frequency.DAILY,
        val hour: Int = 2,
        val minute: Int = 0,
    )

    /** One side of the run history; success and failure are kept separately. */
    data class RunRecord(
        val at: Long,
        val message: String?,
    )

    fun get(context: Context): Config {
        val p = prefs(context)
        return Config(
            enabled = p.getBoolean(KEY_ENABLED, false),
            folderUri = p.getString(KEY_FOLDER_URI, null),
            frequency = runCatching {
                Frequency.valueOf(p.getString(KEY_FREQUENCY, null) ?: Frequency.DAILY.name)
            }.getOrDefault(Frequency.DAILY),
            hour = p.getInt(KEY_HOUR, 2).coerceIn(0, 23),
            minute = p.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
        )
    }

    fun lastSuccess(context: Context): RunRecord? {
        val at = prefs(context).getLong(KEY_SUCCESS_AT, 0)
        if (at == 0L) return null
        return RunRecord(at, prefs(context).getString(KEY_SUCCESS_MESSAGE, null))
    }

    fun lastFailure(context: Context): RunRecord? {
        val at = prefs(context).getLong(KEY_FAILURE_AT, 0)
        if (at == 0L) return null
        return RunRecord(at, prefs(context).getString(KEY_FAILURE_MESSAGE, null))
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setFolder(context: Context, uri: String?) {
        prefs(context).edit().putString(KEY_FOLDER_URI, uri).apply()
    }

    fun setFrequency(context: Context, frequency: Frequency) {
        prefs(context).edit().putString(KEY_FREQUENCY, frequency.name).apply()
    }

    fun setTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit()
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    /** Records a success WITHOUT disturbing the last-failure record. */
    fun recordSuccess(context: Context, message: String) {
        prefs(context).edit()
            .putLong(KEY_SUCCESS_AT, System.currentTimeMillis())
            .putString(KEY_SUCCESS_MESSAGE, message)
            .apply()
        BackupStatus.recordBackup(context, "Auto")
    }

    /** Records a failure WITHOUT disturbing the last-success record. */
    fun recordFailure(context: Context, message: String) {
        prefs(context).edit()
            .putLong(KEY_FAILURE_AT, System.currentTimeMillis())
            .putString(KEY_FAILURE_MESSAGE, message)
            .apply()
    }
}
