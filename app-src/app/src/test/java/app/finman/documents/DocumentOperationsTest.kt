package app.finman.documents

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.backup.VaultRestoreGate
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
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
class DocumentOperationsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: FinManDatabase
    private val pending get() = File(context.filesDir, "import_pending")
    private val draft = NewDocument("Synthetic.pdf", "Medical report", "Me", "application/pdf", null)
    private val card = CardEntry(id = 7, label = "Synthetic card", holderName = "TEST", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123")
    private val encrypt: (Context, File, String, InputStream) -> Long = { _, dir, name, source -> File(dir, name).outputStream().use { source.copyTo(it) } }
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
    private suspend fun add(value: NewDocument = draft, epoch: Long = VaultRestoreGate.epoch,
        open: () -> InputStream = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }) = DocumentOperations.add(context, value, epoch, open, encrypt)
    private fun clean() {
        assertTrue(pending.listFiles().orEmpty().isEmpty()); assertTrue(FileVault.listBlobs(context).isEmpty())
        assertEquals(0, db.openHelper.writableDatabase.query("SELECT count(*) FROM documents").use { it.moveToFirst(); it.getInt(0) })
    }
    @Test fun standaloneAddCommitsActualSizeAndMetadataTogether() = runBlocking {
        val result = add(); assertTrue(result.id > 0)
        assertEquals(result, db.documentDao().getById(result.id)); assertEquals(4L, result.sizeBytes)
        assertEquals(draft.name, result.name); assertEquals(draft.category, result.category); assertEquals(draft.person, result.personName)
        assertNull(result.ownerType); assertNull(result.ownerId)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), File(FileVault.vaultDocsDir(context), result.storedName).readBytes())
        assertTrue(pending.listFiles().orEmpty().isEmpty())
    }
    @Test fun attachmentRechecksTheSameOwnerInsideTheCommit() = runBlocking {
        db.vaultDao().insertCard(card)
        val owner = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        val result = add(draft.copy(owner = owner)); assertEquals("CARD", result.ownerType); assertEquals(7L, result.ownerId)
    }
    @Test fun sourceReadFailureLeavesNoRowsOrNewFiles() = runBlocking {
        try { add(open = { object : InputStream() { override fun read(): Int = throw java.io.IOException("synthetic failure") } }); fail("expected input failure") }
        catch (_: java.io.IOException) { }; clean()
    }
    @Test fun sourceOpenFailureLeavesNoRowsOrNewFiles() = runBlocking {
        try { add(open = { throw java.io.IOException("synthetic open failure") }); fail("expected input failure") }
        catch (_: java.io.IOException) { }; clean()
    }
    @Test fun databaseFailureRollsBackOnlyTheNewFile() = runBlocking {
        val sentinel = File(FileVault.vaultDocsDir(context), "keep.enc").apply { writeText("keep") }
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_docs BEFORE INSERT ON documents BEGIN SELECT RAISE(ABORT, 'synthetic rejection'); END")
        try { add(); fail("expected DB failure") } catch (_: android.database.SQLException) { }
        assertEquals(listOf(sentinel), FileVault.vaultDocsDir(context).listFiles()!!.toList())
        assertTrue(db.documentDao().getAll().isEmpty()); assertTrue(pending.listFiles().orEmpty().isEmpty())
    }
    @Test fun changedOwnerCannotReceiveAnAttachmentFromAnOldPreview() = runBlocking {
        db.vaultDao().insertCard(card)
        val owner = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        db.vaultDao().updateCard(card.copy(holderName = "CHANGED"))
        try { add(draft.copy(owner = owner)); fail("expected changed owner") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("linked item changed")) }; clean()
    }
    @Test fun removedOwnerCannotLeaveADanglingNewAttachment() = runBlocking {
        db.vaultDao().insertCard(card)
        val owner = DocumentOperations.readOwner(context, "CARD", 7, VaultRestoreGate.epoch)
        db.vaultDao().deleteCard(7)
        try { add(draft.copy(owner = owner)); fail("expected removed owner") } catch (_: IllegalStateException) { }; clean()
    }
    @Test fun restoreEpochExpiresThePickedDocumentBeforeAnyInputRead() = runBlocking {
        val epoch = VaultRestoreGate.epoch; VaultRestoreGate.replacing(context) { }
        try { add(epoch = epoch, open = { fail("input must not open"); error("unreachable") }); fail("expected stale picker") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("vault changed")) }; clean()
    }
    @Test fun cancellationDuringReadingRollsBackThePartialFile() = runBlocking {
        val job = Job()
        val source = object : InputStream() {
            override fun read(): Int = error("bulk only")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int { buffer[offset] = 1; job.cancel(); return 1 }
        }
        try { withContext(job) { add(open = { source }) }; fail("expected cancellation") } catch (_: CancellationException) { }; clean()
    }
    @Test fun missingInvalidOrPartialOwnerReferencesAreRejected() = runBlocking {
        assertNull(DocumentOperations.readOwner(context, null, null, VaultRestoreGate.epoch))
        listOf("CARD" to 7L, "UNKNOWN" to 7L, "CARD" to 0L, null to 7L, "ID" to null).forEach { (type, id) ->
            try { DocumentOperations.readOwner(context, type, id, VaultRestoreGate.epoch); fail("expected unavailable owner") }
            catch (_: IllegalStateException) { } catch (_: IllegalArgumentException) { }
        }; clean()
    }
    @Test fun blankNamesAreRejectedBeforeCreatingFiles() = runBlocking {
        try { add(draft.copy(name = "  "), open = { fail("input must not open"); error("unreachable") }); fail("expected name validation") }
        catch (_: IllegalArgumentException) { }; clean()
    }
    @Test fun sourceIsClosedWhenEncryptionFails() = runBlocking {
        var closed = false
        val source = object : ByteArrayInputStream(byteArrayOf(1, 2, 3)) { override fun close() { closed = true; super.close() } }
        try { DocumentOperations.add(context, draft, VaultRestoreGate.epoch, { source }, { _, _, _, _ -> throw java.io.IOException("synthetic cipher failure") }); fail("expected failure") }
        catch (_: java.io.IOException) { }
        assertTrue(closed); clean()
    }
}
