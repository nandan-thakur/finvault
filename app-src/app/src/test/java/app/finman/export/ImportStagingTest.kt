package app.finman.export

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportStagingTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: FinManDatabase
    private val active = mutableListOf<ImportFileJournal>()
    private val stages = mutableListOf<EncryptedImportStage>()
    private val pending get() = File(context.filesDir, "import_pending")
    @Before fun setup() {
        pending.deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db)
        db.openHelper.writableDatabase
        ImportFileJournal.recover(context, emptySet<String>()::toSet)
    }
    @After fun cleanup() {
        active.forEach { it.complete() }; stages.forEach { it.close() }
        pending.deleteRecursively()
        FileVault.vaultDocsDir(context).listFiles()?.filter { it.name.startsWith("imp-") || it.name == "keep.enc" }?.forEach { it.deleteRecursively() }
        ImportFileJournal.recover(context) { emptySet() }
        FinManDatabase.close()
    }
    private fun doc(name: String) = DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf",
        sizeBytes = 4, storedName = name, ownerType = null, ownerId = null, createdAt = 1)
    private fun crashMarker(count: Int): Pair<File, List<File>> {
        val id = UUID.randomUUID().toString()
        val names = List(count) { "imp-$id-${UUID.randomUUID()}.enc" }
        pending.mkdirs()
        val marker = File(pending, "$id.pending").apply { writeText(JSONArray(names).toString()) }
        return marker to names.map { File(FileVault.vaultDocsDir(context), it).apply { writeText("synthetic encrypted bytes") } }
    }
    private fun stage() = EncryptedImportStage.create(context.cacheDir).also { stages += it }
    private val encrypt: (android.content.Context, File, String, java.io.InputStream) -> Long = { _, dir, name, input ->
        File(dir, name).outputStream().use { input.copyTo(it) }
    }

    @Test fun recoveryDeletesOnlyUnreferencedFilesOwnedByItsMarker() {
        val (marker, files) = crashMarker(2)
        val sentinel = File(FileVault.vaultDocsDir(context), "keep.enc").apply { writeText("keep") }
        db.documentDao().insertBlocking(doc(files[0].name))
        ImportFileJournal.recover(context, db.openHelper.writableDatabase)
        assertTrue(files[0].exists()); assertFalse(files[1].exists()); assertTrue(sentinel.exists()); assertFalse(marker.exists())
    }

    @Test fun activeImportMarkerCannotBeRecoveredOutFromUnderItsWriter() {
        val journal = ImportFileJournal.begin(context, 1, db.openHelper.writableDatabase).also { active += it }
        val file = File(FileVault.vaultDocsDir(context), journal.names.single()).apply { writeText("new") }
        ImportFileJournal.recover(context, db.openHelper.writableDatabase)
        assertTrue(file.exists()); assertEquals(1, pending.listFiles()!!.count { it.name.endsWith(".pending") })
        journal.rollback(db.openHelper.writableDatabase); assertFalse(file.exists())
    }

    @Test fun markerCannotClaimAnUnrelatedExistingBlob() {
        val sentinel = File(FileVault.vaultDocsDir(context), "keep.enc").apply { writeText("keep") }
        val marker = File(pending.apply { mkdirs() }, "${UUID.randomUUID()}.pending").apply { writeText(JSONArray(listOf(sentinel.name)).toString()) }
        ImportFileJournal.recover(context, db.openHelper.writableDatabase)
        assertTrue(sentinel.exists()); assertTrue(marker.exists()); assertNotNull(ImportFileJournal.warning)
    }

    @Test fun failedDeletionKeepsMarkerForALaterRecovery() {
        val (marker, files) = crashMarker(1)
        files[0].delete(); files[0].mkdirs(); File(files[0], "keep").writeText("not a blob")
        ImportFileJournal.recover(context, db.openHelper.writableDatabase)
        assertTrue(marker.exists()); assertTrue(files[0].isDirectory); assertNotNull(ImportFileJournal.warning)
    }

    @Test fun completingACommittedImportNeverDeletesItsFiles() {
        val journal = ImportFileJournal.begin(context, 1, db.openHelper.writableDatabase).also { active += it }
        val file = File(FileVault.vaultDocsDir(context), journal.names.single()).apply { writeText("committed") }
        db.documentDao().insertBlocking(doc(file.name)); journal.complete()
        ImportFileJournal.recover(context, db.openHelper.writableDatabase)
        assertTrue(file.exists()); assertTrue(pending.listFiles().orEmpty().isEmpty())
    }

    @Test fun stagedZipDoesNotPutProvisionalFilesInTheLiveVault() {
        val bytes = "synthetic document".toByteArray()
        val data = GenericExportData(documents = listOf(doc("source.enc")))
        val zip = ByteArrayOutputStream()
        PlaintextZip.writeZip(data, { ByteArrayInputStream(bytes) }, zip)
        val before = FileVault.listBlobs(context)
        val parsed = GenericImportCommit.parseStaged(ByteArrayInputStream(zip.toByteArray()), stage())
        val plan = planGenericImport(parsed.first, existing = GenericExportData(), now = 2, sources = parsed.second)
        assertTrue(plan.documents.single().blob.isEmpty()); assertNotNull(plan.documents.single().source)
        assertArrayEquals(bytes, plan.documents.single().source!!.open().use { it.readBytes() })
        assertEquals(before, FileVault.listBlobs(context))
    }

    @Test fun synchronousCommitInsertsRowsAndStreamsStagedDocument() = runBlocking {
        val bytes = "synthetic streamed document".toByteArray()
        val source = stage().store(ByteArrayInputStream(bytes))
        val plan = ImportPlan(logins = listOf(PasswordEntry(title = "Synthetic", username = "u", password = "p")),
            documents = listOf(DocumentImport("Synthetic.pdf", "Other", "", "application/pdf", bytes.size.toLong(), 1, source = source)))
        GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch, encrypt)
        assertEquals(1, db.vaultDao().getAllPasswords().size)
        val inserted = db.documentDao().getAll().single()
        assertArrayEquals(bytes, File(FileVault.vaultDocsDir(context), inserted.storedName).readBytes())
        assertTrue(pending.listFiles().orEmpty().isEmpty())
    }

    @Test fun databaseFailureRollsBackRowsAndOnlyItsNewFiles() = runBlocking {
        val sentinel = File(FileVault.vaultDocsDir(context), "keep.enc").apply { writeText("keep") }
        val login = PasswordEntry(id = 42, title = "Synthetic", username = "u", password = "p")
        val plan = ImportPlan(logins = listOf(login, login), documents = listOf(
            DocumentImport("Synthetic", "Other", "", "application/pdf", 4, 1, blob = byteArrayOf(1, 2, 3, 4))))
        try { GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch, encrypt); fail("expected DB constraint") }
        catch (_: android.database.SQLException) { }
        assertTrue(db.vaultDao().getAllPasswords().isEmpty()); assertTrue(db.documentDao().getAll().isEmpty())
        assertTrue(FileVault.vaultDocsDir(context).listFiles().orEmpty().all { it == sentinel })
        assertTrue(pending.listFiles().orEmpty().isEmpty())
    }

    @Test fun fileFailureCleansAnEarlierProvisionalFileBeforeAnyRowsCommit() = runBlocking {
        val first = DocumentImport("first", "Other", "", "*/*", 1, 1, blob = byteArrayOf(1))
        val second = first.copy(source = object : ImportBlob {
            override val sizeBytes = 1L
            override fun open(): java.io.InputStream = throw java.io.IOException("synthetic input failure")
        })
        val before = FileVault.listBlobs(context)
        try { GenericImportCommit.applyPlan(context, ImportPlan(documents = listOf(first, second)), VaultRestoreGate.epoch, encrypt); fail("expected source failure") }
        catch (_: java.io.IOException) { }
        assertEquals(before, FileVault.listBlobs(context)); assertTrue(db.documentDao().getAll().isEmpty())
        assertTrue(pending.listFiles().orEmpty().isEmpty())
    }

    @Test fun staleRestoreEpochCannotCommitAPreview() = runBlocking {
        val old = VaultRestoreGate.epoch
        VaultRestoreGate.replacing(context) { }
        try { GenericImportCommit.applyPlan(context, ImportPlan(), old, encrypt); fail("expected expired preview") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("vault changed")) }
    }
}
