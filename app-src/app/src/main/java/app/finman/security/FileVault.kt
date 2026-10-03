package app.finman.security

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted file storage for vault documents.
 *
 * Each file is AES-256-GCM encrypted with a dedicated data key (held via
 * [CryptoManager]) and stored under the app's private files dir. Layout of a
 * blob: 12-byte IV || ciphertext. Plaintext only ever exists in the app's
 * private cache dir, briefly, while viewing.
 */
object FileVault {
    private const val DIR = "vault_docs"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12

    private fun key(context: Context): SecretKey =
        SecretKeySpec(CryptoManager.getFileKey(context), "AES")

    private fun docsDir(context: Context): File =
        File(context.filesDir, DIR).apply { mkdirs() }

    /**
     * Encrypts [input] into the vault. Returns (storedName, sizeBytes).
     * The stored name is random and reveals nothing.
     */
    fun encryptToVault(context: Context, input: InputStream): Pair<String, Long> {
        val storedName = UUID.randomUUID().toString() + ".enc"
        val out = File(docsDir(context), storedName)
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(context), GCMParameterSpec(GCM_TAG_BITS, iv))
        var total = 0L
        out.outputStream().use { fos ->
            fos.write(iv)
            CipherOutputStream(fos, cipher).use { cos ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    cos.write(buf, 0, n)
                    total += n
                }
            }
        }
        return storedName to total
    }

    /**
     * Decrypts a vault blob into the private cache dir for viewing.
     * The caller must delete the returned file when done (see [wipeCache]).
     */
    fun decryptToCache(context: Context, storedName: String, displayName: String): File {
        val blob = File(docsDir(context), storedName)
        val ext = displayName.substringAfterLast('.', "")
        val tmp = File.createTempFile("finman_view_", if (ext.isNotEmpty()) ".$ext" else "", context.cacheDir)
        blob.inputStream().use { fis ->
            val iv = ByteArray(IV_BYTES)
            var read = 0
            while (read < IV_BYTES) {
                val n = fis.read(iv, read, IV_BYTES - read)
                if (n < 0) throw IllegalStateException("Truncated vault blob")
                read += n
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(context), GCMParameterSpec(GCM_TAG_BITS, iv))
            CipherInputStream(fis, cipher).use { cis ->
                tmp.outputStream().use { out -> cis.copyTo(out) }
            }
        }
        return tmp
    }

    fun deleteBlob(context: Context, storedName: String) {
        runCatching { File(docsDir(context), storedName).delete() }
    }

    /** Deletes all decrypted view-temp files. Call on lock. */
    fun wipeCache(context: Context) {
        runCatching {
            context.cacheDir.listFiles { f -> f.name.startsWith("finman_view_") }
                ?.forEach { it.delete() }
        }
    }
}
