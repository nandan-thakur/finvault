package app.finman.export

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A document source that can be consumed without retaining its plaintext in memory. */
interface ImportBlob {
    val sizeBytes: Long
    fun open(): InputStream
}

/**
 * Private-cache staging with an ephemeral encryption key and a separate MAC key.
 * Verify the complete encrypt-then-MAC file before exposing a decrypting stream.
 * CTR avoids providers buffering a whole large GCM document until tag verification.
 * Keys are never persisted. Abandoned cache folders cannot become vault documents.
 */
internal class EncryptedImportStage private constructor(private val directory: File) : Closeable {
    private val encryption = ByteArray(32).also { random.nextBytes(it) }
    private val authentication = ByteArray(32).also { random.nextBytes(it) }
    private val closed = AtomicBoolean()

    fun store(input: InputStream): ImportBlob {
        check(!closed.get()) { "This import preview expired. Choose the export again." }
        val keys = snapshotKeys()
        val file = File(directory, UUID.randomUUID().toString())
        val iv = ByteArray(16).also { random.nextBytes(it) }
        val header = MAGIC + iv
        val mac = mac(keys.second).apply { update(header) }
        val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keys.first, IvParameterSpec(iv))
        }
        var size = 0L
        try {
            file.outputStream().use { output ->
                output.write(header)
                val authenticated = object : FilterOutputStream(output) {
                    override fun write(value: Int) { out.write(value); mac.update(value.toByte()) }
                    override fun write(bytes: ByteArray, offset: Int, length: Int) {
                        out.write(bytes, offset, length); mac.update(bytes, offset, length)
                    }
                    override fun close() { flush() }
                }
                CipherOutputStream(authenticated, cipher).use { encrypted ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        check(!closed.get()) { "This import preview expired. Choose the export again." }
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        encrypted.write(buffer, 0, count)
                        size += count
                    }
                }
                output.write(mac.doFinal())
            }
            return StagedBlob(file, size)
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    private fun snapshotKeys(): Pair<SecretKeySpec, SecretKeySpec> = synchronized(this) {
        check(!closed.get()) { "This import preview expired. Choose the export again." }
        SecretKeySpec(encryption, "AES") to SecretKeySpec(authentication, "HmacSHA256")
    }

    private fun mac(key: SecretKeySpec) = Mac.getInstance("HmacSHA256").apply { init(key) }

    private inner class StagedBlob(private val file: File, override val sizeBytes: Long) : ImportBlob {
        override fun open(): InputStream {
            check(!closed.get()) { "This import preview expired. Choose the export again." }
            val keys = snapshotKeys()
            val input = FileInputStream(file)
            try {
                check(input.channel.size() == MAGIC.size + 16L + sizeBytes + 32) { "The staged document is incomplete. Choose the export again." }
                val header = ByteArray(MAGIC.size + 16)
                readFully(input, header)
                check(header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "Invalid staged document." }
                val mac = mac(keys.second).apply { update(header) }
                val buffer = ByteArray(64 * 1024)
                var remaining = sizeBytes
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    check(count > 0) { "The staged document is incomplete." }
                    mac.update(buffer, 0, count)
                    remaining -= count
                }
                val tag = ByteArray(32)
                readFully(input, tag)
                check(MessageDigest.isEqual(tag, mac.doFinal())) { "The staged document changed. Choose the export again." }
                check(!closed.get()) { "This import preview expired. Choose the export again." }
                input.channel.position(header.size.toLong())
                val bounded = object : FilterInputStream(input) {
                    private var left = sizeBytes
                    override fun read(): Int {
                        if (left == 0L) return -1
                        val next = `in`.read()
                        check(next >= 0) { "The staged document is incomplete." }
                        left--
                        return next
                    }
                    override fun skip(count: Long): Long {
                        val skipped = `in`.skip(minOf(count.coerceAtLeast(0), left))
                        left -= skipped
                        return skipped
                    }
                    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                        if (length == 0) return 0
                        if (left == 0L) return -1
                        val count = `in`.read(bytes, offset, minOf(length.toLong(), left).toInt())
                        check(count > 0) { "The staged document is incomplete." }
                        left -= count
                        return count
                    }
                }
                val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, keys.first, IvParameterSpec(header.copyOfRange(MAGIC.size, header.size)))
                }
                return CipherInputStream(bounded, cipher)
            } catch (failure: Throwable) {
                input.close()
                throw failure
            }
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            synchronized(this) { encryption.fill(0); authentication.fill(0) }
            try { directory.deleteRecursively() } finally { active.remove(directory.absolutePath) }
        }
    }

    companion object {
        private val MAGIC = byteArrayOf(0x46, 0x56, 0x49, 0x53, 1)
        private val random = SecureRandom()
        private val active = ConcurrentHashMap.newKeySet<String>()
        private val validDirectory = Regex("^[0-9a-f-]{36}$")
        private fun root(cacheDir: File) = File(cacheDir, "finman_import_stage")

        @Synchronized fun create(cacheDir: File): EncryptedImportStage {
            cleanupAbandoned(cacheDir)
            val directory = File(root(cacheDir), UUID.randomUUID().toString())
            check(directory.mkdirs()) { "Could not stage this import. Check available storage." }
            active.add(directory.absolutePath)
            return try { EncryptedImportStage(directory) }
            catch (failure: Throwable) { active.remove(directory.absolutePath); directory.deleteRecursively(); throw failure }
        }

        /** Only this staging namespace is eligible, never vault_docs or recovery copies. */
        @Synchronized fun cleanupAbandoned(cacheDir: File) {
            root(cacheDir).listFiles()?.filter {
                it.isDirectory && validDirectory.matches(it.name) && it.absolutePath !in active
            }?.forEach { it.deleteRecursively() }
        }

        private fun readFully(input: InputStream, bytes: ByteArray) {
            var offset = 0
            while (offset < bytes.size) {
                val count = input.read(bytes, offset, bytes.size - offset)
                check(count > 0) { "The staged document is incomplete." }
                offset += count
            }
        }
    }
}
