package app.finman.security

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinHardeningTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val prefs get() = context.getSharedPreferences("finman_pin", Context.MODE_PRIVATE)
    @Before fun clear() { prefs.edit().clear().commit() }
    @Test fun legacyUpgradesOnlyAfterCorrectPin() {
        val salt = ByteArray(16) { it.toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(salt + "1234".toByteArray()).joinToString("") { "%02x".format(it) }
        prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("hash", hash).putInt("length", 4).commit()
        assertFalse(PinManager.verifyPin(context, "9999")); assertEquals(0, prefs.getInt("kdf", 0))
        assertTrue(PinManager.verifyPin(context, "1234")); assertEquals(600000, prefs.getInt("kdf", 0))
        assertNotEquals(hash, prefs.getString("hash", null))
        assertTrue(PinManager.verifyPin(context, "1234"))
    }
    @Test fun persistedCooldownSurvivesNewPreferencesRead() {
        PinManager.setPin(context, "1234")
        repeat(5) { assertFalse(PinManager.verifyPin(context, "9999")) }
        assertTrue(PinManager.cooldownUntil(context) > System.currentTimeMillis())
        assertFalse(PinManager.verifyPin(context, "1234"))
        prefs.edit().putLong("cooldown_until", System.currentTimeMillis() - 1).commit()
        assertTrue(PinManager.verifyPin(context, "1234")); assertEquals(0L, PinManager.cooldownUntil(context))
    }
    @Test fun incompleteWrappedKeyNeverGetsReplaced() {
        val p = context.getSharedPreferences("finman_crypto", Context.MODE_PRIVATE)
        p.edit().clear().putString("db_passphrase_ct", "synthetic-placeholder").commit()
        try { CryptoManager.getDbPassphrase(context); fail("must fail closed") } catch (_: IllegalStateException) { }
        assertEquals("synthetic-placeholder", p.getString("db_passphrase_ct", null)); assertNull(p.getString("db_passphrase_iv", null))
        p.edit().clear().putString("file_key_iv", "synthetic-placeholder").commit()
        try { CryptoManager.getFileKey(context); fail("must fail closed") } catch (_: IllegalStateException) { }
        assertNull(p.getString("file_key_ct", null)); p.edit().clear().commit()
    }
}
