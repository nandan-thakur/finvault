package app.finman.documents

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
import app.finman.export.ImportFileJournal
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentRepairTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: FinManDatabase
    private lateinit var original: DocumentEntry
    private val pending get() = File(context.filesDir, "import_pending")
    private val directory get() = FileVault.vaultDocsDir(context)
    private val card = CardEntry(id = 7, label = "Synthetic card", holderName = "TEST", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123")
    private val encrypt: (Context, File, String, InputStream) -> Long = { _, dir, name, source -> File(dir, name).outputStream().use { source.copyTo(it) } }
    @Before fun setup() {
        pending.deleteRecursively(); directory.deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db); db.openHelper.writableDatabase
        ImportFileJournal.recover(context) { emptySet() }
        val row = DocumentEntry(name = "Synthetic.pdf", category = "Medical report", personName = "Me", mimeType = "application/pdf",
            sizeBytes = 99, storedName = "missing.enc", ownerType = "CARD", ownerId = 999, createdAt = 1)
        original = row.copy(id = db.documentDao().insertBlocking(row))
    }
    @After fun cleanup() {
        pending.deleteRecursively(); directory.deleteRecursively(); ImportFileJournal.recover(context) { emptySet() }; FinManDatabase.close()
    }
    private suspend fun replace(expected: DocumentEntry = original, mime: String = "image/png", epoch: Long = VaultRestoreGate.epoch,
        open: () -> InputStream = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
        cipher: (Context, File, String, InputStream) -> Long = encrypt) = DocumentOperations.replaceMissing(context, expected, mime, epoch, open, cipher)
    private suspend fun unchanged(expected: DocumentEntry = original) {
        assertEquals(expected, db.documentDao().getById(original.id)); assertEquals(1, db.documentDao().getAll().size)
        assertTrue(pending.listFiles().orEmpty().isEmpty())
    }
    @Test fun diagnosisReportsMissingFileAndOwnerWithoutMutatingAnything() = runBlocking {
        val health = DocumentOperations.inspect(context, original, VaultRestoreGate.epoch)
        assertEquals(DocumentFileState.MISSING, health.file); assertTrue(health.ownerMissing); assertNull(health.ownerLabel)
        unchanged(); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun diagnosisDistinguishesPresenceFromAWorkingOwner() = runBlocking {
        File(directory, original.storedName).writeText("presence is not crypto validation")
        db.vaultDao().insertCard(card); val row = original.copy(ownerId = 7); db.documentDao().update(row)
        val health = DocumentOperations.inspect(context, row, VaultRestoreGate.epoch)
        assertEquals(DocumentFileState.PRESENT, health.file); assertFalse(health.ownerMissing); assertEquals(card.label, health.ownerLabel)
        unchanged(row)
    }
    @Test fun invalidStorageReferenceDoesNotTraverseOutsideDocumentStorage() = runBlocking {
        val sentinel = File(context.filesDir, "private-sentinel.enc").apply { writeText("keep") }
        val row = original.copy(storedName = "../private-sentinel.enc"); db.documentDao().update(row)
        assertEquals(DocumentFileState.UNAVAILABLE, DocumentOperations.inspect(context, row, VaultRestoreGate.epoch).file)
        assertEquals("keep", sentinel.readText()); unchanged(row); assertTrue(sentinel.delete())
    }
    @Test fun partialOwnerMetadataIsReportedRatherThanGuessed() = runBlocking {
        val row = original.copy(ownerType = null, ownerId = 7); db.documentDao().update(row); db.vaultDao().insertCard(card)
        assertTrue(DocumentOperations.inspect(context, row, VaultRestoreGate.epoch).ownerMissing); unchanged(row)
    }
    @Test fun replacementKeepsIdentityDetailsAndEvenAnUnresolvedOriginalLink() = runBlocking {
        val sentinel = File(directory, "keep.enc").apply { writeText("unrelated") }
        val result = replace()
        assertEquals(original.copy(storedName = result.storedName, sizeBytes = 4, mimeType = "image/png"), result)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), File(directory, result.storedName).readBytes())
        assertEquals("unrelated", sentinel.readText()); unchanged(result)
    }
    @Test fun unknownPickedMimeKeepsTheOriginalMime() = runBlocking {
        assertEquals(original.mimeType, replace(mime = "*/*").mimeType)
    }
    @Test fun aPresentOldFileRefusesReplacementBeforeOpeningInput() = runBlocking {
        val file = File(directory, original.storedName).apply { writeText("keep") }
        try { replace(open = { fail("source must not open"); error("unreachable") }); fail("expected present-file refusal") }
        catch (_: IllegalStateException) { }
        assertEquals("keep", file.readText()); unchanged(); assertEquals(listOf(file.name), directory.list()!!.toList())
    }
    @Test fun aReappearingOldFileIsKeptAndTheProvisionalReplacementIsRemoved() = runBlocking {
        val file = File(directory, original.storedName)
        val changed: (Context, File, String, InputStream) -> Long = { _, dir, name, source ->
            file.writeText("reappeared"); File(dir, name).outputStream().use { source.copyTo(it) }
        }
        try { replace(cipher = changed); fail("expected reappeared-file refusal") } catch (_: IllegalStateException) { }
        assertEquals("reappeared", file.readText()); unchanged(); assertEquals(listOf(file.name), directory.list()!!.toList())
    }
    @Test fun staleMetadataRefusesReplacementBeforeAnyFileWrite() = runBlocking {
        val updated = original.copy(name = "Changed"); db.documentDao().update(updated)
        try { replace(open = { fail("source must not open"); error("unreachable") }); fail("expected changed-document refusal") } catch (_: IllegalStateException) { }
        unchanged(updated); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun metadataChangedWhileStreamingRollsBackOnlyTheNewFile() = runBlocking {
        val updated = original.copy(category = "Changed")
        val changed: (Context, File, String, InputStream) -> Long = { _, dir, name, source ->
            db.documentDao().updateBlocking(updated); File(dir, name).outputStream().use { source.copyTo(it) }
        }
        try { replace(cipher = changed); fail("expected changed-document refusal") } catch (_: IllegalStateException) { }
        unchanged(updated); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun databaseUpdateFailurePreservesTheRowAndRemovesOnlyTheNewFile() = runBlocking {
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_docs BEFORE UPDATE ON documents BEGIN SELECT RAISE(ABORT, 'synthetic rejection'); END")
        try { replace(); fail("expected DB failure") } catch (_: android.database.SQLException) { }
        unchanged(); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun staleRestoreEpochCannotReplaceAFileOrRemoveALink() = runBlocking {
        val epoch = VaultRestoreGate.epoch; VaultRestoreGate.replacing(context) { }
        try { replace(epoch = epoch); fail("expected stale epoch") } catch (_: IllegalStateException) { }
        try { DocumentOperations.updateOwner(context, original, null, epoch); fail("expected stale epoch") } catch (_: IllegalStateException) { }
        unchanged(); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun keepStandaloneChangesOnlyTheOwnerColumnsAndNeverTouchesTheFile() = runBlocking {
        val file = File(directory, original.storedName).apply { writeText("keep") }
        DocumentOperations.updateOwner(context, original, null, VaultRestoreGate.epoch)
        unchanged(original.copy(ownerType = null, ownerId = null)); assertEquals("keep", file.readText())
    }
    @Test fun relinkingSupportsCardPasswordAndIdWithoutReplacingDetailsOrFile() = runBlocking {
        db.vaultDao().insertCard(card)
        db.vaultDao().insertPassword(PasswordEntry(id = 8, title = "Synthetic login", username = "test", password = "secret"))
        db.vaultDao().insertId(IdEntry(id = 9, label = "Synthetic ID", idType = "Passport", idNumber = "TEST123"))
        listOf("CARD" to 7L, "PASSWORD" to 8L, "ID" to 9L).forEach { (type, id) ->
            db.documentDao().update(original)
            val target = DocumentOperations.readOwner(context, type, id, VaultRestoreGate.epoch)!!
            DocumentOperations.updateOwner(context, original, target, VaultRestoreGate.epoch)
            unchanged(original.copy(ownerType = type, ownerId = id))
        }
        assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun changedSelectedOwnerCannotBeAppliedFromAnOldDialog() = runBlocking {
        db.vaultDao().insertCard(card); val target = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        db.vaultDao().updateCard(card.copy(holderName = "CHANGED"))
        try { DocumentOperations.updateOwner(context, original, target, VaultRestoreGate.epoch); fail("expected changed owner") } catch (_: IllegalStateException) { }
        unchanged()
    }
    @Test fun removedSelectedOwnerCannotBeAppliedFromAnOldDialog() = runBlocking {
        db.vaultDao().insertCard(card); val target = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        db.vaultDao().deleteCard(7)
        try { DocumentOperations.updateOwner(context, original, target, VaultRestoreGate.epoch); fail("expected missing owner") } catch (_: IllegalStateException) { }
        unchanged()
    }
    @Test fun indistinguishableOwnerChoicesAreExcludedWithAnExplicitCount() = runBlocking {
        db.vaultDao().insertCard(card); db.vaultDao().insertCard(card.copy(id = 8))
        db.vaultDao().insertCard(card.copy(id = 9, label = "Distinct card"))
        val choices = DocumentOperations.ownerChoices(context, VaultRestoreGate.epoch)
        assertEquals(2, choices.ambiguousCount); assertEquals(9L, choices.items.single().id)
        assertFalse(choices.items.single().description.contains(card.number)); assertTrue(choices.items.single().description.contains("1111"))
    }
    @Test fun staleDocumentCannotLoseItsLinkAfterAnotherEdit() = runBlocking {
        val updated = original.copy(personName = "Changed"); db.documentDao().update(updated)
        try { DocumentOperations.updateOwner(context, original, null, VaultRestoreGate.epoch); fail("expected stale document") } catch (_: IllegalStateException) { }
        unchanged(updated)
    }
    @Test fun cancelledReplacementKeepsTheOriginalRowAndRemovesThePartialFile() = runBlocking {
        val job = Job()
        val input = object : InputStream() {
            override fun read(): Int = error("bulk only")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int { buffer[offset] = 1; job.cancel(); return 1 }
        }
        try { withContext(job) { replace(open = { input }) }; fail("expected cancellation") } catch (_: CancellationException) { }
        unchanged(); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun aReappearingOldOwnerRequiresARecheckBeforeUnlinkOrRelink() = runBlocking {
        db.vaultDao().insertCard(card)
        val selected = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        db.vaultDao().insertCard(card.copy(id = 999, label = "Reappeared", number = "5555555555554444"))
        listOf(null, selected).forEach { target ->
            try { DocumentOperations.updateOwner(context, original, target, VaultRestoreGate.epoch); fail("expected old-owner recheck") }
            catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("available again")) }
            unchanged()
        }
    }
    @Test fun choicesExcludeCardsWithDifferentSecretsButIndistinguishableMaskedLabels() = runBlocking {
        db.vaultDao().insertCard(card)
        db.vaultDao().insertCard(card.copy(id = 8, number = "5555555555551111"))
        val result = DocumentOperations.ownerChoices(context, VaultRestoreGate.epoch)
        assertTrue(result.items.isEmpty()); assertEquals(2, result.ambiguousCount); unchanged()
    }
    @Test fun inventoryListsAffectedRowsAndCountsButNeverDeletesHistoricalFiles() = runBlocking {
        val present = original.copy(id = 0, name = "Present.pdf", storedName = "present.enc", ownerType = null, ownerId = null)
        db.documentDao().insert(present)
        File(directory, "present.enc").writeText("present")
        val orphan = File(directory, "historical.enc").apply { writeText("keep historical bytes") }
        val report = DocumentOperations.inventory(context, VaultRestoreGate.epoch)
        assertEquals(2, report.total); assertEquals(1, report.issues.size); assertEquals(original.id, report.issues.single().first.id)
        assertEquals(DocumentFileState.MISSING, report.issues.single().second.file); assertTrue(report.issues.single().second.ownerMissing)
        assertEquals(1, report.unreferencedFiles); assertEquals("keep historical bytes", orphan.readText())
        assertEquals(2, db.documentDao().getAll().size); assertEquals(original, db.documentDao().getById(original.id))
    }
    @Test fun inventoryReportsInvalidStorageWithoutReadingOutsideTheVault() = runBlocking {
        val row = original.copy(storedName = "../outside.enc", ownerType = "UNKNOWN"); db.documentDao().update(row)
        val report = DocumentOperations.inventory(context, VaultRestoreGate.epoch)
        assertEquals(DocumentFileState.UNAVAILABLE, report.issues.single().second.file)
        assertTrue(report.issues.single().second.ownerMissing); assertEquals(0, report.unreferencedFiles); unchanged(row)
    }
    @Test fun inventoryOwnerExistenceIsScopedByTypeNotJustNumericId() = runBlocking {
        val row = original.copy(ownerType = "PASSWORD", ownerId = 7); db.documentDao().update(row)
        File(directory, row.storedName).writeText("present"); db.vaultDao().insertCard(card)
        assertTrue(DocumentOperations.inventory(context, VaultRestoreGate.epoch).issues.single().second.ownerMissing)
        db.vaultDao().insertPassword(PasswordEntry(id = 7, title = "Present", username = "test", password = "p"))
        assertTrue(DocumentOperations.inventory(context, VaultRestoreGate.epoch).issues.isEmpty()); unchanged(row)
    }
    @Test fun inventoryRejectsAStaleRestoreEpoch() = runBlocking {
        val epoch = VaultRestoreGate.epoch; VaultRestoreGate.replacing(context) { }
        try { DocumentOperations.inventory(context, epoch); fail("expected stale inventory") } catch (_: IllegalStateException) { }
        unchanged()
    }
    @Test fun invalidStorageReferencesCannotBeReplaced() = runBlocking {
        val row = original.copy(storedName = "../keep.enc"); db.documentDao().update(row)
        try { replace(expected = row); fail("expected invalid path") } catch (_: IllegalStateException) { }
        unchanged(row); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun directoryEntriesAreUnavailableAndNeverDeletedOrReplaced() = runBlocking {
        val file = File(directory, original.storedName).apply { mkdirs() }; File(file, "keep").writeText("keep")
        assertEquals(DocumentFileState.UNAVAILABLE, DocumentOperations.inspect(context, original, VaultRestoreGate.epoch).file)
        try { replace(); fail("expected directory refusal") } catch (_: IllegalStateException) { }
        assertEquals("keep", File(file, "keep").readText()); unchanged()
    }
}
