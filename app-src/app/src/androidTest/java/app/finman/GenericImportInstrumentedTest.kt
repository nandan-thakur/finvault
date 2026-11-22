package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.export.DocumentImport
import app.finman.export.EncryptedImportStage
import app.finman.export.GenericImportCommit
import app.finman.export.ImportPlan
import app.finman.export.PreparedGenericImport
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Native JCA, SQLCipher and file lifecycle checks, synthetic emulator data only. */
@RunWith(AndroidJUnit4::class)
class GenericImportInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val stages = mutableListOf<EncryptedImportStage>()
    @Before fun setup() {
        FinManDatabase.close()
        listOf("", "-wal", "-shm").forEach { File(context.getDatabasePath("finman.db").path + it).delete() }
        FileVault.vaultDocsDir(context).deleteRecursively()
        File(context.filesDir, "import_pending").deleteRecursively()
    }
    @After fun cleanup() {
        stages.forEach { it.close() }
        FinManDatabase.close()
        File(context.filesDir, "import_pending").deleteRecursively()
    }
    private fun stage() = EncryptedImportStage.create(context.cacheDir).also { stages += it }
    private fun digest(input: InputStream): ByteArray = input.use {
        val hash = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(64 * 1024)
        while (true) { val count = it.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
        hash.digest()
    }

    @Test fun largeEncryptedStageUsesNativeCryptoAndBoundedReads() {
        val size = 20L * 1024 * 1024
        val expected = MessageDigest.getInstance("SHA-256")
        val source = object : InputStream() {
            var position = 0L
            override fun read(): Int = if (position >= size) -1 else (position++ % 251).toInt()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                assertTrue(length <= 64 * 1024)
                if (position >= size) return -1
                val count = minOf(length.toLong(), size - position).toInt()
                for (i in 0 until count) buffer[offset + i] = ((position + i) % 251).toByte()
                expected.update(buffer, offset, count); position += count; return count
            }
        }
        val blob = stage().store(source)
        assertEquals(size, blob.sizeBytes)
        assertArrayEquals(expected.digest(), digest(blob.open()))
    }

    @Test fun realSqlCipherCommitStreamsTheStagedDocument() = runBlocking {
        val bytes = "Synthetic streamed document payload ₹".repeat(10000).toByteArray()
        val blob = stage().store(ByteArrayInputStream(bytes))
        val plan = ImportPlan(logins = listOf(PasswordEntry(title = "Synthetic import", username = "u", password = "p")),
            documents = listOf(DocumentImport("Synthetic.pdf", "Other", "", "application/pdf", bytes.size.toLong(), 1, source = blob)))
        GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch)
        val db = FinManDatabase.get(context)
        assertEquals(1, db.vaultDao().getAllPasswords().size)
        val document = db.documentDao().getAll().single()
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(bytes), digest(FileVault.openDecryptedStream(context, document.storedName)))
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun journalRecoveryFixtureKeepsReferencedNativeBlob() = runBlocking {
        val db = FinManDatabase.get(context)
        db.openHelper.writableDatabase
        val id = UUID.randomUUID().toString()
        val names = List(2) { "imp-$id-${UUID.randomUUID()}.enc" }
        val bytes = "Synthetic committed document".toByteArray()
        names.forEach { FileVault.encryptStreamTo(context, FileVault.vaultDocsDir(context), it, ByteArrayInputStream(bytes)) }
        db.documentDao().insert(DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = bytes.size.toLong(), storedName = names[0], ownerType = null, ownerId = null, createdAt = 1))
        val directory = File(context.filesDir, "import_pending").apply { mkdirs() }
        val marker = File(directory, "$id.pending").apply { writeText(JSONArray(names).toString()) }
        // Reproduce the durable state left after process death, then exercise the real onOpen callback.
        FinManDatabase.close()
        val recovered = FinManDatabase.get(context)
        assertEquals(names[0], recovered.documentDao().getAll().single().storedName)
        assertTrue(File(FileVault.vaultDocsDir(context), names[0]).exists())
        assertFalse(File(FileVault.vaultDocsDir(context), names[1]).exists())
        assertFalse(marker.exists())
        assertArrayEquals(bytes, FileVault.openDecryptedStream(context, names[0]).use { it.readBytes() })
    }

    @Test fun restoreEpochExpiresAnImportPreviewBeforeAnyCommit() = runBlocking {
        val owner = stage()
        val preview = PreparedGenericImport(ImportPlan(), VaultRestoreGate.epoch, owner)
        VaultRestoreGate.replacing(context) { }
        try { GenericImportCommit.apply(context, preview); fail("expected stale import rejection") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("vault changed")) }
        finally { preview.close() }
    }
}
