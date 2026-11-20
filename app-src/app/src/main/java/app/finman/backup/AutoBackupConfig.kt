package app.finman.backup

import android.content.Context

/**
 * Configuration holder for the PLANNED periodic auto-backup feature
 * (user-approved scope, 21 Nov 2026): an encrypted FMB2 container written to
 * a user-picked folder on a daily/weekly cadence.
 *
 * DESIGN (not yet built):
 *  - WorkManager periodic job (inexact under Doze; OEM battery managers like
 *    vivo/Funtouch may need autostart/background permission), atomic write
 *    via temp file + rename, retention of the last N backups.
 *  - Folder chosen through the system picker with a persisted URI permission.
 *  - Credential custody is an EXPLICIT USER CHOICE, still pending:
 *    (a) app-generated recovery key shown once for the user to store safely,
 *        wrapped on-device; or (b) the manual backup passphrase stored
 *        Keystore-wrapped. Nothing may be scheduled until that choice exists.
 *
 * Everything is disabled by default and this object deliberately contains NO
 * scheduling code: it only persists configuration for a future, separately
 * approved feature. Do not enable programmatically.
 */
object AutoBackupConfig {
    private const val PREFS = "finman_autobackup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FOLDER_URI = "folder_uri"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_KEEP_COUNT = "keep_count"
    private const val KEY_CREDENTIAL_READY = "credential_ready"

    enum class Frequency { DAILY, WEEKLY }

    data class Config(
        val enabled: Boolean = false,
        val folderUri: String? = null,
        val frequency: Frequency = Frequency.DAILY,
        val keepCount: Int = 7,
        /** True only after the user has explicitly set up backup credentials. */
        val credentialReady: Boolean = false,
    )

    fun get(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Config(
            enabled = p.getBoolean(KEY_ENABLED, false),
            folderUri = p.getString(KEY_FOLDER_URI, null),
            frequency = runCatching {
                Frequency.valueOf(p.getString(KEY_FREQUENCY, null) ?: Frequency.DAILY.name)
            }.getOrDefault(Frequency.DAILY),
            keepCount = p.getInt(KEY_KEEP_COUNT, 7).coerceIn(1, 30),
            credentialReady = p.getBoolean(KEY_CREDENTIAL_READY, false),
        )
    }

    fun setFolder(context: Context, uri: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_FOLDER_URI, uri).apply()
    }

    fun setFrequency(context: Context, frequency: Frequency) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_FREQUENCY, frequency.name).apply()
    }

    fun setKeepCount(context: Context, keepCount: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_KEEP_COUNT, keepCount.coerceIn(1, 30)).apply()
    }
}
