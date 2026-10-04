package app.finman.autofill

import android.content.Context
import android.provider.Settings

/** True when the user picked FinMan as the system autofill service. */
fun isAutofillEnabled(context: Context): Boolean {
    val svc = Settings.Secure.getString(context.contentResolver, Settings.Secure.AUTOFILL_SERVICE)
    return svc != null && svc.contains(context.packageName)
}

/**
 * Autofill is allowed for a short window after the vault is unlocked with
 * biometrics. The vault DB is closed on background/lock, so the autofill
 * service reopens it only inside this window — outside it, the service shows
 * an "Unlock FinMan" entry that just brings the app forward.
 *
 * MVP trade-off: inside the window, filling needs no per-prompt biometric.
 */
object AutofillSession {
    private const val PREFS = "finman_autofill"
    private const val KEY_UNTIL = "until"
    const val WINDOW_MS = 15 * 60 * 1000L

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun refresh(context: Context) {
        prefs(context).edit()
            .putLong(KEY_UNTIL, System.currentTimeMillis() + WINDOW_MS)
            .apply()
    }

    fun isActive(context: Context): Boolean =
        System.currentTimeMillis() < prefs(context).getLong(KEY_UNTIL, 0)

    fun invalidate(context: Context) {
        prefs(context).edit().remove(KEY_UNTIL).apply()
    }
}
