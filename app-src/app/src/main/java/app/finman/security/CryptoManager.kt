package app.finman.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Holds the SQLCipher database passphrase.
 *
 * The passphrase itself is 32 random bytes, AES/GCM-encrypted with a key that
 * lives in the Android Keystore (hardware-backed where available; the key
 * material can never be extracted). Only the ciphertext + IV touch disk, in
 * private SharedPreferences.
 *
 * MVP trade-off (documented, to harden later): the Keystore key is not
 * biometric-bound, so the *app-level* biometric gate in the UI is what keeps
 * casual access out. At-rest encryption still holds: the .db file is useless
 * without the Keystore.
 */
object CryptoManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "finman_db_key"
    private const val FILE_KEY_ALIAS = "finman_file_key"
    private const val PREFS = "finman_crypto"
    private const val PREF_CIPHERTEXT = "db_passphrase_ct"
    private const val PREF_IV = "db_passphrase_iv"
    private const val PREF_FILE_CT = "file_key_ct"
    private const val PREF_FILE_IV = "file_key_iv"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun existingKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw IllegalStateException("The original device encryption key is missing. Existing data has been kept.")
    }

    private fun getOrCreateKey(alias: String = KEY_ALIAS): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        keyGen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return keyGen.generateKey()
    }

    private fun getOrCreateWrappedBytes(
        context: Context,
        ctPref: String,
        ivPref: String,
        keyAlias: String,
    ): ByteArray {
        val p = prefs(context)
        val ctB64 = p.getString(ctPref, null)
        val ivB64 = p.getString(ivPref, null)
        check((ctB64 == null) == (ivB64 == null)) {
            "Vault key information is incomplete. Existing data has been kept; restore a backup or recover the original key information."
        }
        if (ctB64 != null && ivB64 != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                existingKey(keyAlias),
                GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivB64, Base64.DEFAULT)),
            )
            return cipher.doFinal(Base64.decode(ctB64, Base64.DEFAULT))
        }
        val hasData = if (ctPref == PREF_CIPHERTEXT) context.getDatabasePath("finman.db").exists()
            else java.io.File(context.filesDir, "vault_docs").listFiles()?.any { it.isFile } == true
        check(!hasData) { "Vault keys are missing for existing data. No replacement key was created." }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAlias))
        val ct = cipher.doFinal(raw)
        p.edit()
            .putString(ctPref, Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString(ivPref, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit().also { check(it) { "Could not save the vault encryption key." } }
        return raw
    }

    /** Returns the raw SQLCipher passphrase, generating and storing it on first run. */
    fun getDbPassphrase(context: Context): ByteArray =
        getOrCreateWrappedBytes(context, PREF_CIPHERTEXT, PREF_IV, KEY_ALIAS)

    /** Data-encryption key for vault documents, wrapped by its own Keystore key. */
    fun getFileKey(context: Context): ByteArray =
        getOrCreateWrappedBytes(context, PREF_FILE_CT, PREF_FILE_IV, FILE_KEY_ALIAS)
}
