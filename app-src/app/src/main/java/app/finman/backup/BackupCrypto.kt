package app.finman.backup

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Backup encryption: backup payloads are encrypted with a key derived from a
 * user-chosen backup passphrase via Argon2id. The Keystore is deliberately
 * NOT involved — Keystore keys don't survive reinstall, which is exactly when
 * a backup is needed. Lose the passphrase = lose the backup.
 *
 * Format V1 (legacy, whole-DB blob only):
 *   "FMB1" magic (4) || salt (16) || nonce (12) || AES-256-GCM ciphertext.
 *
 * Format V2 (streaming container, see BackupContainer): the KDF parameters
 * travel in a clear header so future KDF upgrades stay readable; they are
 * authenticated implicitly because changing them changes the derived key and
 * fails the GCM tag.
 *   "FMB2" magic (4) || salt (16) || memKiB (u32 LE) || iterations (u32 LE)
 *   || parallelism (u32 LE) || nonce (12) || AES-256-GCM ciphertext stream.
 */
object BackupCrypto {
    private val MAGIC_V1 = "FMB1".toByteArray()
    val MAGIC_V2 = "FMB2".toByteArray()
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128

    // V2 header: magic + salt + three u32 KDF params + nonce.
    const val V2_HEADER_BYTES = 4 + SALT_BYTES + 12 + NONCE_BYTES

    // Current KDF profile for new V2 backups. Recorded in each header.
    private const val V2_MEM_KIB = 64 * 1024
    private const val V2_ITERATIONS = 4
    private const val V2_PARALLELISM = 4

    // Hard bounds when READING a header from an untrusted file, so a crafted
    // header cannot make us allocate absurd Argon2 memory.
    private const val MAX_MEM_KIB = 1024 * 1024
    private const val MAX_ITERATIONS = 16
    private const val MAX_PARALLELISM = 16

    private fun deriveKey(
        passphrase: String,
        salt: ByteArray,
        memKiB: Int,
        iterations: Int,
        parallelism: Int,
    ): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withSalt(salt)
            .withParallelism(parallelism)
            .withMemoryAsKB(memKiB)
            .withIterations(iterations)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val key = ByteArray(32)
        gen.generateBytes(passphrase.toByteArray(Charsets.UTF_8), key)
        return key
    }

    // ---------- legacy V1 (kept for old backups and Drive compatibility) ----------

    fun encrypt(plain: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt, 32 * 1024, 3, 4), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        val ct = cipher.doFinal(plain)
        return MAGIC_V1 + salt + nonce + ct
    }

    /** Throws on wrong passphrase (GCM tag mismatch) or corrupt data. */
    fun decrypt(blob: ByteArray, passphrase: String): ByteArray {
        require(blob.size > MAGIC_V1.size + SALT_BYTES + NONCE_BYTES) { "Not a FinVault backup" }
        require(isV1(blob)) { "Not a FinVault backup" }
        val salt = blob.copyOfRange(MAGIC_V1.size, MAGIC_V1.size + SALT_BYTES)
        val nonce = blob.copyOfRange(MAGIC_V1.size + SALT_BYTES, MAGIC_V1.size + SALT_BYTES + NONCE_BYTES)
        val ct = blob.copyOfRange(MAGIC_V1.size + SALT_BYTES + NONCE_BYTES, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt, 32 * 1024, 3, 4), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        return cipher.doFinal(ct)
    }

    // ---------- V2 streaming ----------

    fun isV1(blob: ByteArray): Boolean =
        blob.size >= 4 && blob.copyOfRange(0, 4).contentEquals(MAGIC_V1)

    /** Reads the 4-byte magic without consuming the stream (caller keeps reading). */
    fun sniffMagic(input: InputStream): String {
        val buf = ByteArray(4)
        val marked = input.markSupported()
        if (marked) input.mark(4)
        var read = 0
        while (read < 4) {
            val n = input.read(buf, read, 4 - read)
            if (n < 0) break
            read += n
        }
        if (marked) input.reset()
        return when {
            read == 4 && buf.contentEquals(MAGIC_V1) -> "FMB1"
            read == 4 && buf.contentEquals(MAGIC_V2) -> "FMB2"
            else -> "unknown"
        }
    }

    /**
     * Writes the V2 header to [out] and returns a CipherOutputStream already
     * positioned after it. Caller writes the plaintext container through the
     * returned stream and closes it (closing does not close [out]).
     */
    fun encryptStreamV2(passphrase: String, out: OutputStream): CipherOutputStream {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        out.write(MAGIC_V2)
        out.write(salt)
        writeU32(out, V2_MEM_KIB)
        writeU32(out, V2_ITERATIONS)
        out.write(V2_PARALLELISM)
        out.write(ByteArray(3)) // reserved, keeps params 12 bytes aligned
        out.write(nonce)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt, V2_MEM_KIB, V2_ITERATIONS, V2_PARALLELISM), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        return CipherOutputStream(out, cipher)
    }

    /**
     * Validates the V2 header from [input] and returns a decrypting stream
     * over the ciphertext. The GCM tag is verified EXPLICITLY when the stream
     * reaches EOF (javax.crypto.CipherInputStream silently swallows tag
     * failures on some runtimes, so we cannot rely on it); a bad tag surfaces
     * as an IOException meaning "wrong passphrase or corrupt/tampered backup".
     */
    fun decryptStreamV2(passphrase: String, input: InputStream): InputStream {
        val header = ByteArray(V2_HEADER_BYTES)
        var read = 0
        while (read < header.size) {
            val n = input.read(header, read, header.size - read)
            if (n < 0) throw IllegalStateException("Not a FinVault backup")
            read += n
        }
        if (!header.copyOfRange(0, 4).contentEquals(MAGIC_V2)) {
            throw IllegalStateException("Not a FinVault backup")
        }
        val salt = header.copyOfRange(4, 4 + SALT_BYTES)
        val memKiB = readU32(header, 4 + SALT_BYTES)
        val iterations = readU32(header, 4 + SALT_BYTES + 4)
        val parallelism = header[4 + SALT_BYTES + 8].toInt() and 0xFF
        require(memKiB in 8..MAX_MEM_KIB) { "Unsupported backup KDF parameters" }
        require(iterations in 1..MAX_ITERATIONS) { "Unsupported backup KDF parameters" }
        require(parallelism in 1..MAX_PARALLELISM) { "Unsupported backup KDF parameters" }
        val nonce = header.copyOfRange(V2_HEADER_BYTES - NONCE_BYTES, V2_HEADER_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt, memKiB, iterations, parallelism), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        return GcmVerifiedInputStream(input, cipher)
    }

    /**
     * Streaming AES-GCM decryptor that calls Cipher.doFinal() at source EOF
     * and propagates authentication failure as IOException, unlike
     * CipherInputStream which can silently drop tag errors.
     */
    private class GcmVerifiedInputStream(
        private val source: InputStream,
        private val cipher: Cipher,
    ) : InputStream() {
        private val inBuf = ByteArray(64 * 1024)
        private var outBuf: ByteArray = ByteArray(0)
        private var outPos = 0
        private var finished = false

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (true) {
                if (outPos < outBuf.size) {
                    val n = minOf(len, outBuf.size - outPos)
                    System.arraycopy(outBuf, outPos, b, off, n)
                    outPos += n
                    return n
                }
                if (finished) return -1
                val n = source.read(inBuf)
                if (n < 0) {
                    outBuf = try {
                        cipher.doFinal()
                    } catch (e: java.security.GeneralSecurityException) {
                        throw java.io.IOException("Backup authentication failed", e)
                    }
                    finished = true
                    outPos = 0
                    if (outBuf.isEmpty()) return -1
                } else {
                    outBuf = cipher.update(inBuf, 0, n) ?: ByteArray(0)
                    outPos = 0
                }
            }
        }

        override fun close() {
            source.close()
        }
    }

    private fun writeU32(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun readU32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
