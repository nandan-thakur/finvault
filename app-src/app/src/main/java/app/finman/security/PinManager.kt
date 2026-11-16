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
 * random salt plus SHA-256(salt || PIN); the PIN itself is never stored.
 */
object PinManager {
    private const val PREFS = "finman_pin"
    private const val KEY_SALT = "salt"
    private const val KEY_HASH = "hash"
    private const val KEY_LENGTH = "length"
    private const val SALT_BYTES = 16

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
            .putString(KEY_HASH, hashHex(salt, pin))
            .putInt(KEY_LENGTH, pin.length)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val p = prefs(context)
        val saltB64 = p.getString(KEY_SALT, null) ?: return false
        val storedHex = p.getString(KEY_HASH, null) ?: return false
        val stored = hexToBytes(storedHex) ?: return false
        val salt = try {
            Base64.decode(saltB64, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            return false
        }
        val candidate = MessageDigest.getInstance("SHA-256").digest(salt + pin.toByteArray(Charsets.UTF_8))
        // Constant-time compare: no early exit on the first differing byte.
        return MessageDigest.isEqual(stored, candidate)
    }

    fun clearPin(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /** Length of the set PIN, or 0 if no PIN is set. */
    fun pinLength(context: Context): Int =
        prefs(context).getInt(KEY_LENGTH, 0)

    private fun hashHex(salt: ByteArray, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(salt + pin.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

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
