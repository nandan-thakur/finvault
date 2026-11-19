package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.BackupCrypto
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.security.FileVault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device runtime regression tests for the paths R8 minification could
 * break silently: the SQLCipher database, Keystore-wrapped keys, BouncyCastle
 * Argon2id backup encryption, and encrypted file storage. Run by CI on an
 * emulator against the MINIFIED RELEASE build (testBuildType = release), so
 * a keep-rule gap fails here instead of in a user's vault.
 *
 * Synthetic data only. Runs on a throwaway emulator, never against a real
 * vault, and performs no backup restore, key reset, or destructive action.
 */
@RunWith(AndroidJUnit4::class)
class CoreRuntimeTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test(timeout = 180_000)
    fun backupCrypto_roundTrip_and_wrongPassphraseRejected() {
        val plain = "synthetic vault blob ₹ test".toByteArray()
        val blob = BackupCrypto.encrypt(plain, "synthetic-passphrase-1")
        assertArrayEquals(plain, BackupCrypto.decrypt(blob, "synthetic-passphrase-1"))
        try {
            BackupCrypto.decrypt(blob, "synthetic-passphrase-2")
            fail("wrong passphrase must throw")
        } catch (_: Exception) {
            // expected: GCM tag mismatch
        }
    }

    @Test(timeout = 180_000)
    fun database_insertAndReadBack_syntheticRow() = runBlocking {
        val db = FinManDatabase.get(context)
        val stamp = System.currentTimeMillis()
        val id = db.vaultDao().insertPassword(
            PasswordEntry(
                title = "ci-synthetic-$stamp",
                username = "ci-user",
                password = "ci-pass",
                url = "ci.example.test",
            ),
        )
        val row = db.vaultDao().getAllPasswords().firstOrNull { it.id == id }
        assertEquals("ci-synthetic-$stamp", row?.title)
        assertEquals("ci-user", row?.username)
        assertTrue(id > 0)
        // Emulator is throwaway; the synthetic row leaves with it.
    }

    @Test(timeout = 180_000)
    fun fileVault_encryptDecryptRoundTrip() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        val (storedName, length) = FileVault.encryptToVault(context, data.inputStream())
        assertEquals(data.size.toLong(), length)
        val cached = FileVault.decryptToCache(context, storedName, "ci-test.bin")
        assertArrayEquals(data, cached.readBytes())
        FileVault.deleteBlob(context, storedName)
        FileVault.wipeCache(context)
    }
}
