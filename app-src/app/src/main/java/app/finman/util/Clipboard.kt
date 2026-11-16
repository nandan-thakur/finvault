package app.finman.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Copies text and auto-clears it from the clipboard after the configured
 *  delay (if still ours). The delay is a real setting
 *  (Settings → Clear clipboard); -1L means Never — nothing is scheduled. */
object Clipboard {
    /** Short "clears in …" suffix for copy feedback, "" when Never. */
    fun clearMessage(context: Context): String {
        val ms = ClipboardClearPrefs.clearDelayMs(context)
        if (ms < 0) return ""
        return if (ms < 60_000L) "clears in ${ms / 1000}s" else "clears in ${ms / 60_000}m"
    }

    /** Copies and shows a Toast ("<label> copied — clears in 30s", or just
     *  "<label> copied" when clipboard clearing is set to Never). */
    fun copy(context: Context, label: String, text: String) {
        copyText(context, label, text)
        val suffix = clearMessage(context).let { if (it.isEmpty()) "" else " — $it" }
        Toast.makeText(context, "$label copied$suffix", Toast.LENGTH_SHORT).show()
    }

    /**
     * Copies without any Toast, for callers that show their own Snackbar.
     * Returns false if the copy failed.
     */
    fun copyText(context: Context, label: String, text: String): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            val delayMs = ClipboardClearPrefs.clearDelayMs(context)
            if (delayMs >= 0) {
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        val clip = cm.primaryClip
                        if (clip != null && clip.itemCount > 0 &&
                            clip.getItemAt(0).text?.toString() == text
                        ) {
                            cm.setPrimaryClip(ClipData.newPlainText("", ""))
                        }
                    } catch (_: Exception) {
                        // Best effort; clipboard may be unavailable.
                    }
                }, delayMs)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}

/** Clipboard auto-clear delay setting (SharedPreferences "finman_clipboard",
 *  key "clear_ms"). -1L is Never. */
object ClipboardClearPrefs {
    private const val PREFS = "finman_clipboard"
    private const val KEY_CLEAR_MS = "clear_ms"
    private const val DEFAULT_CLEAR_MS = 30_000L

    val OPTIONS = listOf(
        -1L to "Never",
        15_000L to "15 seconds",
        30_000L to "30 seconds",
        60_000L to "1 minute",
        300_000L to "5 minutes",
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun clearDelayMs(context: Context): Long =
        prefs(context).getLong(KEY_CLEAR_MS, DEFAULT_CLEAR_MS)

    fun setClearDelayMs(context: Context, ms: Long) {
        prefs(context).edit().putLong(KEY_CLEAR_MS, ms).apply()
    }

    fun labelFor(ms: Long): String =
        OPTIONS.firstOrNull { it.first == ms }?.second ?: "30 seconds"
}

/** Groups a PAN into blocks of 4 for display, e.g. "1234567812345678" -> "1234 5678 1234 5678". */
fun formatPan(digits: String): String =
    digits.filter(Char::isDigit).chunked(4).joinToString(" ")

/** Masked PAN showing only the last 4 digits. */
fun maskPan(digits: String): String {
    val d = digits.filter(Char::isDigit)
    if (d.length <= 4) return "••••"
    return "•••• ".repeat((d.length - 4) / 4).trimEnd() + " " + d.takeLast(4)
}
