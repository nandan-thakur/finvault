package app.finman.security

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * App-level PIN gate.
 *
 * Trust model: this is an app-level gate only, exactly like the biometric
 * gate in [BiometricHelper]. The SQLCipher passphrase stays protected by
 * the Android Keystore (see [CryptoManager]) and is NOT derived from the
 * PIN — knowing or resetting the PIN never re-keys the database, and the
 * PIN hash below cannot decrypt anything on its own. What is stored is a
 * random salt plus PBKDF2-HMAC-SHA256 (600,000 iterations). Legacy hashes
 * upgrade only after the correct PIN is entered. The PIN itself is never stored.
 */
object PinManager {
    private const val PREFS = "finman_pin"
    private const val KEY_SALT = "salt"
    private const val KEY_HASH = "hash"
    private const val KEY_LENGTH = "length"
    private const val SALT_BYTES = 16
    private const val KEY_KDF = "kdf"
    private const val KEY_FAILURES = "failed_attempts"
    private const val KEY_COOLDOWN = "cooldown_until"
    private const val ITERATIONS = 600_000

    private fun derive(salt: ByteArray, pin: String): ByteArray {
        val chars = pin.toCharArray()
        val spec = javax.crypto.spec.PBEKeySpec(chars, salt, ITERATIONS, 256)
        return try { javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword(); chars.fill('\u0000') }
    }

    fun cooldownUntil(context: Context): Long = prefs(context).getLong(KEY_COOLDOWN, 0L)


    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPinSet(context: Context): Boolean =
        prefs(context).getString(KEY_HASH, null) != null

    /**
     * Stores [pin] (4–8 digits). Throws [IllegalArgumentException] for
     * anything else. A fresh random salt is generated on every call, so
     * re-setting the same PIN still changes the stored hash.
     */
    fun setPin(context: Context, pin: String) {
        require(pin.length in 4..8 && pin.all { it.isDigit() }) {
            "PIN must be 4–8 digits"
        }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        prefs(context).edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, derive(salt, pin).joinToString("") { "%02x".format(it) })
            .putInt(KEY_KDF, ITERATIONS)
            .remove(KEY_FAILURES).remove(KEY_COOLDOWN)
            .putInt(KEY_LENGTH, pin.length)
            .commit().also { check(it) { "Could not save PIN." } }
    }

    @Synchronized
    fun verifyPin(context: Context, pin: String): Boolean {
        val p = prefs(context)
        if (cooldownUntil(context) > System.currentTimeMillis()) return false
        val saltB64 = p.getString(KEY_SALT, null) ?: return false
        val storedHex = p.getString(KEY_HASH, null) ?: return false
        val stored = hexToBytes(storedHex) ?: return false
        val salt = try {
            Base64.decode(saltB64, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            return false
        }
        val scheme = p.getInt(KEY_KDF, 0)
        if (scheme != 0 && scheme != ITERATIONS) return false
        val candidate = if (scheme == 0) MessageDigest.getInstance("SHA-256").digest(salt + pin.toByteArray(Charsets.UTF_8))
            else derive(salt, pin)
        val valid = MessageDigest.isEqual(stored, candidate)
        if (valid) {
            if (scheme == 0) setPin(context, pin)
            else p.edit().remove(KEY_FAILURES).remove(KEY_COOLDOWN).commit()
        } else {
            val previous = if (p.getLong(KEY_COOLDOWN, 0) in 1..System.currentTimeMillis()) 0 else p.getInt(KEY_FAILURES, 0)
            val count = previous + 1
            check(p.edit().putInt(KEY_FAILURES, count)
                .putLong(KEY_COOLDOWN, if (count >= 5) System.currentTimeMillis() + 30_000L else 0L).commit()) {
                "Could not save PIN attempt state."
            }
        }
        return valid
    }

    fun clearPin(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /** Length of the set PIN, or 0 if no PIN is set. */
    fun pinLength(context: Context): Int =
        prefs(context).getInt(KEY_LENGTH, 0)

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (e: NumberFormatException) {
            null
        }
    }
}
