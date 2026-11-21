package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.BackupContainer
import app.finman.backup.BackupFiles
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.data.FinManDatabase
import app.finman.security.AutoBackupKey
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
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

    /**
     * Every test starts from an empty vault so test order cannot leak rows or
     * blobs between tests (a previous test's restored document blob once made
     * the manifest doc count 2).
     */
    @Before
    fun resetVault() {
        FinManDatabase.close()
        context.getDatabasePath("finman.db").delete()
        FileVault.vaultDocsDir(context).deleteRecursively()
    }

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
        // Document row with the new category/person metadata.
        db.documentDao().insert(
            DocumentEntry(
                name = "Synthetic report.pdf", category = "Medical report",
                personName = "Synthetic Person", mimeType = "application/pdf",
                sizeBytes = docBytes.size.toLong(), storedName = storedName,
                ownerType = null, ownerId = null, createdAt = 1_700_000_000_000L,
            ),
        )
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
        val restoredDocRow = restored.documentDao().getAll()
            .singleOrNull { it.name == "Synthetic report.pdf" }
        assertEquals("Medical report", restoredDocRow?.category)
        assertEquals("Synthetic Person", restoredDocRow?.personName)
        val restoredDoc = FileVault.decryptToCache(context, storedName, "doc.pdf")
        assertArrayEquals(docBytes, restoredDoc.readBytes())
        restoredDoc.delete()
        FinManDatabase.close()
        Unit
    }

    /** Real AndroidKeyStore wrap/unwrap of the auto-backup recovery key. */
    @Test(timeout = 120_000)
    fun autoBackupKey_realKeystoreRoundTrip() {
        AutoBackupKey.clear(context)
        try {
            val key = AutoBackupKey.generate()
            assertTrue(!AutoBackupKey.exists(context))
            AutoBackupKey.store(context, key)
            assertTrue(AutoBackupKey.exists(context))
            assertEquals(key, AutoBackupKey.requireKey(context))
        } finally {
            AutoBackupKey.clear(context)
        }
    }

    /**
     * Auto-backup through the real worker code path, then a fresh-key restore
     * using ONLY the user-held recovery key (wrap key, DB key, file key and
     * wrapped copy all destroyed first).
     */
    @Test(timeout = 300_000)
    fun autoBackupWorker_restoresWithRecoveryKeyOnFreshKeys() = runBlocking {
        val docBytes = "synthetic auto-backup payload".toByteArray()
        val db = FinManDatabase.get(context)
        db.vaultDao().insertCard(
            CardEntry(
                label = "Synthetic auto card", holderName = "TEST USER",
                number = "4012888888881881", expiryMonth = 3, expiryYear = 2031, cvv = "000",
                bank = "Synthetic Bank", cardType = "Debit", network = "Visa", owner = "Me",
            ),
        )
        val (storedName, _) = FileVault.encryptToVault(context, ByteArrayInputStream(docBytes))
        db.documentDao().insert(
            DocumentEntry(
                name = "Synthetic auto doc.pdf", category = "Insurance",
                personName = "Synthetic Person", mimeType = "application/pdf",
                sizeBytes = docBytes.size.toLong(), storedName = storedName,
                ownerType = null, ownerId = null, createdAt = 1_700_000_000_000L,
            ),
        )
        FinManDatabase.close()

        AutoBackupKey.clear(context)
        val recoveryKey = AutoBackupKey.generate()
        AutoBackupKey.store(context, recoveryKey)

        val written = java.io.ByteArrayOutputStream()
        val names = mutableListOf<String>()
        val target = object : app.finman.backup.AutoBackupWorker.BackupTarget {
            override fun writable() = true
            override fun create(name: String): java.io.OutputStream? { names.add(name); return written }
            override fun names(): List<String> = names.toList()
            override fun delete(name: String) = names.remove(name)
        }
        app.finman.backup.AutoBackupWorker.runBackup(
            context,
            app.finman.backup.AutoBackupConfig.Config(enabled = true, folderUri = "content://synthetic/tree/x"),
            app.finman.backup.SqlCipherRekeyer(),
            BackupFiles.FileVaultDocCipher(context),
            target,
        )
        assertEquals(1, names.size)
        assertTrue(written.size() > 0)

        // New phone: every device-bound key and the vault are gone.
        AutoBackupKey.clear(context)
        context.getSharedPreferences("finman_crypto", 0).edit().clear().commit()
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        listOf("finman_db_key", "finman_file_key", "finman_autobackup_wrap").forEach {
            if (ks.containsAlias(it)) ks.deleteEntry(it)
        }
        context.getDatabasePath("finman.db").delete()
        FileVault.vaultDocsDir(context).deleteRecursively()

        val stagingDir = File(context.filesDir, ".restore_stage")
        val staged = BackupContainer.stageImport(
            context, written.toByteArray().inputStream(), recoveryKey,
            app.finman.backup.SqlCipherRekeyer(), BackupFiles.FileVaultDocCipher(context), stagingDir,
        )
        BackupContainer.commitRestore(
            context, staged, FileVault.vaultDocsDir(context), context.getDatabasePath("finman.db"),
        )

        val restored = FinManDatabase.get(context)
        val card = restored.vaultDao().getAllCards().singleOrNull { it.number == "4012888888881881" }
        assertEquals("Synthetic auto card", card?.label)
        val docRow = restored.documentDao().getAll().singleOrNull { it.name == "Synthetic auto doc.pdf" }
        assertEquals("Insurance", docRow?.category)
        assertEquals("Synthetic Person", docRow?.personName)
        val doc = FileVault.decryptToCache(context, storedName, "auto.pdf")
        assertArrayEquals(docBytes, doc.readBytes())
        doc.delete()
        FinManDatabase.close()
        Unit
    }
}
