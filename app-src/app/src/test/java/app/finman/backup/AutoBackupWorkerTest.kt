package app.finman.backup

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.finman.security.AutoBackupKey
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RoboConfig

/**
 * Auto-backup worker core: failure safety (folder revoked, partial writes),
 * no-deletion guarantees, and a full-content restore of the produced
 * container on a simulated fresh device using only the recovery key.
 * Mirrors BackupContainerTest's fake rekeyer/cipher so the real container
 * path runs.
 */
@RunWith(RobolectricTestRunner::class)
@RoboConfig(sdk = [34])
class AutoBackupWorkerTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var root: File

    private class FakeRekeyer(private val dbFile: File, private val key: Byte) : BackupContainer.DbRekeyer {
        private fun xor(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { i -> (bytes[i].toInt() xor key.toInt()).toByte() }
        override fun exportPlain(context: android.content.Context, destPlain: File) {
            destPlain.writeBytes(xor(dbFile.readBytes()))
        }
        override fun importPlainToLocalKey(context: android.content.Context, plain: File, destEncrypted: File) {
            destEncrypted.writeBytes(xor(plain.readBytes()))
        }
        override fun verifyPlain(context: android.content.Context, plain: File): List<String> = listOf("documents")
        override fun tableCounts(context: android.content.Context, plain: File): Map<String, Int> = emptyMap()
        override fun queryTextColumn(context: android.content.Context, plain: File, table: String, column: String): List<String> = emptyList()
        override fun verifyEncrypted(context: android.content.Context, encrypted: File) {}
    }

    private class FakeDocCipher(private val dir: File, keyBytes: ByteArray) : BackupContainer.DocCipher {
        private val key = SecretKeySpec(keyBytes, "AES")
        private fun cipher(mode: Int, iv: ByteArray): Cipher {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(mode, key, GCMParameterSpec(128, iv))
            return c
        }
        override fun listBlobs(): List<Pair<String, Long>> {
            dir.mkdirs()
            return dir.listFiles()?.filter { it.isFile && it.name.endsWith(".enc") }
                ?.map { it.name to it.length() }?.sortedBy { it.first } ?: emptyList()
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

    /** Filesystem-backed target; knobs simulate revocation and write faults. */
    private class FileBackupTarget(
        val dir: File,
        var writable: Boolean = true,
        var failCreate: Boolean = false,
        var failOnWrite: Boolean = false,
    ) : AutoBackupWorker.BackupTarget {
        override fun writable(): Boolean = writable
        override fun create(name: String): OutputStream? {
            if (failCreate) return null
            val file = File(dir, name)
            val raw = FileOutputStream(file)
            if (!failOnWrite) return raw
            return object : OutputStream() {
                override fun write(b: Int) { throw java.io.IOException("simulated write fault") }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    throw java.io.IOException("simulated write fault")
                }
                override fun close() { raw.close() }
            }
        }
        override fun names(): List<String> = dir.list()?.toList() ?: emptyList()
        override fun delete(name: String): Boolean = File(dir, name).delete()
    }

    @Before
    fun setup() {
        root = createTempDir("abwtest")
        AutoBackupKey.wrapKeyOverride = javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        AutoBackupKey.clear(context)
        context.getSharedPreferences("finman_autobackup", 0).edit().clear().apply()
    }

    @After
    fun teardown() {
        AutoBackupKey.clear(context)
        context.getSharedPreferences("finman_autobackup", 0).edit().clear().apply()
    }

    private fun config() = AutoBackupConfig.Config(
        enabled = true, folderUri = "unused",
        frequency = AutoBackupConfig.Frequency.DAILY,
    )

    /** Seeds a device-A vault: XOR-keyed DB with one document row + one blob. */
    private fun seedDeviceA(): Triple<FakeRekeyer, FakeDocCipher, ByteArray> {
        val dirA = File(root, "a").apply { mkdirs() }
        val plainDb = File(dirA, "plain.db")
        val db = SQLiteDatabase.openOrCreateDatabase(plainDb, null)
        db.execSQL("CREATE TABLE documents (id INTEGER PRIMARY KEY, name TEXT, storedName TEXT, category TEXT, personName TEXT)")
        db.execSQL("INSERT INTO documents VALUES (1, 'report.pdf', 'doc-1.enc', 'Medical report', 'Asha Synthetic')")
        db.close()
        val dbFile = File(dirA, "finman.db")
        dbFile.writeBytes(plainDb.readBytes().map { (it.toInt() xor 0x11).toByte() }.toByteArray())
        val docsDir = File(root, "a-docs")
        val cipher = FakeDocCipher(docsDir, ByteArray(32) { 0x0A })
        val blob = "synthetic medical payload ₹".toByteArray()
        cipher.encryptTo(docsDir, "doc-1.enc", ByteArrayInputStream(blob))
        return Triple(FakeRekeyer(dbFile, 0x11), cipher, blob)
    }

    @Test
    fun `backup file restores fully on a simulated fresh device`() {
        val (rekeyerA, cipherA, blob) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder").apply { mkdirs() }
        val target = FileBackupTarget(folder)

        val message = AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)
        assertTrue(message.startsWith("Automatic backup saved"))
        val produced = folder.listFiles()!!.single { it.name.endsWith(".fmb2") }

        // Fresh device: different DB key, different doc key, recovery key typed in.
        val passphrase = AutoBackupKey.requireKey(context)
        val dirB = File(root, "b").apply { mkdirs() }
        val dbFileB = File(dirB, "finman.db")
        val docsB = File(root, "b-docs")
        val staged = BackupContainer.stageImport(
            context, produced.inputStream(), passphrase,
            FakeRekeyer(File(dirB, "unused.db"), 0x22), FakeDocCipher(docsB, ByteArray(32) { 0x0B }),
            File(root, "staging"),
        )
        BackupContainer.commitRestore(context, staged, docsB, dbFileB)

        val restoredPlain = dbFileB.readBytes().map { (it.toInt() xor 0x22).toByte() }.toByteArray()
        val plainDb = SQLiteDatabase.openDatabase(
            File(dirB, "restored.db").apply { writeBytes(restoredPlain) }.path,
            null, SQLiteDatabase.OPEN_READONLY,
        )
        val person = plainDb.rawQuery("SELECT personName FROM documents", null).use {
            it.moveToFirst(); it.getString(0)
        }
        val category = plainDb.rawQuery("SELECT category FROM documents", null).use {
            it.moveToFirst(); it.getString(0)
        }
        plainDb.close()
        assertEquals("Asha Synthetic", person)
        assertEquals("Medical report", category)
        assertArrayEquals(blob, FakeDocCipher(docsB, ByteArray(32) { 0x0B }).openDecrypted("doc-1.enc").use { it.readBytes() })
    }

    @Test
    fun `revoked folder fails without touching existing backups`() {
        val (rekeyerA, cipherA, _) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder2").apply { mkdirs() }
        File(folder, "finvault-backup-20261101-0200.fmb2").writeBytes(byteArrayOf(1))
        val target = FileBackupTarget(folder, writable = false)

        try {
            AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)
            fail("revoked folder must fail")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        assertTrue(File(folder, "finvault-backup-20261101-0200.fmb2").exists())
        assertEquals(listOf("finvault-backup-20261101-0200.fmb2"), target.names())
    }

    @Test
    fun `failed copy deletes the partial target file`() {
        val (rekeyerA, cipherA, _) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder3").apply { mkdirs() }
        val target = FileBackupTarget(folder, failOnWrite = true)

        try {
            AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)
            fail("write fault must fail")
        } catch (e: java.io.IOException) {
            // expected
        }
        assertEquals(emptyList<String>(), target.names())
    }

    @Test
    fun `create failure leaves nothing behind`() {
        val (rekeyerA, cipherA, _) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder4").apply { mkdirs() }
        val target = FileBackupTarget(folder, failCreate = true)
        try {
            AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)
            fail("create failure must fail")
        } catch (e: IllegalStateException) {
            // expected
        }
        assertEquals(emptyList<String>(), target.names())
    }

    @Test
    fun `successful run never deletes other files in the folder`() {
        val (rekeyerA, cipherA, _) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder5").apply { mkdirs() }
        File(folder, "finvault-backup-20261101-0200.fmb2").writeBytes(byteArrayOf(1))
        File(folder, "unrelated.txt").writeBytes(byteArrayOf(2))
        val target = FileBackupTarget(folder)

        AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)

        assertTrue(File(folder, "finvault-backup-20261101-0200.fmb2").exists())
        assertTrue(File(folder, "unrelated.txt").exists())
        assertEquals(3, target.names().size)
    }

    @Test
    fun `same-minute collision gets a unique name and never overwrites`() {
        val (rekeyerA, cipherA, _) = seedDeviceA()
        AutoBackupKey.store(context, AutoBackupKey.generate())
        val folder = File(root, "folder6").apply { mkdirs() }
        // Occupy the names for this minute and the next so a minute rollover
        // during the test cannot make it pass vacuously.
        val now = System.currentTimeMillis()
        val taken = listOf(now, now + 60_000).map { AutoBackupSchedule.fileName(it) }
        taken.forEach { File(folder, it).writeBytes(byteArrayOf(9)) }
        val target = FileBackupTarget(folder)

        AutoBackupWorker.runBackup(context, config(), rekeyerA, cipherA, target)

        taken.forEach { assertEquals(listOf<Byte>(9), File(folder, it).readBytes().toList()) }
        assertEquals(3, target.names().size)
        val added = target.names().first { it !in taken }
        assertTrue(added.endsWith("-2.fmb2"))
        assertTrue(File(folder, added).length() > 1)
    }

    @Test
    fun `failure record does not overwrite last success`() {
        AutoBackupConfig.recordSuccess(context, "ok at noon")
        AutoBackupConfig.recordFailure(context, "disk full")
        val success = AutoBackupConfig.lastSuccess(context)
        val failure = AutoBackupConfig.lastFailure(context)
        assertNotNull(success)
        assertNotNull(failure)
        assertEquals("ok at noon", success!!.message)
        assertEquals("disk full", failure!!.message)
    }
}
