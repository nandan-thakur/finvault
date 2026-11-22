package app.finman.export

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.backup.VaultRestoreGate
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.security.FileVault
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportOwnerCommitTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: FinManDatabase
    private val pending get() = File(context.filesDir, "import_pending")
    private val encrypt: (Context, File, String, InputStream) -> Long = { _, dir, name, input ->
        File(dir, name).outputStream().use { input.copyTo(it) }
    }
    private val card = CardEntry(id = 701, label = "Synthetic card", holderName = "TEST", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123", owner = "Me")
    private val login = PasswordEntry(id = 701, title = "Synthetic login", username = "test", password = "original", url = "https://example.test")
    private val identity = IdEntry(id = 701, label = "Synthetic ID", idType = "Passport", idNumber = "TEST123", nameOnId = "TEST")
    private fun source() = GenericExportData(cards = listOf(card), logins = listOf(login), ids = listOf(identity),
        documents = listOf("CARD", "PASSWORD", "ID").map { type -> DocumentEntry(name = "$type.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = 4, storedName = "$type-source.enc", ownerType = type, ownerId = 701, createdAt = 1) })
    private suspend fun preview(data: GenericExportData = source()) = planGenericImport(parseGenericCsv(generateGenericCsv(data) { it.storedName }),
        data.documents.associate { it.storedName to byteArrayOf(1, 2, 3, 4) }, GenericImportCommit.existing(context), 2)
    private suspend fun apply(plan: ImportPlan) = GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch, encrypt)
    @Before fun setup() {
        pending.deleteRecursively(); FileVault.vaultDocsDir(context).deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db); db.openHelper.writableDatabase
        ImportFileJournal.recover(context) { emptySet() }
    }
    @After fun cleanup() {
        pending.deleteRecursively(); FileVault.vaultDocsDir(context).deleteRecursively()
        ImportFileJournal.recover(context) { emptySet() }; FinManDatabase.close()
    }
    private suspend fun existingOwners() {
        db.vaultDao().insertCard(card.copy(id = 7))
        db.vaultDao().insertPassword(login.copy(id = 8, password = "current"))
        db.vaultDao().insertId(identity.copy(id = 9))
    }
    private fun noPendingFiles() { assertTrue(pending.listFiles().orEmpty().isEmpty()) }

    @Test fun newOwnersUseInsertedIdsEvenWhenSourceIdsCollideWithLocalRows() = runBlocking {
        db.vaultDao().insertCard(card.copy(label = "Unrelated", number = "5555555555554444"))
        db.vaultDao().insertPassword(login.copy(title = "Unrelated"))
        db.vaultDao().insertId(identity.copy(idNumber = "UNRELATED"))
        val plan = preview(); assertEquals(0, plan.unresolvedOwnerLinks)
        apply(plan)
        val documents = db.documentDao().getAll(); assertEquals(3, documents.size)
        documents.forEach { doc ->
            assertNotEquals(701L, doc.ownerId)
            when (doc.ownerType) {
                "CARD" -> assertEquals(card.number, db.vaultDao().getCard(doc.ownerId!!)!!.number)
                "PASSWORD" -> assertEquals(login.title, db.vaultDao().getPassword(doc.ownerId!!)!!.title)
                "ID" -> assertEquals(identity.idNumber, db.vaultDao().getId(doc.ownerId!!)!!.idNumber)
                else -> fail("missing owner")
            }
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), File(FileVault.vaultDocsDir(context), doc.storedName).readBytes())
        }
        noPendingFiles()
    }
    @Test fun existingOwnersKeepLocalIdsAndTheirCurrentSecrets() = runBlocking {
        existingOwners(); apply(preview())
        assertEquals(mapOf("CARD" to 7L, "PASSWORD" to 8L, "ID" to 9L), db.documentDao().getAll().associate { it.ownerType to it.ownerId })
        assertEquals(1, db.vaultDao().getAllCards().size); assertEquals(1, db.vaultDao().getAllPasswords().size); assertEquals(1, db.vaultDao().getAllIds().size)
        assertEquals("current", db.vaultDao().getPassword(8)!!.password); noPendingFiles()
    }
    private fun changedOwner(type: String, deleted: Boolean) = runBlocking {
        when (type) {
            "CARD" -> db.vaultDao().insertCard(card.copy(id = 7))
            "PASSWORD" -> db.vaultDao().insertPassword(login.copy(id = 8))
            "ID" -> db.vaultDao().insertId(identity.copy(id = 9))
        }
        val sentinel = File(FileVault.vaultDocsDir(context), "keep.enc").apply { writeText("existing bytes") }
        val plan = preview(); assertEquals(0, plan.unresolvedOwnerLinks)
        when (type) {
            "CARD" -> if (deleted) db.vaultDao().deleteCard(7) else db.vaultDao().updateCard(card.copy(id = 7, owner = "Changed"))
            "PASSWORD" -> if (deleted) db.vaultDao().deletePassword(8) else db.vaultDao().updatePassword(login.copy(id = 8, username = "changed"))
            "ID" -> if (deleted) db.vaultDao().deleteId(9) else db.vaultDao().updateId(identity.copy(id = 9, nameOnId = "CHANGED"))
        }
        val before = GenericImportCommit.existing(context)
        try { apply(plan); fail("expected changed-owner rejection") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("linked item changed or was removed")) }
        assertEquals(before, GenericImportCommit.existing(context))
        assertEquals(listOf(sentinel), FileVault.vaultDocsDir(context).listFiles()!!.toList())
        assertEquals("existing bytes", sentinel.readText()); noPendingFiles()
    }
    @Test fun changedCardRollsBackNewRowsAndFiles() = changedOwner("CARD", false)
    @Test fun removedCardRollsBackNewRowsAndFiles() = changedOwner("CARD", true)
    @Test fun changedPasswordRollsBackNewRowsAndFiles() = changedOwner("PASSWORD", false)
    @Test fun removedPasswordRollsBackNewRowsAndFiles() = changedOwner("PASSWORD", true)
    @Test fun changedIdRollsBackNewRowsAndFiles() = changedOwner("ID", false)
    @Test fun removedIdRollsBackNewRowsAndFiles() = changedOwner("ID", true)
    @Test fun unresolvedOwnerIsImportedAsStandaloneWithoutNumericFallback() = runBlocking {
        db.vaultDao().insertCard(card)
        val plan = preview(GenericExportData(documents = listOf(source().documents.first())))
        assertEquals(1, plan.unresolvedOwnerLinks); apply(plan)
        val doc = db.documentDao().getAll().single(); assertNull(doc.ownerType); assertNull(doc.ownerId)
        assertTrue(File(FileVault.vaultDocsDir(context), doc.storedName).isFile); noPendingFiles()
    }
    @Test fun invalidPlannedIndexRollsBackAllNewRowsAndFiles() = runBlocking {
        val plan = preview()
        val doc = plan.documents.first()
        val invalid = plan.copy(documents = listOf(doc.copy(ownerTarget = doc.ownerTarget!!.copy(plannedIndex = 99))))
        try { apply(invalid); fail("expected invalid target rejection") } catch (_: IllegalStateException) { }
        assertEquals(GenericExportData(), GenericImportCommit.existing(context)); assertTrue(FileVault.listBlobs(context).isEmpty()); noPendingFiles()
    }
    @Test fun changedNewOwnerIdentityRollsBackAllNewRowsAndFiles() = runBlocking {
        val plan = preview()
        try { apply(plan.copy(cards = listOf(plan.cards.single().copy(label = "Changed after preview")))); fail("expected identity rejection") }
        catch (_: IllegalStateException) { }
        assertEquals(GenericExportData(), GenericImportCommit.existing(context)); assertTrue(FileVault.listBlobs(context).isEmpty()); noPendingFiles()
    }
    @Test fun unrelatedExistingFieldEditsDoNotInvalidateTheOwnerLink() = runBlocking {
        existingOwners(); val plan = preview()
        db.vaultDao().updateCard(card.copy(id = 7, notes = "Edited note", cvv = "456"))
        apply(plan)
        assertEquals(7L, db.documentDao().getAll().single { it.ownerType == "CARD" }.ownerId)
        assertEquals("Edited note", db.vaultDao().getCard(7)!!.notes); assertEquals("456", db.vaultDao().getCard(7)!!.cvv); noPendingFiles()
    }
}
