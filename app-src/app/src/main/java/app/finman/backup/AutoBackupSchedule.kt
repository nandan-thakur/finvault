package app.finman.backup

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Pure scheduling/naming helpers for automatic backups, kept free of Android
 * types so unit tests can pin the behaviour.
 *
 * Honesty note: WorkManager periodic work is inexact under Doze and OEM
 * battery managers (vivo/Funtouch etc. may also gate autostart). The chosen
 * time is therefore a target, not a promise; the UI says "around" the time.
 */
object AutoBackupSchedule {
    const val FILE_PREFIX = "finvault-backup-"
    const val FILE_SUFFIX = ".fmb2"

    // Strict shape of the files this feature writes: prefix + yyyyMMdd-HHmm + suffix.
    private val BACKUP_NAME = Regex("^finvault-backup-\\d{8}-\\d{4}\\.fmb2$")

    /** finvault-backup-20261121-2230.fmb2 — sorts lexicographically by time. */
    fun fileName(epochMillis: Long): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(epochMillis))
        return "$FILE_PREFIX$stamp$FILE_SUFFIX"
    }

    /** True only for the exact timestamped naming scheme this feature writes. */
    fun isBackupFile(name: String): Boolean = BACKUP_NAME.matches(name)

    /**
     * Milliseconds from [now] until the next local [hour]:[minute]
     * (today if still ahead, otherwise tomorrow). The weekly cadence uses the
     * same first-fire delay with a 7-day repeat period.
     */
    fun initialDelayMillis(now: Calendar, hour: Int, minute: Int): Long {
        val next = now.clone() as Calendar
        next.set(Calendar.HOUR_OF_DAY, hour)
        next.set(Calendar.MINUTE, minute)
        next.set(Calendar.SECOND, 0)
        next.set(Calendar.MILLISECOND, 0)
        if (!next.after(now)) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }
}
