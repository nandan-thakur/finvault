package app.finman.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * Session jank counters fed by the JankStats listener in MainActivity
 * (redesign plan, Phase 0 measurement). In-memory only, reset on process
 * death; nothing leaves the device. Shown in Settings > Diagnostics so the
 * numbers are visible without logcat.
 */
object JankTracker {
    // Internal setters so unit/screenshot tests can seed fictional state.
    var totalFrames by mutableLongStateOf(0L)
        internal set
    var jankyFrames by mutableLongStateOf(0L)
        internal set

    fun onFrame(isJank: Boolean) {
        totalFrames++
        if (isJank) jankyFrames++
    }

    fun reset() {
        totalFrames = 0L
        jankyFrames = 0L
    }

    val summary: String
        get() = if (totalFrames == 0L) {
            "No frames measured yet this session."
        } else {
            val pct = 100.0 * jankyFrames / totalFrames
            "Janky frames this session: %.1f%% (%d of %d)".format(pct, jankyFrames, totalFrames)
        }
}
