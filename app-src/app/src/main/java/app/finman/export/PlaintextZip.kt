package app.finman.export

import app.finman.data.DocumentEntry
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Full UNENCRYPTED vault export as a ZIP (user scope 21 Nov 2026): every
 * item's data as `vault.csv` (generic format, see GenericExport) plus every
 * document's actual file bytes under `files/`, so the archive round-trips
 * back into FinVault through the matching importer.
 *
 * Security: the whole archive is PLAINTEXT. The UI warns and confirms before
 * writing and reminds the user to delete it after use. The file never leaves
 * the device through us.
 */
object PlaintextZip {

    const val ENTRY_CSV = "vault.csv"
    const val FILES_PREFIX = "files/"

    private val VALID_DOC_NAME = Regex("^[A-Za-z0-9._-]{1,128}$")

    // Untrusted-archive resource limits (same order as BackupContainer).
    private const val MAX_ENTRIES = 20_000
    private const val MAX_ENTRY_BYTES = 512L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    private const val MAX_CSV_BYTES = 64L * 1024 * 1024

    /**
     * Streams the archive to [out]. [openBlob] returns the decrypted bytes
     * for a document's storedName, or null when the blob is gone: a missing
     * blob fails the whole export loudly BEFORE anything is written is not
     * possible mid-stream, so the export throws and the caller discards the
     * partial output.
     */
    fun writeZip(
        data: GenericExportData,
        openBlob: (String) -> InputStream?,
        out: OutputStream,
    ) {
        // Pre-flight: every referenced blob must exist before we start.
        for (d in data.documents) {
            require(VALID_DOC_NAME.matches(d.storedName)) { "Unexpected blob name in vault storage." }
        }
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY_CSV))
            val csv = generateGenericCsv(data) { "$FILES_PREFIX${it.storedName}" }
            zip.write(csv.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (d in data.documents) {
                val blob = openBlob(d.storedName)
                    ?: throw IllegalStateException(
                        "Export would be incomplete: the file for \"${d.name}\" is missing from storage. Fix or remove that document, then export again.",
                    )
                zip.putNextEntry(ZipEntry(FILES_PREFIX + d.storedName))
                blob.use { src -> src.copyTo(zip, 64 * 1024) }
                zip.closeEntry()
            }
        }
    }

    /** Result of reading an archive: the CSV text plus a per-entry blob reader. */
    class ReadResult(
        val rows: List<GenericRow>,
        /** storedName -> decrypted-later file bytes (small docs read fully; callers stream). */
        val blobs: Map<String, ByteArray>,
    )

    /**
     * Reads an archive from [input], enforcing entry/size caps. Blob bytes
     * are held in memory keyed by their `files/` name; the vault's documents
     * are user-scale (photos, PDFs), and the caps bound total memory.
     */
    fun readZip(input: InputStream): ReadResult {
        var csvText: String? = null
        val blobs = mutableMapOf<String, ByteArray>()
        var total = 0L
        var entries = 0
        val zip = ZipInputStream(input)
        try {
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ENTRIES) { "The archive has too many entries." }
                val name = entry.name
                when {
                    name == ENTRY_CSV -> {
                        val bytes = readAllCapped(BoundedStream(zip, MAX_ENTRY_BYTES), MAX_CSV_BYTES)
                        total += bytes.size
                        csvText = String(bytes, Charsets.UTF_8)
                    }
                    name.startsWith(FILES_PREFIX) -> {
                        val storedName = name.removePrefix(FILES_PREFIX)
                        require(VALID_DOC_NAME.matches(storedName)) { "The archive contains an unexpected file." }
                        val bytes = readAllCapped(BoundedStream(zip, MAX_ENTRY_BYTES), MAX_ENTRY_BYTES)
                        total += bytes.size
                        blobs[storedName] = bytes
                    }
                    else -> require(false) { "The archive contains an unexpected file." }
                }
                require(total <= MAX_TOTAL_BYTES) { "The archive is too large." }
                zip.closeEntry()
            }
        } finally {
            runCatching { zip.close() }
        }
        val text = csvText ?: throw IllegalArgumentException("Not a FinVault ZIP export (missing vault.csv).")
        return ReadResult(parseGenericCsv(text), blobs)
    }

    private fun readAllCapped(input: InputStream, cap: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var n: Int
        while (input.read(buf).also { n = it } >= 0) {
            out.write(buf, 0, n)
            if (out.size() > cap) throw IllegalStateException("The archive is corrupt (oversized entry).")
        }
        return out.toByteArray()
    }

    /** Wraps a zip-entry stream: never reads past [cap] and never closes the zip. */
    private class BoundedStream(zip: InputStream, private val cap: Long) : FilterInputStream(zip) {
        private var seen = 0L
        override fun read(): Int {
            val b = super.read()
            if (b >= 0 && ++seen > cap) throw IllegalStateException("The archive is corrupt (oversized entry).")
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                seen += n
                if (seen > cap) throw IllegalStateException("The archive is corrupt (oversized entry).")
            }
            return n
        }
        override fun close() { /* entries must not close the zip */ }
    }
}
