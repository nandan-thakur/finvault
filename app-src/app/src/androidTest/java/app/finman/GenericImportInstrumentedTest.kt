package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.data.CardEntry
import app.finman.data.IdEntry
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.export.DocumentImport
import app.finman.export.EncryptedImportStage
import app.finman.export.GenericImportCommit
import app.finman.export.ImportPlan
import app.finman.export.PreparedGenericImport
import app.finman.export.GenericExportData
import app.finman.export.PlaintextZip
import app.finman.export.generateGenericCsv
import app.finman.export.parseGenericCsv
import app.finman.export.planGenericImport
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Native JCA, SQLCipher and file lifecycle checks, synthetic emulator data only. */
@RunWith(AndroidJUnit4::class)
class GenericImportInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val stages = mutableListOf<EncryptedImportStage>()
    @Before fun setup() {
        FinManDatabase.close()
        listOf("", "-wal", "-shm").forEach { File(context.getDatabasePath("finman.db").path + it).delete() }
        FileVault.vaultDocsDir(context).deleteRecursively()
        File(context.filesDir, "import_pending").deleteRecursively()
    }
    @After fun cleanup() {
        stages.forEach { it.close() }
        FinManDatabase.close()
        File(context.filesDir, "import_pending").deleteRecursively()
    }
    private fun stage() = EncryptedImportStage.create(context.cacheDir).also { stages += it }
    private fun digest(input: InputStream): ByteArray = input.use {
        val hash = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(64 * 1024)
        while (true) { val count = it.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
        hash.digest()
    }

    @Test fun largeEncryptedStageUsesNativeCryptoAndBoundedReads() {
        val size = 20L * 1024 * 1024
        val expected = MessageDigest.getInstance("SHA-256")
        val source = object : InputStream() {
            var position = 0L
            override fun read(): Int = if (position >= size) -1 else (position++ % 251).toInt()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                assertTrue(length <= 64 * 1024)
                if (position >= size) return -1
                val count = minOf(length.toLong(), size - position).toInt()
                for (i in 0 until count) buffer[offset + i] = ((position + i) % 251).toByte()
                expected.update(buffer, offset, count); position += count; return count
            }
        }
        val blob = stage().store(source)
        assertEquals(size, blob.sizeBytes)
        assertArrayEquals(expected.digest(), digest(blob.open()))
    }

    @Test fun realSqlCipherCommitStreamsTheStagedDocument() = runBlocking {
        val bytes = "Synthetic streamed document payload ₹".repeat(10000).toByteArray()
        val blob = stage().store(ByteArrayInputStream(bytes))
        val plan = ImportPlan(logins = listOf(PasswordEntry(title = "Synthetic import", username = "u", password = "p")),
            documents = listOf(DocumentImport("Synthetic.pdf", "Other", "", "application/pdf", bytes.size.toLong(), 1, source = blob)))
        GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch)
        val db = FinManDatabase.get(context)
        assertEquals(1, db.vaultDao().getAllPasswords().size)
        val document = db.documentDao().getAll().single()
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(bytes), digest(FileVault.openDecryptedStream(context, document.storedName)))
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun journalRecoveryFixtureKeepsReferencedNativeBlob() = runBlocking {
        val db = FinManDatabase.get(context)
        db.openHelper.writableDatabase
        val id = UUID.randomUUID().toString()
        val names = List(2) { "imp-$id-${UUID.randomUUID()}.enc" }
        val bytes = "Synthetic committed document".toByteArray()
        names.forEach { FileVault.encryptStreamTo(context, FileVault.vaultDocsDir(context), it, ByteArrayInputStream(bytes)) }
        db.documentDao().insert(DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = bytes.size.toLong(), storedName = names[0], ownerType = null, ownerId = null, createdAt = 1))
        val directory = File(context.filesDir, "import_pending").apply { mkdirs() }
        val marker = File(directory, "$id.pending").apply { writeText(JSONArray(names).toString()) }
        // Reproduce the durable state left after process death, then exercise the real onOpen callback.
        FinManDatabase.close()
        val recovered = FinManDatabase.get(context)
        assertEquals(names[0], recovered.documentDao().getAll().single().storedName)
        assertTrue(File(FileVault.vaultDocsDir(context), names[0]).exists())
        assertFalse(File(FileVault.vaultDocsDir(context), names[1]).exists())
        assertFalse(marker.exists())
        assertArrayEquals(bytes, FileVault.openDecryptedStream(context, names[0]).use { it.readBytes() })
    }

    private fun ownerSource() = GenericExportData(
        cards = listOf(CardEntry(id = 701, label = "Synthetic card", holderName = "TEST", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123")),
        logins = listOf(PasswordEntry(id = 701, title = "Synthetic login", username = "test", password = "original", url = "https://example.test")),
        ids = listOf(IdEntry(id = 701, label = "Synthetic ID", idType = "Passport", idNumber = "TEST123", nameOnId = "TEST")),
        documents = listOf("CARD", "PASSWORD", "ID").map { type -> DocumentEntry(name = "$type.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = 4, storedName = "$type-source.enc", ownerType = type, ownerId = 701, createdAt = 1) },
    )
    private suspend fun existingNativeOwners() {
        val data = ownerSource(); val dao = FinManDatabase.get(context).vaultDao()
        dao.insertCard(data.cards.single().copy(id = 7)); dao.insertPassword(data.logins.single().copy(id = 8, password = "current")); dao.insertId(data.ids.single().copy(id = 9))
    }
    private suspend fun ownerPreview(data: GenericExportData = ownerSource()) = planGenericImport(parseGenericCsv(generateGenericCsv(data) { it.storedName }),
        data.documents.associate { it.storedName to byteArrayOf(1, 2, 3, 4) }, GenericImportCommit.existing(context), 2)

    @Test fun nativeZipRoundtripRemapsAllOwnerTypesWithNumericCollisions() = runBlocking {
        val data = ownerSource(); val dao = FinManDatabase.get(context).vaultDao()
        dao.insertCard(data.cards.single().copy(number = "5555555555554444"))
        dao.insertPassword(data.logins.single().copy(title = "Unrelated")); dao.insertId(data.ids.single().copy(idNumber = "UNRELATED"))
        val output = ByteArrayOutputStream()
        PlaintextZip.writeZip(data, { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }, output)
        val parsed = GenericImportCommit.parseStaged(ByteArrayInputStream(output.toByteArray()), stage())
        val plan = planGenericImport(parsed.first, existing = GenericImportCommit.existing(context), now = 2, sources = parsed.second)
        assertEquals(0, plan.unresolvedOwnerLinks)
        GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch)
        val documents = FinManDatabase.get(context).documentDao().getAll(); assertEquals(3, documents.size)
        documents.forEach { doc ->
            assertNotEquals(701L, doc.ownerId)
            when (doc.ownerType) {
                "CARD" -> assertEquals(data.cards.single().number, dao.getCard(doc.ownerId!!)!!.number)
                "PASSWORD" -> assertEquals(data.logins.single().title, dao.getPassword(doc.ownerId!!)!!.title)
                "ID" -> assertEquals(data.ids.single().idNumber, dao.getId(doc.ownerId!!)!!.idNumber)
                else -> fail("missing owner")
            }
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), FileVault.openDecryptedStream(context, doc.storedName).use { it.readBytes() })
        }
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun nativeExistingOwnerMappingKeepsLocalIdsAndSecrets() = runBlocking {
        existingNativeOwners(); val plan = ownerPreview()
        assertEquals(0, plan.unresolvedOwnerLinks); GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch)
        val db = FinManDatabase.get(context)
        assertEquals(mapOf("CARD" to 7L, "PASSWORD" to 8L, "ID" to 9L), db.documentDao().getAll().associate { it.ownerType to it.ownerId })
        assertEquals("current", db.vaultDao().getPassword(8)!!.password)
        assertEquals(1, db.vaultDao().getAllCards().size); assertEquals(1, db.vaultDao().getAllPasswords().size); assertEquals(1, db.vaultDao().getAllIds().size)
    }

    @Test fun nativeChangedOwnerRollsBackRowsAndOnlyNewEncryptedFiles() = runBlocking {
        existingNativeOwners(); val data = ownerSource()
        val extra = PasswordEntry(title = "Must roll back", username = "new", password = "p")
        val plan = ownerPreview(data.copy(logins = data.logins + extra))
        val dao = FinManDatabase.get(context).vaultDao()
        dao.updateCard(dao.getCard(7)!!.copy(label = "Changed after preview"))
        FileVault.encryptStreamTo(context, FileVault.vaultDocsDir(context), "keep.enc", ByteArrayInputStream(byteArrayOf(9, 8, 7)))
        val before = FileVault.listBlobs(context)
        try { GenericImportCommit.applyPlan(context, plan, VaultRestoreGate.epoch); fail("expected changed-owner rejection") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("linked item changed or was removed")) }
        assertEquals(1, dao.getAllPasswords().size); assertTrue(FinManDatabase.get(context).documentDao().getAll().isEmpty())
        assertEquals(before, FileVault.listBlobs(context))
        assertArrayEquals(byteArrayOf(9, 8, 7), FileVault.openDecryptedStream(context, "keep.enc").use { it.readBytes() })
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun nativeDocumentPickerCommitEncryptsAndLinksAtomically() = runBlocking {
        existingNativeOwners()
        val epoch = VaultRestoreGate.epoch
        val owner = app.finman.documents.DocumentOperations.readOwner(context, "CARD", 7, epoch)
        val bytes = "Synthetic picked document ₹".toByteArray()
        val draft = app.finman.documents.NewDocument("Synthetic.pdf", "Other", "Me", "application/pdf", owner)
        val result = app.finman.documents.DocumentOperations.add(context, draft, epoch, { ByteArrayInputStream(bytes) })
        assertEquals(result, FinManDatabase.get(context).documentDao().getById(result.id))
        assertEquals("CARD", result.ownerType); assertEquals(7L, result.ownerId); assertEquals(bytes.size.toLong(), result.sizeBytes)
        assertArrayEquals(bytes, FileVault.openDecryptedStream(context, result.storedName).use { it.readBytes() })
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun nativeChangedPickerOwnerRollsBackTheNewEncryptedFile() = runBlocking {
        existingNativeOwners()
        val epoch = VaultRestoreGate.epoch
        val owner = app.finman.documents.DocumentOperations.readOwner(context, "CARD", 7, epoch)
        FinManDatabase.get(context).vaultDao().deleteCard(7)
        val before = FileVault.listBlobs(context)
        try {
            app.finman.documents.DocumentOperations.add(context,
                app.finman.documents.NewDocument("Synthetic.pdf", "Other", "", "application/pdf", owner), epoch,
                { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) })
            fail("expected missing owner")
        } catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("linked item changed")) }
        assertEquals(before, FileVault.listBlobs(context)); assertTrue(FinManDatabase.get(context).documentDao().getAll().isEmpty())
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun nativeMissingFileReplacementPreservesMetadataAndEncryptsTheNewContent() = runBlocking {
        val db = FinManDatabase.get(context)
        val row = DocumentEntry(name = "Synthetic.pdf", category = "Medical report", personName = "Me", mimeType = "application/pdf",
            sizeBytes = 99, storedName = "missing.enc", ownerType = "CARD", ownerId = 999, createdAt = 1)
        val original = row.copy(id = db.documentDao().insert(row))
        val kept = byteArrayOf(9, 8, 7)
        FileVault.encryptStreamTo(context, FileVault.vaultDocsDir(context), "keep.enc", ByteArrayInputStream(kept))
        val bytes = "Synthetic replacement payload ₹".toByteArray()
        val result = app.finman.documents.DocumentOperations.replaceMissing(context, original, "image/png", VaultRestoreGate.epoch, { ByteArrayInputStream(bytes) })
        assertEquals(original.copy(storedName = result.storedName, mimeType = "image/png", sizeBytes = bytes.size.toLong()), result)
        assertEquals(result, db.documentDao().getById(result.id))
        assertArrayEquals(bytes, FileVault.openDecryptedStream(context, result.storedName).use { it.readBytes() })
        assertArrayEquals(kept, FileVault.openDecryptedStream(context, "keep.enc").use { it.readBytes() })
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun nativeBrokenOwnerRepairChangesOnlyTheExplicitlyConfirmedLink() = runBlocking {
        existingNativeOwners(); val db = FinManDatabase.get(context)
        val bytes = byteArrayOf(1, 2, 3, 4)
        FileVault.encryptStreamTo(context, FileVault.vaultDocsDir(context), "keep.enc", ByteArrayInputStream(bytes))
        val row = DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf", sizeBytes = 4,
            storedName = "keep.enc", ownerType = "CARD", ownerId = 999, createdAt = 1)
        val original = row.copy(id = db.documentDao().insert(row)); val epoch = VaultRestoreGate.epoch
        val selected = app.finman.documents.DocumentOperations.readOwner(context, "CARD", 7, epoch)
        app.finman.documents.DocumentOperations.updateOwner(context, original, selected, epoch)
        val linked = original.copy(ownerType = "CARD", ownerId = 7)
        assertEquals(linked, db.documentDao().getById(original.id))
        db.vaultDao().deleteCard(7)
        app.finman.documents.DocumentOperations.updateOwner(context, linked, null, epoch)
        assertEquals(original.copy(ownerType = null, ownerId = null), db.documentDao().getById(original.id))
        assertArrayEquals(bytes, FileVault.openDecryptedStream(context, "keep.enc").use { it.readBytes() })
    }

    @Test fun nativeReappearingOldFileIsKeptWhileTheReplacementRollsBack() = runBlocking {
        val db = FinManDatabase.get(context)
        val row = DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf", sizeBytes = 4,
            storedName = "previous.enc", ownerType = null, ownerId = null, createdAt = 1)
        val original = row.copy(id = db.documentDao().insert(row))
        val oldBytes = byteArrayOf(9, 8, 7)
        try {
            app.finman.documents.DocumentOperations.replaceMissing(context, original, "application/pdf", VaultRestoreGate.epoch,
                { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }, { ctx, dir, name, input ->
                    val size = FileVault.encryptStreamTo(ctx, dir, name, input)
                    FileVault.encryptStreamTo(ctx, dir, original.storedName, ByteArrayInputStream(oldBytes)); size
                })
            fail("expected reappeared-file refusal")
        } catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("storage entry is present")) }
        assertEquals(original, db.documentDao().getById(original.id))
        assertEquals(listOf(original.storedName), FileVault.listBlobs(context).map { it.first })
        assertArrayEquals(oldBytes, FileVault.openDecryptedStream(context, original.storedName).use { it.readBytes() })
        assertTrue(File(context.filesDir, "import_pending").listFiles().orEmpty().isEmpty())
    }

    @Test fun restoreEpochExpiresAnImportPreviewBeforeAnyCommit() = runBlocking {
        val owner = stage()
        val preview = PreparedGenericImport(ImportPlan(), VaultRestoreGate.epoch, owner)
        VaultRestoreGate.replacing(context) { }
        try { GenericImportCommit.apply(context, preview); fail("expected stale import rejection") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("vault changed")) }
        finally { preview.close() }
    }
}
