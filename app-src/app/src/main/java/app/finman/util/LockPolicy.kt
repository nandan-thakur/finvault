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
    private const val KEY_WEAK_BIOMETRICS = "weak_biometrics"

    const val IMMEDIATE = 0L
    const val ONE_MINUTE = 60_000L
    const val FIVE_MINUTES = 300_000L

    val OPTIONS = listOf(
        IMMEDIATE to "Immediately",
        ONE_MINUTE to "After 1 minute",
        FIVE_MINUTES to "After 5 minutes",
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

    /**
     * Whether Class-2 ("weak") biometrics — i.e. 2D face unlock on phones like
     * the vivo X300 Pro — may open the vault alongside fingerprint. Off by
     * default: 2D face can be spoofed by a photo.
     */
    fun isWeakBiometricsAllowed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WEAK_BIOMETRICS, false)

    fun setWeakBiometricsAllowed(context: Context, allowed: Boolean) {
        prefs(context).edit().putBoolean(KEY_WEAK_BIOMETRICS, allowed).apply()
    }
}
