package app.finman.export

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class EncryptedImportStageTest {
    private lateinit var cache: File
    private val stages = mutableListOf<EncryptedImportStage>()
    @Before fun setup() { cache = Files.createTempDirectory("finvault-import-test").toFile() }
    @After fun cleanup() { stages.forEach { it.close() }; cache.deleteRecursively() }
    private fun stage() = EncryptedImportStage.create(cache).also { stages += it }
    private fun storedFiles() = File(cache, "finman_import_stage").walkTopDown().filter { it.isFile }.toList()
    private fun rejects(blob: ImportBlob) {
        try { blob.open().use { it.read() }; fail("expected authenticated-stage rejection") }
        catch (_: IllegalStateException) { }
    }

    @Test fun roundtripUsesEncryptedBytesAndIndependentStreams() {
        val plaintext = "Synthetic private document payload repeated for visibility".repeat(100).toByteArray()
        val blob = stage().store(ByteArrayInputStream(plaintext))
        assertEquals(plaintext.size.toLong(), blob.sizeBytes)
        assertFalse(storedFiles().single().readBytes().toString(Charsets.ISO_8859_1).contains("Synthetic private document"))
        assertArrayEquals(plaintext, blob.open().use { it.readBytes() })
        assertArrayEquals(plaintext, blob.open().use { it.readBytes() })
    }

    @Test fun emptyDocumentRoundtrips() {
        val blob = stage().store(ByteArrayInputStream(byteArrayOf()))
        assertEquals(0, blob.open().use { it.readBytes().size })
    }

    @Test fun changedCiphertextIsRejectedBeforeStreamIsReturned() {
        val blob = stage().store(ByteArrayInputStream(ByteArray(1000) { 42 }))
        val file = storedFiles().single()
        val bytes = file.readBytes(); bytes[50] = (bytes[50].toInt() xor 1).toByte(); file.writeBytes(bytes)
        rejects(blob)
    }

    @Test fun changedHeaderAndTagAreRejected() {
        val blob = stage().store(ByteArrayInputStream(ByteArray(100)))
        val file = storedFiles().single(); val original = file.readBytes()
        val header = original.copyOf(); header[8] = (header[8].toInt() xor 1).toByte(); file.writeBytes(header); rejects(blob)
        val tag = original.copyOf(); tag[tag.lastIndex] = (tag.last().toInt() xor 1).toByte(); file.writeBytes(tag); rejects(blob)
    }

    @Test fun truncatedAndExtendedFilesAreRejected() {
        val blob = stage().store(ByteArrayInputStream(ByteArray(100)))
        val file = storedFiles().single(); val original = file.readBytes()
        file.writeBytes(original.dropLast(1).toByteArray()); rejects(blob)
        file.writeBytes(original + byteArrayOf(0)); rejects(blob)
    }

    @Test fun anotherSessionCannotAuthenticateTheFile() {
        val first = stage().store(ByteArrayInputStream(ByteArray(100) { 1 }))
        val old = storedFiles().single()
        val second = stage().store(ByteArrayInputStream(ByteArray(100) { 2 }))
        val other = storedFiles().single { it != old }; old.copyTo(other, overwrite = true)
        rejects(second)
        assertEquals(1, first.open().use { it.read() })
    }

    @Test fun closingPreviewRemovesOnlyItsCacheAndExpiresHandles() {
        val owner = stage(); val blob = owner.store(ByteArrayInputStream(ByteArray(100)))
        val sentinel = File(cache, "vault_docs/keep.enc").apply { parentFile.mkdirs(); writeText("keep") }
        owner.close(); assertTrue(storedFiles().isEmpty()); rejects(blob); assertTrue(sentinel.exists())
    }

    @Test fun abandonedCleanupSkipsActiveSessionsAndOtherNamespaces() {
        val blob = stage().store(ByteArrayInputStream(byteArrayOf(7)))
        val orphan = File(cache, "finman_import_stage/${UUID.randomUUID()}").apply { mkdirs() }
        File(orphan, "old-ciphertext").writeBytes(ByteArray(40))
        val other = File(cache, "unrelated/keep").apply { parentFile.mkdirs(); writeText("keep") }
        EncryptedImportStage.cleanupAbandoned(cache)
        assertFalse(orphan.exists()); assertTrue(other.exists()); assertEquals(7, blob.open().use { it.read() })
    }

    @Test fun failedInputRemovesItsPartialStageFile() {
        val source = object : InputStream() {
            var reads = 0
            override fun read(): Int = throw IOException("synthetic failure")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (reads++ > 0) throw IOException("synthetic failure")
                b.fill(1, off, off + len); return len
            }
        }
        try { stage().store(source); fail("expected source failure") } catch (_: IOException) { }
        assertTrue(storedFiles().isEmpty())
    }

    @Test fun largeDocumentUsesBoundedReadsAndStreamingVerification() {
        val size = 20L * 1024 * 1024
        val expected = MessageDigest.getInstance("SHA-256")
        val source = object : InputStream() {
            var position = 0L
            override fun read(): Int = if (position >= size) -1 else (position++ % 251).toInt()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                assertTrue(len <= 64 * 1024)
                if (position >= size) return -1
                val count = minOf(len.toLong(), size - position).toInt()
                for (i in 0 until count) b[off + i] = ((position + i) % 251).toByte()
                expected.update(b, off, count); position += count; return count
            }
        }
        val blob = stage().store(source)
        val actual = MessageDigest.getInstance("SHA-256")
        blob.open().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; actual.update(buffer, 0, n) }
        }
        assertEquals(size, blob.sizeBytes); assertArrayEquals(expected.digest(), actual.digest())
    }
}
