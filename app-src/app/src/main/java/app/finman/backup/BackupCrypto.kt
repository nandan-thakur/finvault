package app.finman.backup

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Backup encryption: the vault DB file is encrypted with a key derived from
 * a user-chosen backup passphrase via Argon2id. The Keystore is deliberately
 * NOT involved — Keystore keys don't survive reinstall, which is exactly when
 * a backup is needed. Lose the passphrase = lose the backup.
 *
 * Format: "FMB1" magic (4) || salt (16) || nonce (12) || AES-256-GCM ciphertext.
 */
object BackupCrypto {
    private val MAGIC = "FMB1".toByteArray()
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private fun deriveKey(passphrase: String, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withSalt(salt)
            .withParallelism(4)
            .withMemoryAsKB(32 * 1024)
            .withIterations(3)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val key = ByteArray(32)
        gen.generateBytes(passphrase.toByteArray(Charsets.UTF_8), key)
        return key
    }

    fun encrypt(plain: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        val ct = cipher.doFinal(plain)
        return MAGIC + salt + nonce + ct
    }

    /** Throws on wrong passphrase (GCM tag mismatch) or corrupt data. */
    fun decrypt(blob: ByteArray, passphrase: String): ByteArray {
        require(blob.size > MAGIC.size + SALT_BYTES + NONCE_BYTES) { "Not a FinVault backup" }
        require(blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "Not a FinVault backup" }
        val salt = blob.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val nonce = blob.copyOfRange(MAGIC.size + SALT_BYTES, MAGIC.size + SALT_BYTES + NONCE_BYTES)
        val ct = blob.copyOfRange(MAGIC.size + SALT_BYTES + NONCE_BYTES, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(deriveKey(passphrase, salt), "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce),
        )
        return cipher.doFinal(ct)
    }
}
