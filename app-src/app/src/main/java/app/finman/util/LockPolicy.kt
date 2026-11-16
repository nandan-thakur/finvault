package app.finman.util

import android.content.Context

/**
 * Auto-lock policy. The vault used to lock the instant the app backgrounded,
 * which killed every flow that leaves the app (file pickers, gallery, camera
 * permission, share sheets): the app locked and the result was lost.
 * Now the lock fires after a grace period instead.
 */
object LockPolicy {
    private const val PREFS = "finman_lock"
    private const val KEY_TIMEOUT = "timeout_ms"

    const val IMMEDIATE = 0L
    const val ONE_MINUTE = 60_000L
    const val FIVE_MINUTES = 300_000L
    const val FIFTEEN_MINUTES = 900_000L
    const val THIRTY_MINUTES = 1_800_000L
    const val NEVER = Long.MAX_VALUE

    val OPTIONS = listOf(
        IMMEDIATE to "Immediately",
        ONE_MINUTE to "After 1 minute",
        FIVE_MINUTES to "After 5 minutes",
        FIFTEEN_MINUTES to "After 15 minutes",
        THIRTY_MINUTES to "After 30 minutes",
        NEVER to "Never",
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getTimeoutMs(context: Context): Long =
        prefs(context).getLong(KEY_TIMEOUT, ONE_MINUTE)

    fun setTimeoutMs(context: Context, ms: Long) {
        prefs(context).edit().putLong(KEY_TIMEOUT, ms).apply()
    }

    fun labelFor(ms: Long): String =
        OPTIONS.firstOrNull { it.first == ms }?.second ?: "After 1 minute"
}
