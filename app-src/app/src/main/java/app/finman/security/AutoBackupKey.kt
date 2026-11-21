package app.finman.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Recovery key for automatic backups.
 *
 * Auto-backups run without the user present, so they cannot ask for the
 * manual-backup passphrase. Instead the app generates a one-time recovery
 * key, shows it to the user exactly once (they store it somewhere safe), and
 * keeps a copy wrapped by an Android Keystore AES key so the background
 * worker can encrypt new backups. The wrapped copy never leaves the device;
 * the plaintext key is only ever shown in-app, never logged or synced.
 *
 * Losing the recovery key means existing auto-backups can no longer be
 * restored: the user can simply set up a new key, which only affects
 * backups written afterwards.
 */
object AutoBackupKey {
    private const val PREFS = "finman_autobackup_key"
    private const val PREF_CT = "recovery_key_ct"
    private const val PREF_IV = "recovery_key_iv"
    private const val KEY_ALIAS = "finman_autobackup_wrap"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    // Crockford-ish alphabet without ambiguous characters (0/O, 1/I/L).
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Test seam ONLY: JVM/Robolectric has no AndroidKeyStore, so unit tests
     * substitute a software AES key. Production always uses the Keystore key.
     * A unit test using this seam is NOT evidence the Keystore path works.
     */
    internal var wrapKeyOverride: javax.crypto.SecretKey? = null

    private fun getOrCreateWrapKey(): javax.crypto.SecretKey {
        wrapKeyOverride?.let { return it }
        val ks = java.security.KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? java.security.KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    /** True once a recovery key has been confirmed and wrapped on this device. */
    fun exists(context: Context): Boolean =
        prefs(context).getString(PREF_CT, null) != null

    /**
     * Generates a recovery key WITHOUT storing anything, so the setup flow can
     * show it to the user first. Only [store] persists it, after the user
     * confirms they have saved it - an interrupted setup leaves no half-ready
     * credential behind. The returned value must never be logged or sent
     * anywhere.
     */
    fun generate(): String = newRecoveryKey()

    /**
     * Wraps [key] on-device after the user confirms they saved it. The
     * plaintext key itself is what restores backups on a fresh device (the
     * wrapped copy is only for unattended backups on THIS device).
     */
    fun store(context: Context, key: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrapKey())
        val ct = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        prefs(context).edit()
            .putString(PREF_CT, Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    /** Unwraps the recovery key for the background worker. Throws if unset. */
    fun requireKey(context: Context): String {
        val p = prefs(context)
        val ctB64 = p.getString(PREF_CT, null)
            ?: throw IllegalStateException("Automatic backup is not set up yet.")
        val ivB64 = p.getString(PREF_IV, null)
            ?: throw IllegalStateException("Automatic backup is not set up yet.")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateWrapKey(),
            GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivB64, Base64.DEFAULT)),
        )
        return String(cipher.doFinal(Base64.decode(ctB64, Base64.DEFAULT)), Charsets.UTF_8)
    }

    /** Removes the wrapped key (setup reset). Existing backups stay encrypted. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /** "XXXXX-XXXXX-XXXXX-XXXXX" — 20 chars, ~100 bits, readable over the phone. */
    internal fun newRecoveryKey(random: SecureRandom = SecureRandom()): String {
        val chars = CharArray(20) { ALPHABET[random.nextInt(ALPHABET.length)] }
        return chars.toList().chunked(5).joinToString("-") { it.joinToString("") }
    }
}
