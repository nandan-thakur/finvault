package app.finman.backup

import android.content.Context

/**
 * Configuration and last-run status for periodic automatic backups: an
 * encrypted FMB2 container written to a user-picked folder on a daily/weekly
 * cadence, encrypted with the in-app recovery key (see AutoBackupKey).
 *
 * Everything is disabled until the user completes the Security-settings
 * setup (recovery key + folder + schedule). WorkManager scheduling is
 * inexact under Doze and OEM battery managers; the chosen time is a target.
 */
object AutoBackupConfig {
    private const val PREFS = "finman_autobackup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FOLDER_URI = "folder_uri"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_KEEP_COUNT = "keep_count"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_LAST_RUN_AT = "last_run_at"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_MESSAGE = "last_message"

    enum class Frequency { DAILY, WEEKLY }

    data class Config(
        val enabled: Boolean = false,
        val folderUri: String? = null,
        val frequency: Frequency = Frequency.DAILY,
        val hour: Int = 2,
        val minute: Int = 0,
        val keepCount: Int = 7,
    )

    /** Outcome of the most recent automatic run, for the Security screen. */
    data class LastRun(
        val at: Long,
        val ok: Boolean,
        val message: String?,
    )

    fun get(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Config(
            enabled = p.getBoolean(KEY_ENABLED, false),
            folderUri = p.getString(KEY_FOLDER_URI, null),
            frequency = runCatching {
                Frequency.valueOf(p.getString(KEY_FREQUENCY, null) ?: Frequency.DAILY.name)
            }.getOrDefault(Frequency.DAILY),
            hour = p.getInt(KEY_HOUR, 2).coerceIn(0, 23),
            minute = p.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
            keepCount = p.getInt(KEY_KEEP_COUNT, 7).coerceIn(1, 30),
        )
    }

    fun lastRun(context: Context): LastRun? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = p.getLong(KEY_LAST_RUN_AT, 0)
        if (at == 0L) return null
        return LastRun(
            at = at,
            ok = p.getBoolean(KEY_LAST_OK, false),
            message = p.getString(KEY_LAST_MESSAGE, null),
        )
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

    fun setKeepCount(context: Context, keepCount: Int) {
        prefs(context).edit()
            .putInt(KEY_KEEP_COUNT, keepCount.coerceIn(1, 30)).apply()
    }

    fun recordSuccess(context: Context, message: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_RUN_AT, System.currentTimeMillis())
            .putBoolean(KEY_LAST_OK, true)
            .putString(KEY_LAST_MESSAGE, message)
            .apply()
        BackupStatus.recordBackup(context, "Auto")
    }

    fun recordFailure(context: Context, message: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_RUN_AT, System.currentTimeMillis())
            .putBoolean(KEY_LAST_OK, false)
            .putString(KEY_LAST_MESSAGE, message)
            .apply()
    }
}
