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
    fun encryptToVault(context: Context, input: InputStream): Pair<String, Long> = app.finman.backup.BackupOperations.exclusive {
        val storedName = UUID.randomUUID().toString() + ".enc"
        val out = File(docsDir(context), storedName)
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(context), GCMParameterSpec(GCM_TAG_BITS, iv))
        var total = 0L
        try {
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
        } catch (failure: Throwable) {
            out.delete()
            throw failure
        }
        storedName to total
    }

    /**
     * Decrypts a vault blob into the private cache dir for viewing/sharing.
     * The decrypted file carries the document's ORIGINAL filename (see
     * [safeDisplayName]): FileProvider reports the file's own name as the
     * content-URI display name, so a shared file now arrives with its real
     * name instead of a random "finman_view_…" temp name. The share chooser
     * title already uses the doc name; the received file's name now matches.
     *
     * Each call gets its own subdir (per-doc name + a random suffix), so two
     * docs with the same original name — or a view and a share of the same
     * doc — never overwrite each other. The caller must delete the returned
     * file when done (see [wipeCache]); [wipeCache] removes whole subdirs.
     */
    fun decryptToCache(context: Context, storedName: String, displayName: String): File {
        val epoch = app.finman.backup.VaultRestoreGate.epoch
        check(!app.finman.backup.VaultRestoreGate.busy) { "Vault restore is in progress. Try again shortly." }
        val blob = File(docsDir(context), storedName)
        val dirName = "finman_view_" +
            storedName.removeSuffix(".enc").replace(Regex("[^A-Za-z0-9._-]"), "_") +
            "_" + UUID.randomUUID().toString().take(8)
        val dir = File(context.cacheDir, dirName).apply { mkdirs() }
        val tmp = File(dir, safeDisplayName(displayName))
        try {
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
            check(epoch == app.finman.backup.VaultRestoreGate.epoch && !app.finman.backup.VaultRestoreGate.busy) {
                "The vault changed while opening this document. Try again."
            }
        } catch (failure: Throwable) {
            dir.deleteRecursively()
            throw failure
        }
        return tmp
    }

    /** Strips any directory parts from a display name so it can never escape
     * the cache subdir (a picked file's name is user-controlled input). */
    private fun safeDisplayName(displayName: String): String {
        val base = displayName.substringAfterLast('/').substringAfterLast('\\').trim()
        return if (base.isEmpty() || base == "." || base == "..") "document" else base
    }

    /** The directory holding encrypted document blobs (for backup/restore swaps). */
    fun vaultDocsDir(context: Context): File = docsDir(context)

    /** Lists (storedName, sizeBytes) for every encrypted blob currently on disk. */
    fun listBlobs(context: Context): List<Pair<String, Long>> =
        docsDir(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".enc") }
            ?.map { it.name to it.length() }
            ?.sortedBy { it.first }
            ?: emptyList()

    /**
     * Opens a stream that decrypts a vault blob on the fly (backup export):
     * plaintext exists only in memory, never on disk.
     */
    fun openDecryptedStream(context: Context, storedName: String): InputStream {
        val blob = File(docsDir(context), storedName)
        val fis = blob.inputStream()
        val iv = ByteArray(IV_BYTES)
        var read = 0
        while (read < IV_BYTES) {
            val n = fis.read(iv, read, IV_BYTES - read)
            if (n < 0) { fis.close(); throw IllegalStateException("Truncated vault blob") }
            read += n
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(context), GCMParameterSpec(GCM_TAG_BITS, iv))
        return CipherInputStream(fis, cipher)
    }

    /**
     * Encrypts [input] into a blob with a SPECIFIC [storedName] inside
     * [targetDir] (backup restore staging). Returns plaintext size in bytes.
     * The caller controls the directory so a restore can be staged and then
     * swapped atomically; [targetDir] must already exist.
     */
    fun encryptStreamTo(context: Context, targetDir: File, storedName: String, input: InputStream): Long {
        val out = File(targetDir, storedName)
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
        return total
    }

    fun deleteBlob(context: Context, storedName: String) = app.finman.backup.BackupOperations.exclusive {
        runCatching { File(docsDir(context), storedName).delete() }
    }

    /** Deletes all decrypted view-temp files. Call on lock. Removes whole
     * per-decrypt subdirs, plus any loose legacy "finman_view_…" temp files
     * left by earlier builds. */
    fun wipeCache(context: Context) {
        runCatching {
            context.cacheDir.listFiles { f -> f.name.startsWith("finman_view_") }
                ?.forEach { f -> if (f.isDirectory) f.deleteRecursively() else f.delete() }
        }
    }
}
