package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.BackupContainer
import app.finman.backup.BackupFiles
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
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
 * card, bank-account (every field incl. passwordUpdatedAt), login and note
 * rows plus decrypted document bytes, not byte equality.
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
        val bankPasswordUpdatedAt = 1700000000000L
        val bank = BankAccountEntry(
            label = "Synthetic portability bank",
            bankName = "Synthetic Bank Ltd",
            accountNumber = "50100234567890",
            ifsc = "SYNB0001234",
            branch = "Ranchi Main",
            accountType = "Savings",
            holderName = "TEST USER",
            ibUserId = "synthetic-ib-user",
            ibPassword = "synthetic-ib-pass!",
            passwordUpdatedAt = bankPasswordUpdatedAt,
            notes = "unicode ₹ note\nsecond line",
        )
        val login = PasswordEntry(
            title = "Synthetic portability login",
            username = "synthetic@example.com",
            password = "synthetic-login-pass",
            url = "https://example.com",
            notes = "",
        )
        val note = SecureNoteEntry(
            title = "Synthetic portability note",
            body = "synthetic note body ₹, \"quoted\"",
        )

        // --- Device A state: real Room DB + real FileVault blob ---
        val db = FinManDatabase.get(context)
        db.vaultDao().insertCard(card)
        db.vaultDao().insertBankAccount(bank)
        db.vaultDao().insertPassword(login)
        db.vaultDao().insertNote(note)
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
        assertTrue(exportResult.manifest.tables.keys.contains("bank_accounts"))
        assertTrue(exportResult.manifest.tables.keys.contains("passwords"))
        assertTrue(exportResult.manifest.tables.keys.contains("notes"))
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
        // Bank account: every field, including the password-last-updated
        // date, survives the cross-key roundtrip byte-for-byte.
        val restoredBank = restored.vaultDao().getAllBankAccounts()
            .singleOrNull { it.accountNumber == "50100234567890" }
        assertEquals("Synthetic portability bank", restoredBank?.label)
        assertEquals("Synthetic Bank Ltd", restoredBank?.bankName)
        assertEquals("SYNB0001234", restoredBank?.ifsc)
        assertEquals("Ranchi Main", restoredBank?.branch)
        assertEquals("Savings", restoredBank?.accountType)
        assertEquals("TEST USER", restoredBank?.holderName)
        assertEquals("synthetic-ib-user", restoredBank?.ibUserId)
        assertEquals("synthetic-ib-pass!", restoredBank?.ibPassword)
        assertEquals(bankPasswordUpdatedAt, restoredBank?.passwordUpdatedAt)
        assertEquals("unicode ₹ note\nsecond line", restoredBank?.notes)
        val restoredLogin = restored.vaultDao().getAllPasswords()
            .singleOrNull { it.username == "synthetic@example.com" }
        assertEquals("Synthetic portability login", restoredLogin?.title)
        assertEquals("synthetic-login-pass", restoredLogin?.password)
        val restoredNote = restored.vaultDao().getAllNotes()
            .singleOrNull { it.title == "Synthetic portability note" }
        assertEquals("synthetic note body ₹, \"quoted\"", restoredNote?.body)
        val restoredDoc = FileVault.decryptToCache(context, storedName, "doc.pdf")
        assertArrayEquals(docBytes, restoredDoc.readBytes())
        restoredDoc.delete()
        FinManDatabase.close()
        Unit
    }
}
