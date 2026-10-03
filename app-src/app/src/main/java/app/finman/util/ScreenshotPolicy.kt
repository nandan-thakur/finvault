package app.finman.util

import android.app.Activity
import android.content.Context
import android.view.WindowManager

/**
 * Controls whether screenshots / screen recordings are allowed.
 * Default is BLOCKED (secure). The user can temporarily allow them —
 * e.g. to share UI feedback — from the settings dialog on the home screen.
 */
object ScreenshotPolicy {
    private const val PREFS = "finman_settings"
    private const val KEY_SCREENSHOTS_ALLOWED = "screenshots_allowed"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isAllowed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCREENSHOTS_ALLOWED, false)

    fun setAllowed(context: Context, allowed: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCREENSHOTS_ALLOWED, allowed).apply()
    }

    fun applyTo(activity: Activity) {
        if (isAllowed(activity)) {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }
    }
}
