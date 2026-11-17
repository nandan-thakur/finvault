package app.finman.autofill

import android.content.Context
import android.provider.Settings

/** True when the user picked FinVault as the system autofill service. */
fun isAutofillEnabled(context: Context): Boolean {
    val svc = Settings.Secure.getString(context.contentResolver, "autofill_service")
    return svc != null && svc.contains(context.packageName)
}

/**
 * Autofill is allowed for a window after the vault is unlocked with
 * biometrics. The vault DB is closed on background/lock, so the autofill
 * service reopens it only inside this window — outside it, the service shows
 * an "Unlock FinVault" entry that just brings the app forward.
 *
 * MVP trade-off: inside the window, filling needs no per-prompt biometric.
 *
 * The window length is a real setting (Settings → Autofill session),
 * stored in SharedPreferences "finman_autofill" under "window_ms".
 * "Until lock" stores Long.MAX_VALUE as the expiry, so the session stays
 * active until [invalidate] — which lock() already calls — ends it.
 */
object AutofillSession {
    private const val PREFS = "finman_autofill"
    private const val KEY_UNTIL = "until"
    private const val KEY_WINDOW_MS = "window_ms"
    private const val KEY_SAVE_PROMPT_ENABLED = "save_prompt_enabled"
    private const val DEFAULT_WINDOW_MS = 15 * 60 * 1000L

    val WINDOW_OPTIONS = listOf(
        5 * 60 * 1000L to "5 minutes",
        15 * 60 * 1000L to "15 minutes",
        30 * 60 * 1000L to "30 minutes",
        Long.MAX_VALUE to "Until lock",
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun windowMs(context: Context): Long =
        prefs(context).getLong(KEY_WINDOW_MS, DEFAULT_WINDOW_MS)

    fun setWindowMs(context: Context, ms: Long) {
        prefs(context).edit().putLong(KEY_WINDOW_MS, ms).apply()
    }

    /**
     * Whether the "Save this login?" prompt is offered after a login in a
     * browser or app. Default ON. The Settings UI row for this lives in
     * SettingsScreen; the autofill service reads it here (see
     * FinManAutofillService.onSaveRequest and its SaveInfo wiring).
     */
    fun isSavePromptEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SAVE_PROMPT_ENABLED, true)

    fun setSavePromptEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SAVE_PROMPT_ENABLED, enabled).apply()
    }

    fun labelFor(ms: Long): String =
        WINDOW_OPTIONS.firstOrNull { it.first == ms }?.second ?: "15 minutes"

    fun refresh(context: Context) {
        val window = windowMs(context)
        // Long.MAX_VALUE + now would overflow to a negative expiry, so
        // "Until lock" stores Long.MAX_VALUE directly as the expiry.
        val until = if (window == Long.MAX_VALUE) Long.MAX_VALUE
        else System.currentTimeMillis() + window
        prefs(context).edit().putLong(KEY_UNTIL, until).apply()
    }

    fun isActive(context: Context): Boolean =
        System.currentTimeMillis() < prefs(context).getLong(KEY_UNTIL, 0)

    fun invalidate(context: Context) {
        prefs(context).edit().remove(KEY_UNTIL).apply()
    }
}
