package app.finman.import

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream

/** Limits apply to actual bytes read, not picker/ZIP metadata supplied by a file. */
internal object ExportReadLimits {
    // Matches the existing FinVault ZIP CSV limit. Document/backup limits are separate.
    const val TEXT_BYTES = 64L * 1024 * 1024
    const val PM_COMPRESSED_BYTES = 64L * 1024 * 1024
    const val PM_EXPANDED_BYTES = 256L * 1024 * 1024
    const val PM_ENTRIES = 20_000

    // CSV/JSON become strings, rows and vault objects. Leave room for those copies
    // and the already-open vault instead of treating raw bytes as the full cost.
    fun textBudget(maxHeap: Long = Runtime.getRuntime().maxMemory()): Long =
        minOf(TEXT_BYTES, maxHeap / 32).coerceAtLeast(1024 * 1024)

    fun readBytes(input: InputStream, cap: Long, message: String): ByteArray {
        require(cap in 0..Int.MAX_VALUE.toLong())
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val remaining = cap - out.size()
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining + 1).toInt())
            if (count < 0) break
            if (count == 0) {
                val next = input.read()
                if (next < 0) break
                if (remaining == 0L) throw ImportLimitException(message)
                out.write(next)
            } else {
                if (count > remaining) throw ImportLimitException(message)
                out.write(buffer, 0, count)
            }
        }
        return out.toByteArray()
    }
}

internal class ImportLimitException(message: String) : IllegalArgumentException(message)

/** Counts compressed input without allocating a copy or trusting reported sizes. */
internal class CappedImportStream(input: InputStream, private val cap: Long) : FilterInputStream(input) {
    private var seen = 0L
    val bytesRead: Long get() = seen
    init { require(cap >= 0) }
    override fun read(): Int {
        val next = `in`.read()
        if (next >= 0 && ++seen > cap) throw ImportLimitException("This export is too large to import safely. Try a smaller export.")
        return next
    }
    override fun skip(count: Long): Long {
        var skipped = 0L
        val buffer = ByteArray(8192)
        while (skipped < count) {
            val countRead = read(buffer, 0, minOf(buffer.size.toLong(), count - skipped).toInt())
            if (countRead < 0) break
            if (countRead == 0) { if (read() < 0) break; skipped++ } else skipped += countRead
        }
        return skipped
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val allowed = minOf(length.toLong(), cap - seen + 1).toInt()
        val count = `in`.read(buffer, offset, allowed)
        if (count > 0) {
            seen += count
            if (seen > cap) throw ImportLimitException("This export is too large to import safely. Try a smaller export.")
        }
        return count
    }
}
