package app.finman.backup

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Full-vault container roundtrip across two SIMULATED devices with different
 * storage keys ("fresh install elsewhere"), using synthetic rows only. The
 * production rekeyer (SQLCipher) and FileVault need the Android Keystore and
 * native SQLCipher, which Robolectric cannot run; both are replaced by fakes
 * that preserve the same contract (device-bound encrypted at rest, portable
 * plaintext inside the passphrase-encrypted container).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupContainerTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var root: File

    /** XOR-tagged "device-bound" DB storage: bytes at rest differ per device key. */
    private class FakeRekeyer(private val dbFile: File, private val key: Byte) : BackupContainer.DbRekeyer {
        private fun xor(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { i -> (bytes[i].toInt() xor key.toInt()).toByte() }

        override fun exportPlain(context: android.content.Context, destPlain: File) {
            destPlain.writeBytes(xor(dbFile.readBytes()))
        }
        override fun importPlainToLocalKey(context: android.content.Context, plain: File, destEncrypted: File) {
            destEncrypted.writeBytes(xor(plain.readBytes()))
        }
        override fun verifyPlain(context: android.content.Context, plain: File): List<String> {
            val db = SQLiteDatabase.openDatabase(plain.path, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val tables = mutableListOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                require(tables.isNotEmpty()) { "Backup database is empty or invalid." }
                return tables
            } finally {
                db.close()
            }
        }
        override fun tableCounts(context: android.content.Context, plain: File): Map<String, Int> {
            val db = SQLiteDatabase.openDatabase(plain.path, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val counts = linkedMapOf<String, Int>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name", null).use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0)
                        if (BackupContainer.systemTable(name)) continue
                        db.rawQuery("SELECT COUNT(*) FROM \"$name\"", null).use { cc ->
                            if (cc.moveToFirst()) counts[name] = cc.getInt(0)
                        }
                    }
                }
                return counts
            } finally {
                db.close()
            }
        }
        override fun queryTextColumn(context: android.content.Context, plain: File, table: String, column: String): List<String> {
            val db = SQLiteDatabase.openDatabase(plain.path, null, SQLiteDatabase.OPEN_READONLY)
            try {
                if (!verifyPlain(context, plain).contains(table)) return emptyList()
                val values = mutableListOf<String>()
                db.rawQuery("SELECT \"$column\" FROM \"$table\"", null).use { c ->
                    while (c.moveToNext()) values.add(c.getString(0))
                }
                return values
            } finally {
                db.close()
            }
        }
        override fun verifyEncrypted(context: android.content.Context, encrypted: File) {
            val decoded = xor(encrypted.readBytes())
            val header = decoded.copyOfRange(0, 16)
            assertTrue(
                "staged DB must be a SQLite file",
                String(header) == "SQLite format 3\u0000",
            )
        }
    }

    /** AES-GCM blob store keyed per simulated device, mirroring FileVault's layout. */
    private class FakeDocCipher(private val dir: File, keyBytes: ByteArray) : BackupContainer.DocCipher {
        private val key = SecretKeySpec(keyBytes, "AES")
        private fun cipher(mode: Int, iv: ByteArray): Cipher {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(mode, key, GCMParameterSpec(128, iv))
            return c
        }
        override fun listBlobs(): List<Pair<String, Long>> {
            dir.mkdirs()
            return dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".enc") }
                ?.map { it.name to it.length() }
                ?.sortedBy { it.first }
                ?: emptyList()
        }
        override fun openDecrypted(storedName: String): InputStream {
            val fis = File(dir, storedName).inputStream()
            val iv = ByteArray(12)
            var read = 0
            while (read < 12) {
                val n = fis.read(iv, read, 12 - read)
                if (n < 0) throw IllegalStateException("Truncated blob")
                read += n
            }
            return CipherInputStream(fis, cipher(Cipher.DECRYPT_MODE, iv))
        }
        override fun encryptTo(targetDir: File, storedName: String, input: InputStream): Long {
            targetDir.mkdirs()
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            var total = 0L
            File(targetDir, storedName).outputStream().use { fos ->
                fos.write(iv)
                CipherOutputStream(fos, cipher(Cipher.ENCRYPT_MODE, iv)).use { cos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        cos.write(buf, 0, n)
                        total += n
                    }
                }
            }
            return total
        }
    }

    @Before
    fun setup() {
        root = createTempDir("fmb2test")
    }

    private fun createPlainDb(path: File) {
        val db = SQLiteDatabase.openOrCreateDatabase(path, null)
        db.execSQL("CREATE TABLE cards (id INTEGER PRIMARY KEY, label TEXT, number TEXT, cvv TEXT)")
        db.execSQL("INSERT INTO cards VALUES (1, 'Synthetic test card', '4111111111111111', '000')")
        db.execSQL("CREATE TABLE passwords (id INTEGER PRIMARY KEY, title TEXT, username TEXT)")
        db.execSQL("INSERT INTO passwords VALUES (1, 'Synthetic login', 'user@example.test')")
        db.execSQL("CREATE TABLE ids (id INTEGER PRIMARY KEY, label TEXT)")
        db.execSQL("INSERT INTO ids VALUES (1, 'Synthetic ID')")
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY, title TEXT)")
        db.execSQL("INSERT INTO notes VALUES (1, 'Synthetic note')")
        db.execSQL("CREATE TABLE documents (id INTEGER PRIMARY KEY, name TEXT, storedName TEXT, category TEXT, personName TEXT)")
        db.execSQL("INSERT INTO documents VALUES (1, 'synthetic-a.pdf', 'aaa-1.enc', 'Medical report', 'Asha Synthetic')")
        db.execSQL("INSERT INTO documents VALUES (2, 'synthetic-b.jpg', 'bbb-2.enc', 'Warranty', '')")
        db.close()
    }

    private fun writeBlob(cipher: FakeDocCipher, dir: File, name: String, content: ByteArray) {
        cipher.encryptTo(dir, name, ByteArrayInputStream(content))
    }

    private fun readBlobPlain(cipher: FakeDocCipher, name: String): ByteArray =
        cipher.openDecrypted(name).use { it.readBytes() }

    private fun device(name: String): File = File(root, name).apply { mkdirs() }

    @Test
    fun roundTrip_crossDevice_restoresDbDocsAndSettings() {
        val pass = "synthetic-passphrase-1"
        // Device A: encrypted-at-rest DB (XOR key 0x11) + two blobs under key A.
        val dirA = device("a")
        val dbFileA = File(dirA, "finman.db")
        createPlainDb(File(dirA, "plain-src.db"))
        val plainBytes = File(dirA, "plain-src.db").readBytes()
        dbFileA.writeBytes(plainBytes.map { (it.toInt() xor 0x11).toByte() }.toByteArray())
        val docsA = device("a-docs")
        val cipherA = FakeDocCipher(docsA, ByteArray(32) { 0x0A })
        val docBytes1 = "synthetic pdf payload ₹".toByteArray()
        val docBytes2 = ByteArray(5000) { (it % 251).toByte() }
        writeBlob(cipherA, docsA, "aaa-1.enc", docBytes1)
        writeBlob(cipherA, docsA, "bbb-2.enc", docBytes2)
        val rekeyerA = FakeRekeyer(dbFileA, 0x11)

        context.getSharedPreferences("finman_profile", 0).edit()
            .putString("display_name", "Synthetic User").apply()

        // Export from device A.
        val out = ByteArrayOutputStream()
        val exported = BackupContainer.export(context, out, pass, rekeyerA, cipherA, 6)
        assertEquals(setOf("cards", "passwords", "ids", "notes", "documents"), exported.manifest.tables.keys)
        assertEquals(1, exported.manifest.tables["cards"])
        assertEquals(2, exported.manifest.docs.size)
        assertTrue(exported.manifest.missingBlobs.isEmpty())

        // Wipe the profile pref to prove restore re-applies it.
        context.getSharedPreferences("finman_profile", 0).edit()
            .putString("display_name", "Someone Else").apply()

        // Device B: different keys, pre-existing vault that must be preserved
        // as safety copies.
        val dirB = device("b")
        val dbFileB = File(dirB, "finman.db")
        dbFileB.writeBytes(byteArrayOf(9, 9, 9))
        val docsB = device("b-docs")
        File(docsB, "old.enc").writeBytes(byteArrayOf(7))
        val cipherB = FakeDocCipher(docsB, ByteArray(32) { 0x0B })
        val rekeyerB = FakeRekeyer(File(dirB, "unused.db"), 0x22)

        val staging = File(root, "staging")
        val staged = BackupContainer.stageImport(
            context, ByteArrayInputStream(out.toByteArray()), pass, rekeyerB, cipherB, staging,
        )
        // Staged docs must already be re-encrypted under device B's key and
        // decrypt back to the exact original payloads.
        assertArrayEquals(docBytes1, readBlobPlain(FakeDocCipher(staged.stagedDocsDir, ByteArray(32) { 0x0B }), "aaa-1.enc"))
        assertArrayEquals(docBytes2, readBlobPlain(FakeDocCipher(staged.stagedDocsDir, ByteArray(32) { 0x0B }), "bbb-2.enc"))

        BackupContainer.commitRestore(context, staged, docsB, dbFileB)

        // New DB content equals the original plaintext DB (decoded from B's storage key).
        val restoredPlain = dbFileB.readBytes().map { (it.toInt() xor 0x22).toByte() }.toByteArray()
        assertArrayEquals(plainBytes, restoredPlain)
        assertArrayEquals(docBytes1, readBlobPlain(cipherB, "aaa-1.enc"))
        // Safety copies exist.
        assertTrue(File(dirB, "finman.db.pre-restore").exists())
        assertTrue(File(root, "b-docs.pre-restore").exists())
        // Old doc replaced by restored set.
        assertTrue(!File(docsB, "old.enc").exists())
        // Settings restored.
        assertEquals(
            "Synthetic User",
            context.getSharedPreferences("finman_profile", 0).getString("display_name", null),
        )
        // New document metadata (category taxonomy + personName) survives the
        // cross-device restore, read back column by column from the staged copy.
        val restoredPlainFile = File(dirB, "restored-plain.db")
        restoredPlainFile.writeBytes(restoredPlain)
        assertEquals(
            listOf("Medical report", "Warranty"),
            rekeyerB.queryTextColumn(context, restoredPlainFile, "documents", "category"),
        )
        assertEquals(
            listOf("Asha Synthetic", ""),
            rekeyerB.queryTextColumn(context, restoredPlainFile, "documents", "personName"),
        )
        // No plaintext staging left behind.
        assertTrue(!File(staging, "vault-plain.db").exists())
    }

    @Test
    fun missingBlobOnExport_failsBeforeWriting() {
        val pass = "synthetic-passphrase-1"
        val dirA = device("a2")
        val dbFileA = File(dirA, "finman.db")
        createPlainDb(File(dirA, "plain-src.db"))
        dbFileA.writeBytes(File(dirA, "plain-src.db").readBytes().map { (it.toInt() xor 0x11).toByte() }.toByteArray())
        val docsA = device("a2-docs")
        val cipherA = FakeDocCipher(docsA, ByteArray(32) { 0x0A })
        writeBlob(cipherA, docsA, "aaa-1.enc", "only one blob".toByteArray())
        // documents table references bbb-2.enc too, which is NOT on disk.

        val out = ByteArrayOutputStream()
        try {
            BackupContainer.export(context, out, pass, FakeRekeyer(dbFileA, 0x11), cipherA, 6)
            fail("export must fail when a referenced document blob is missing")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.startsWith("Backup would be incomplete: 1 document file(s)"))
        }
        // Nothing may be written for a partial backup.
        assertEquals(0, out.size())
    }

    @Test
    fun wrongPassphrase_rejected() {
        val container = buildSimpleContainer("right-passphrase-1")
        expectFailure("Wrong passphrase or corrupt backup.") {
            BackupContainer.stageImport(
                context, ByteArrayInputStream(container), "wrong-passphrase-2",
                FakeRekeyer(File(root, "x.db"), 0x1), FakeDocCipher(device("dx"), ByteArray(32)), File(root, "s1"),
            )
        }
    }

    @Test
    fun tamperedCiphertext_rejected() {
        val container = buildSimpleContainer("synthetic-passphrase-1")
        container[container.size - 20] = (container[container.size - 20].toInt() xor 0xFF).toByte()
        expectFailure("Wrong passphrase or corrupt backup.") {
            BackupContainer.stageImport(
                context, ByteArrayInputStream(container), "synthetic-passphrase-1",
                FakeRekeyer(File(root, "x.db"), 0x1), FakeDocCipher(device("dy"), ByteArray(32)), File(root, "s2"),
            )
        }
    }

    @Test
    fun hostileEntryNames_rejected() {
        val pass = "synthetic-passphrase-1"
        val out = ByteArrayOutputStream()
        val cipherStream = BackupCrypto.encryptStreamV2(pass, out)
        val zip = java.util.zip.ZipOutputStream(cipherStream)
        zip.putNextEntry(java.util.zip.ZipEntry("../evil.db"))
        zip.write("nope".toByteArray())
        zip.closeEntry()
        zip.close()
        expectFailure("Backup contains an unexpected file.") {
            BackupContainer.stageImport(
                context, ByteArrayInputStream(out.toByteArray()), pass,
                FakeRekeyer(File(root, "x.db"), 0x1), FakeDocCipher(device("dz"), ByteArray(32)), File(root, "s3"),
            )
        }
    }

    @Test
    fun manifestChecksumMismatch_rejected() {
        val pass = "synthetic-passphrase-1"
        createPlainDb(File(root, "mm-plain.db"))
        val dbBytes = File(root, "mm-plain.db").readBytes()
        val out = ByteArrayOutputStream()
        val cipherStream = BackupCrypto.encryptStreamV2(pass, out)
        val zip = java.util.zip.ZipOutputStream(cipherStream)
        zip.putNextEntry(java.util.zip.ZipEntry("vault.db"))
        zip.write(dbBytes)
        zip.closeEntry()
        zip.putNextEntry(java.util.zip.ZipEntry("docs/aaa-1.enc"))
        zip.write("real payload".toByteArray())
        zip.closeEntry()
        val manifest = JSONObject()
            .put("format", 2)
            .put("appVersionCode", 6)
            .put("createdAt", 1L)
            .put("tables", JSONObject())
            .put(
                "docs",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("storedName", "aaa-1.enc")
                        .put("sizeBytes", 12L)
                        .put("sha256", "0000000000000000000000000000000000000000000000000000000000000000"),
                ),
            )
            .put("settingsIncluded", org.json.JSONArray())
            .put("missingBlobs", org.json.JSONArray())
        zip.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
        zip.write(manifest.toString().toByteArray())
        zip.closeEntry()
        zip.close()
        expectFailure("Backup is corrupt (document checksum mismatch).") {
            BackupContainer.stageImport(
                context, ByteArrayInputStream(out.toByteArray()), pass,
                FakeRekeyer(File(root, "x.db"), 0x1), FakeDocCipher(device("dw"), ByteArray(32)), File(root, "s4"),
            )
        }
    }

    private fun buildSimpleContainer(pass: String): ByteArray {
        val dbFile = File(root, "simple-db-${System.nanoTime()}.db")
        createPlainDb(dbFile)
        val bytes = dbFile.readBytes()
        val out = ByteArrayOutputStream()
        val cipherStream = BackupCrypto.encryptStreamV2(pass, out)
        val zip = java.util.zip.ZipOutputStream(cipherStream)
        zip.putNextEntry(java.util.zip.ZipEntry("vault.db"))
        zip.write(bytes)
        zip.closeEntry()
        val manifest = JSONObject()
            .put("format", 2)
            .put("appVersionCode", 6)
            .put("createdAt", 1L)
            .put("tables", JSONObject())
            .put("docs", org.json.JSONArray())
            .put("settingsIncluded", org.json.JSONArray())
            .put("missingBlobs", org.json.JSONArray())
        zip.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
        zip.write(manifest.toString().toByteArray())
        zip.closeEntry()
        zip.close()
        return out.toByteArray()
    }

    private fun expectFailure(expected: String, block: () -> Unit) {
        try {
            block()
            fail("expected failure: $expected")
        } catch (e: IllegalStateException) {
            assertEquals(expected, e.message)
        }
    }
}
