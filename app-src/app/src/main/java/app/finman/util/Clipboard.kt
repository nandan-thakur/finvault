package app.finman.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Copies text and auto-clears it from the clipboard after 30s (if still ours). */
object Clipboard {
    private const val CLEAR_DELAY_MS = 30_000L

    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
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
        }, CLEAR_DELAY_MS)
    }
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
