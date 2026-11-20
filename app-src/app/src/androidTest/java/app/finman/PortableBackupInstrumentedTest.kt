package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.BackupContainer
import app.finman.backup.BackupFiles
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device proof of the FMB2 portability contract against REAL SQLCipher and
 * the REAL Android Keystore (runs on CI's emulator, minified release):
 * export from "device A", destroy every device-bound key and the whole vault
 * (simulating a new phone / reinstall), restore, and verify actual content -
 * card row fields and decrypted document bytes, not byte equality.
 *
 * Synthetic data only; runs against the emulator's throwaway app install.
 */
@RunWith(AndroidJUnit4::class)
class PortableBackupInstrumentedTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test(timeout = 300_000)
    fun freshKeyRestore_recoversCardAndDocumentContent() = runBlocking {
        val pass = "synthetic-passphrase-portable"
        val card = CardEntry(
            label = "Synthetic portability card",
            holderName = "TEST USER",
            number = "4111111111111111",
            expiryMonth = 7,
            expiryYear = 2030,
            cvv = "000",
            bank = "Synthetic Bank",
            cardType = "Credit",
            network = "Visa",
            owner = "Me",
        )
        val docBytes = "synthetic statement payload ₹ portability".toByteArray()

        // --- Device A state: real Room DB + real FileVault blob ---
        val db = FinManDatabase.get(context)
        db.vaultDao().insertCard(card)
        val (storedName, _) = FileVault.encryptToVault(context, ByteArrayInputStream(docBytes))
        FinManDatabase.close()

        // --- Export FMB2 ---
        val out = java.io.ByteArrayOutputStream()
        val exportResult = BackupContainer.export(
            context, out, pass, app.finman.backup.SqlCipherRekeyer(),
            BackupFiles.FileVaultDocCipher(context),
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt(),
        )
        assertTrue(exportResult.manifest.tables.keys.contains("cards"))
        assertEquals(1, exportResult.manifest.docs.size)

        // --- Simulate a different device: wipe every device-bound key + vault ---
        context.getSharedPreferences("finman_crypto", 0).edit().clear().commit()
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        ks.deleteEntry("finman_db_key")
        ks.deleteEntry("finman_file_key")
        context.getDatabasePath("finman.db").delete()
        FileVault.vaultDocsDir(context).deleteRecursively()

        // --- Restore onto "device B" ---
        val stagingDir = File(context.filesDir, ".restore_stage")
        val staged = BackupContainer.stageImport(
            context, out.toByteArray().inputStream(), pass,
            app.finman.backup.SqlCipherRekeyer(), BackupFiles.FileVaultDocCipher(context), stagingDir,
        )
        BackupContainer.commitRestore(
            context, staged, FileVault.vaultDocsDir(context), context.getDatabasePath("finman.db"),
        )

        // --- Content assertions on the fresh-key install ---
        val restored = FinManDatabase.get(context)
        val restoredCard = restored.vaultDao().getAllCards().singleOrNull { it.number == "4111111111111111" }
        assertEquals("Synthetic portability card", restoredCard?.label)
        assertEquals("Synthetic Bank", restoredCard?.bank)
        assertEquals("Credit", restoredCard?.cardType)
        assertEquals("Visa", restoredCard?.network)
        assertEquals(7, restoredCard?.expiryMonth)
        assertEquals(2030, restoredCard?.expiryYear)
        val restoredDoc = FileVault.decryptToCache(context, storedName, "doc.pdf")
        assertArrayEquals(docBytes, restoredDoc.readBytes())
        restoredDoc.delete()
        FinManDatabase.close()
        Unit
    }
}
