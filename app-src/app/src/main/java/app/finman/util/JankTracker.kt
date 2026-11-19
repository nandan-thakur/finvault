package app.finman.util

import java.util.concurrent.atomic.AtomicLong

/**
 * Session jank counters fed by the JankStats listener in MainActivity
 * (redesign plan, Phase 0 measurement). In-memory only, reset on process
 * death; nothing leaves the device. Shown in Settings > Diagnostics so the
 * numbers are visible without logcat.
 */
object JankTracker {
    private val total = AtomicLong()
    private val janky = AtomicLong()
    var totalFrames: Long
        get() = total.get()
        internal set(value) { total.set(value) }
    var jankyFrames: Long
        get() = janky.get()
        internal set(value) { janky.set(value) }

    fun onFrame(isJank: Boolean) {
        total.incrementAndGet()
        if (isJank) janky.incrementAndGet()
    }

    fun reset() {
        total.set(0L)
        janky.set(0L)
    }

    val summary: String
        get() = if (totalFrames == 0L) {
            "No frames measured yet this session."
        } else {
            val pct = 100.0 * jankyFrames / totalFrames
            "Janky frames this session: %.1f%% (%d of %d)".format(pct, jankyFrames, totalFrames)
        }
}
