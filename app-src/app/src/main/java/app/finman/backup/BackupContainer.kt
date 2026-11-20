package app.finman.backup

import android.content.Context
import app.finman.data.FinManDatabase
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable full-vault backup container ("FMB2").
 *
 * One encrypted archive holds EVERYTHING a restore needs on any device:
 *   vault.db      plaintext SQLite of the whole vault DB (every table and
 *                 field: cards, passwords, ids, notes, documents metadata,
 *                 statements, txns, bank_passwords, persons, statement_cards,
 *                 gmail_senders, fetch_attention). Re-keyed on import into the
 *                 LOCAL device's SQLCipher key, so backups are no longer tied
 *                 to the exporting phone/install.
 *   docs/...      every attached document blob, decrypted from the device
 *                 file key and re-encrypted with the local file key on import.
 *   settings.json user-facing preferences only (home layout, vault UI,
 *                 profile). Device-bound or security-sensitive prefs
 *                 (finman_crypto, finman_pin, finman_first_run, finman_lock,
 *                 finman_autofill, finman_clipboard, finman_settings,
 *                 finman_backup) are NEVER exported or restored.
 *   manifest.json format version, per-table row counts (coverage evidence),
 *                 per-doc size+sha256 integrity, missing-blob report.
 *
 * The container is encrypted as a whole with the backup passphrase
 * (Argon2id + AES-256-GCM, see BackupCrypto), so plaintext never touches
 * shared storage: the only plaintext staging is the transient SQLite file in
 * the app-private cache, deleted immediately after re-keying.
 */
object BackupContainer {
    const val FORMAT_VERSION = 2

    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_DB = "vault.db"
    private const val ENTRY_SETTINGS = "settings.json"
    private const val DOCS_PREFIX = "docs/"

    private val VALID_ENTRY =
        Regex("^(manifest\\.json|vault\\.db|settings\\.json|docs/[A-Za-z0-9._-]{1,128})$")
    private val VALID_DOC_NAME = Regex("^[A-Za-z0-9._-]{1,128}$")
    private val SYSTEM_TABLES = setOf("android_metadata", "room_master_table")

    // Untrusted-archive resource limits.
    private const val MAX_ENTRIES = 20_000
    private const val MAX_DOCS = 10_000
    private const val MAX_ENTRY_BYTES = 512L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 4 * 1024 * 1024

    /** Preferences that are safe and useful to carry across devices. */
    val SAFE_PREFS = listOf("finman_home", "finman_vault_ui", "finman_profile")

    /** Device-specific SQLCipher re-key operations (production: SQLCipher; tests: plain). */
    interface DbRekeyer {
        /** Writes the whole vault DB as a PLAINTEXT SQLite file to [destPlain]. */
        fun exportPlain(context: Context, destPlain: File)

        /** Builds a NEW DB encrypted with the local device key from [plain]. */
        fun importPlainToLocalKey(context: Context, plain: File, destEncrypted: File)

        /** Opens [plain] read-only and returns its user table names; throws if invalid. */
        fun verifyPlain(context: Context, plain: File): List<String>

        /** Row counts per user table, for the manifest coverage evidence. */
        fun tableCounts(context: Context, plain: File): Map<String, Int>

        /** One text column from a table (e.g. documents.storedName); empty when absent. */
        fun queryTextColumn(context: Context, plain: File, table: String, column: String): List<String>

        /** Opens [encrypted] with the local key and runs an integrity check; throws on failure. */
        fun verifyEncrypted(context: Context, encrypted: File)
    }

    /** Device-specific document blob encryption (production: FileVault; tests: fake). */
    interface DocCipher {
        fun listBlobs(): List<Pair<String, Long>>
        fun openDecrypted(storedName: String): InputStream
        fun encryptTo(targetDir: File, storedName: String, input: InputStream): Long
    }

    data class DocManifestEntry(val storedName: String, val sizeBytes: Long, val sha256: String)

    data class Manifest(
        val format: Int,
        val appVersionCode: Int,
        val createdAt: Long,
        val tables: Map<String, Int>,
        val docs: List<DocManifestEntry>,
        val settingsIncluded: List<String>,
        val missingBlobs: List<String>,
    )

    data class ExportResult(val manifest: Manifest, val bytesWritten: Long)

    class StagedImport(
        val dir: File,
        val stagedEncryptedDb: File,
        val stagedDocsDir: File,
        val settings: JSONObject?,
        val manifest: Manifest,
    )

    // ---------------------------------------------------------------- export

    /**
     * Streams a full encrypted container to [out]. Plaintext staging is only
     * the transient re-keyed SQLite in the app-private cache, deleted in a
     * finally block. Documents are decrypted straight into the encrypted zip
     * stream; plaintext blobs never touch disk.
     */
    fun export(
        context: Context,
        out: OutputStream,
        passphrase: String,
        rekeyer: DbRekeyer,
        docCipher: DocCipher,
        appVersionCode: Int,
    ): ExportResult {
        val stageDir = File(context.cacheDir, "fmb2_export")
        try {
            stageDir.deleteRecursively()
            stageDir.mkdirs()
            val plainDb = File(stageDir, "vault-plain.db")
            FinManDatabase.close()
            rekeyer.exportPlain(context, plainDb)
            val tables = rekeyer.tableCounts(context, plainDb)

            // DB rows whose blob file is gone must NOT produce an
            // apparently-successful backup: the user asked for complete
            // data+files, so a partial export fails loudly BEFORE writing.
            val diskNames = docCipher.listBlobs().map { it.first }.toSet()
            val dbDocNames = rekeyer.queryTextColumn(context, plainDb, "documents", "storedName")
            val missing = dbDocNames.filter { it !in diskNames }
            require(missing.isEmpty()) {
                "Backup would be incomplete: ${missing.size} document file(s) are missing from storage. Fix or remove those documents, then export again."
            }

            val docs = mutableListOf<DocManifestEntry>()
            val counting = CountingOutputStream(out)
            val cipherStream = BackupCrypto.encryptStreamV2(passphrase, counting)
            val zip = ZipOutputStream(BufferedOutputStream(cipherStream))
            var manifest: Manifest? = null
            zip.use { z ->
                putEntry(z, ENTRY_DB, plainDb.inputStream())

                val onDisk = docCipher.listBlobs()
                for ((storedName, _) in onDisk) {
                    require(VALID_DOC_NAME.matches(storedName)) { "Unexpected blob name in vault_docs" }
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    putEntryCounted(z, DOCS_PREFIX + storedName, docCipher.openDecrypted(storedName)) { n, buf ->
                        if (n > 0) digest.update(buf, 0, n)
                        size += if (n > 0) n else 0
                    }
                    docs.add(DocManifestEntry(storedName, size, digest.digest().toHex()))
                }

                val settings = exportSettings(context)
                putEntry(z, ENTRY_SETTINGS, ByteArrayInputStream(settings.toString().toByteArray(Charsets.UTF_8)))

                val m = Manifest(
                    format = FORMAT_VERSION,
                    appVersionCode = appVersionCode,
                    createdAt = System.currentTimeMillis(),
                    tables = tables,
                    docs = docs,
                    settingsIncluded = SAFE_PREFS,
                    missingBlobs = missing,
                )
                manifest = m
                putEntry(z, ENTRY_MANIFEST, ByteArrayInputStream(manifestToJson(m).toString().toByteArray(Charsets.UTF_8)))
            }
            return ExportResult(manifest ?: fail("Backup assembly failed."), counting.count)
        } finally {
            stageDir.deleteRecursively()
        }
    }

    /** Streams [input] into one zip entry, observing each chunk via [onChunk]. */
    private fun putEntryCounted(z: ZipOutputStream, name: String, input: InputStream, onChunk: (Int, ByteArray) -> Unit) {
        z.putNextEntry(ZipEntry(name))
        input.use { src ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                z.write(buf, 0, n)
                onChunk(n, buf)
            }
        }
        z.closeEntry()
    }

    private fun putEntry(z: ZipOutputStream, name: String, input: InputStream) =
        putEntryCounted(z, name, input) { _, _ -> }

    private fun exportSettings(context: Context): JSONObject {
        val root = JSONObject()
        for (pref in SAFE_PREFS) {
            val all = context.getSharedPreferences(pref, Context.MODE_PRIVATE).all
            val obj = JSONObject()
            for ((k, v) in all) {
                when (v) {
                    is String -> obj.put(k, v)
                    is Boolean -> obj.put(k, v)
                    is Int -> obj.put(k, v)
                    is Long -> obj.put(k, v)
                    is Float -> obj.put(k, v.toDouble())
                    is Set<*> -> obj.put(k, JSONArray(v.filterIsInstance<String>()))
                    else -> Unit // unknown types are skipped, never guessed
                }
            }
            root.put(pref, obj)
        }
        return root
    }

    // ---------------------------------------------------------------- import

    /**
     * Decrypts, validates and stages a container restore inside [stagingDir]
     * WITHOUT touching the live vault. Nothing is committed until
     * [commitRestore]. Throws IllegalStateException with a user-safe message
     * on wrong passphrase, tampering, or validation failure.
     */
    fun stageImport(
        context: Context,
        input: InputStream,
        passphrase: String,
        rekeyer: DbRekeyer,
        docCipher: DocCipher,
        stagingDir: File,
    ): StagedImport {
        stagingDir.deleteRecursively()
        stagingDir.mkdirs()
        val stagedDocsDir = File(stagingDir, "vault_docs").apply { mkdirs() }
        val plainDb = File(stagingDir, "vault-plain.db")
        val stagedEncryptedDb = File(stagingDir, "finman.db.staged")
        var settings: JSONObject? = null
        var manifest: Manifest? = null
        val extractedDocs = mutableMapOf<String, Pair<Long, String>>() // name -> (size, sha256)

        try {
            val cipherStream = try {
                BackupCrypto.decryptStreamV2(passphrase, BufferedInputStream(input))
            } catch (e: IllegalStateException) {
                throw IllegalStateException("Wrong passphrase or corrupt backup.")
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("Wrong passphrase or corrupt backup.")
            }
            val zip = ZipInputStream(cipherStream)
            try {
                var total = 0L
                var entries = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) fail("Backup has too many entries.")
                    val name = entry.name
                    if (!VALID_ENTRY.matches(name)) fail("Backup contains an unexpected file.")
                    val capped = BoundedEntryStream(zip, MAX_ENTRY_BYTES)
                    when {
                        name == ENTRY_DB -> copyToFile(capped, plainDb) { total += it }
                        name == ENTRY_SETTINGS -> {
                            val bytes = readAllCapped(capped, MAX_MANIFEST_BYTES)
                            total += bytes.size
                            settings = JSONObject(String(bytes, Charsets.UTF_8))
                        }
                        name == ENTRY_MANIFEST -> {
                            val bytes = readAllCapped(capped, MAX_MANIFEST_BYTES)
                            total += bytes.size
                            manifest = parseManifest(bytes)
                        }
                        name.startsWith(DOCS_PREFIX) -> {
                            val storedName = name.removePrefix(DOCS_PREFIX)
                            if (!VALID_DOC_NAME.matches(storedName)) fail("Backup contains an unexpected file.")
                            if (extractedDocs.size >= MAX_DOCS) fail("Backup has too many documents.")
                            val digest = MessageDigest.getInstance("SHA-256")
                            val size = docCipher.encryptTo(stagedDocsDir, storedName, digesting(capped, digest))
                            extractedDocs[storedName] = size to digest.digest().toHex()
                            total += size
                        }
                    }
                    if (total > MAX_TOTAL_BYTES) fail("Backup is too large.")
                    zip.closeEntry()
                }
                // Drain to the very end so the GCM tag is verified before we
                // trust anything staged above.
                val drain = ByteArray(64 * 1024)
                while (zip.read(drain) != -1) Unit
            } catch (e: java.io.IOException) {
                throw IllegalStateException("Wrong passphrase or corrupt backup.")
            } finally {
                runCatching { zip.close() }
            }

            val m = manifest ?: fail("Backup is missing its manifest.")
            if (m.format != FORMAT_VERSION) fail("Unsupported backup format.")
            if (!plainDb.isFile) fail("Backup is missing the vault database.")

            // Cross-check manifest against what was actually extracted.
            if (m.docs.size != extractedDocs.size) fail("Backup is corrupt (document count mismatch).")
            for (doc in m.docs) {
                val actual = extractedDocs[doc.storedName]
                    ?: fail("Backup is corrupt (missing document).")
                if (!actual.second.equals(doc.sha256, ignoreCase = true)) {
                    fail("Backup is corrupt (document checksum mismatch).")
                }
                if (doc.sizeBytes >= 0 && actual.first != doc.sizeBytes) {
                    fail("Backup is corrupt (document size mismatch).")
                }
            }

            // Verify the DB, re-key into the LOCAL device key, verify again.
            val actualTables = rekeyer.verifyPlain(context, plainDb)
                .filterNot { systemTable(it) }
                .toSet()
            if (m.tables.isNotEmpty() && m.tables.keys != actualTables) {
                fail("Backup is corrupt (table mismatch).")
            }
            rekeyer.importPlainToLocalKey(context, plainDb, stagedEncryptedDb)
            rekeyer.verifyEncrypted(context, stagedEncryptedDb)
            plainDb.delete() // plaintext SQLite must not linger

            return StagedImport(stagingDir, stagedEncryptedDb, stagedDocsDir, settings, m)
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            if (e is IllegalStateException) throw e
            throw IllegalStateException(e.message ?: "Restore failed.")
        }
    }

    /**
     * Atomically swaps a verified staged restore into place, keeping
     * .pre-restore safety copies exactly like the legacy path. On any failure
     * mid-swap the previous vault is moved back.
     */
    fun commitRestore(context: Context, staged: StagedImport, docDir: File, dbFile: File) {
        FinManDatabase.close()
        val preDb = File(dbFile.path + ".pre-restore")
        val preDocs = File(docDir.path + ".pre-restore")
        var dbSwapped = false
        var docsSwapped = false
        try {
            if (dbFile.exists()) {
                preDb.delete()
                if (!dbFile.renameTo(preDb)) fail("Could not stage the safety copy.")
                dbSwapped = true
            }
            if (docDir.exists()) {
                preDocs.deleteRecursively()
                if (!docDir.renameTo(preDocs)) fail("Could not stage the safety copy.")
                docsSwapped = true
            }
            if (!staged.stagedEncryptedDb.renameTo(dbFile)) fail("Could not install the restored vault.")
            if (staged.stagedDocsDir.exists() && !staged.stagedDocsDir.renameTo(docDir)) {
                fail("Could not install restored documents.")
            }
            for (suffix in listOf("-wal", "-shm", "-journal")) {
                File(dbFile.path + suffix).delete()
            }
            staged.settings?.let { applySettings(context, it) }
        } catch (e: Exception) {
            // Best-effort rollback: put the pre-restore copies back.
            if (dbSwapped && !dbFile.exists()) runCatching { preDb.renameTo(dbFile) }
            if (docsSwapped && !docDir.exists()) runCatching { preDocs.renameTo(docDir) }
            stagingCleanup(staged)
            if (e is IllegalStateException) throw e
            throw IllegalStateException("Restore failed while installing; previous vault kept.")
        }
        stagingCleanup(staged)
    }

    private fun stagingCleanup(staged: StagedImport) {
        staged.dir.deleteRecursively()
    }

    /** Applies only whitelisted, non-security prefs from a backup. */
    fun applySettings(context: Context, settings: JSONObject) {
        for (pref in SAFE_PREFS) {
            val obj = settings.optJSONObject(pref) ?: continue
            val editor = context.getSharedPreferences(pref, Context.MODE_PRIVATE).edit()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = obj.get(k)) {
                    is String -> editor.putString(k, v)
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putLong(k, v)
                    is Double -> editor.putFloat(k, v.toFloat())
                    is JSONArray -> {
                        val set = (0 until v.length()).map { v.getString(it) }.toSet()
                        editor.putStringSet(k, set)
                    }
                    else -> Unit
                }
            }
            editor.apply()
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun fail(message: String): Nothing = throw IllegalStateException(message)

    private fun copyToFile(input: InputStream, dest: File, onBytes: (Long) -> Unit) {
        dest.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } >= 0) {
                out.write(buf, 0, n)
                onBytes(n.toLong())
            }
        }
    }

    private fun readAllCapped(input: InputStream, cap: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var n: Int
        while (input.read(buf).also { n = it } >= 0) {
            out.write(buf, 0, n)
            if (out.size() > cap) fail("Backup is corrupt (oversized metadata).")
        }
        return out.toByteArray()
    }

    /** Wraps a zip-entry stream: never reads past [cap] and never closes the zip. */
    private class BoundedEntryStream(zip: InputStream, private val cap: Long) : FilterInputStream(zip) {
        private var seen = 0L
        override fun read(): Int {
            val b = super.read()
            if (b >= 0 && ++seen > cap) throw IllegalStateException("Backup is corrupt (oversized entry).")
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                seen += n
                if (seen > cap) throw IllegalStateException("Backup is corrupt (oversized entry).")
            }
            return n
        }
        override fun close() { /* entries must not close the zip */ }
    }

    private fun digesting(input: InputStream, digest: MessageDigest): InputStream =
        object : FilterInputStream(input) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0) digest.update(b, off, n)
                return n
            }
        }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun manifestToJson(m: Manifest): JSONObject {
        val root = JSONObject()
        root.put("format", m.format)
        root.put("appVersionCode", m.appVersionCode)
        root.put("createdAt", m.createdAt)
        val tables = JSONObject()
        for ((t, c) in m.tables) tables.put(t, c)
        root.put("tables", tables)
        val docs = JSONArray()
        for (d in m.docs) {
            docs.put(
                JSONObject()
                    .put("storedName", d.storedName)
                    .put("sizeBytes", d.sizeBytes)
                    .put("sha256", d.sha256),
            )
        }
        root.put("docs", docs)
        root.put("settingsIncluded", JSONArray(m.settingsIncluded))
        root.put("missingBlobs", JSONArray(m.missingBlobs))
        return root
    }

    private fun parseManifest(bytes: ByteArray): Manifest {
        val root = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            fail("Backup is corrupt (bad manifest).")
        }
        val tablesJson = root.optJSONObject("tables") ?: JSONObject()
        val tables = mutableMapOf<String, Int>()
        val tKeys = tablesJson.keys()
        while (tKeys.hasNext()) {
            val k = tKeys.next()
            tables[k] = tablesJson.optInt(k, 0)
        }
        val docsJson = root.optJSONArray("docs") ?: JSONArray()
        val docs = mutableListOf<DocManifestEntry>()
        for (i in 0 until docsJson.length()) {
            val d = docsJson.getJSONObject(i)
            val name = d.optString("storedName", "")
            if (!VALID_DOC_NAME.matches(name)) fail("Backup is corrupt (bad document entry).")
            docs.add(DocManifestEntry(name, d.optLong("sizeBytes", -1), d.optString("sha256", "")))
        }
        val included = mutableListOf<String>()
        val incJson = root.optJSONArray("settingsIncluded") ?: JSONArray()
        for (i in 0 until incJson.length()) included.add(incJson.getString(i))
        val missing = mutableListOf<String>()
        val missJson = root.optJSONArray("missingBlobs") ?: JSONArray()
        for (i in 0 until missJson.length()) missing.add(missJson.getString(i))
        return Manifest(
            format = root.optInt("format", -1),
            appVersionCode = root.optInt("appVersionCode", 0),
            createdAt = root.optLong("createdAt", 0),
            tables = tables,
            docs = docs,
            settingsIncluded = included,
            missingBlobs = missing,
        )
    }

    private class CountingOutputStream(out: OutputStream) : java.io.FilterOutputStream(out) {
        var count = 0L
            private set
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
    }

    internal fun systemTable(name: String): Boolean =
        name in SYSTEM_TABLES || name.startsWith("sqlite_")
}
