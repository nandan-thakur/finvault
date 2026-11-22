package app.finman.export

import android.content.Context
import app.finman.backup.BackupOperations
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.import.ExportReadLimits
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.PushbackInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class PreparedGenericImport(
    val plan: ImportPlan,
    val epoch: Long,
    private val stage: EncryptedImportStage,
) : Closeable {
    @Volatile private var closed = false
    fun checkOpen() { check(!closed) { "This import preview expired. Choose the export again." } }
    override fun close() { closed = true; stage.close() }
}

/** Picked export parsing and additive, recoverable import into the live vault. */
object GenericImportCommit {
    internal suspend fun prepare(context: Context, uri: android.net.Uri): PreparedGenericImport {
        val epoch = VaultRestoreGate.epoch
        val stage = EncryptedImportStage.create(context.cacheDir)
        try {
            val parsed = context.contentResolver.openInputStream(uri)?.use { parseStaged(it, stage) }
                ?: throw IllegalStateException("Couldn't read the chosen file.")
            check(epoch == VaultRestoreGate.epoch && !VaultRestoreGate.busy) { "The vault changed. Choose the export again." }
            val plan = planGenericImport(parsed.first, existing = existing(context),
                now = System.currentTimeMillis(), sources = parsed.second)
            return PreparedGenericImport(plan, epoch, stage)
        } catch (failure: Throwable) {
            stage.close()
            throw failure
        }
    }

    private fun sniff(input: InputStream): Pair<Boolean, PushbackInputStream> {
        val source = PushbackInputStream(input, 4)
        val prefix = ByteArray(4)
        var count = 0
        while (count < prefix.size) {
            val next = source.read()
            if (next < 0) break
            prefix[count++] = next.toByte()
        }
        source.unread(prefix, 0, count)
        return (count >= 4 && prefix[0] == 'P'.code.toByte() && prefix[1] == 'K'.code.toByte()) to source
    }

    internal fun parseStaged(input: InputStream, stage: EncryptedImportStage): Pair<List<GenericRow>, Map<String, ImportBlob>> {
        val (zip, source) = sniff(input)
        return if (zip) PlaintextZip.readZipStaged(source, stage)
        else parseCsv(source) to emptyMap()
    }

    /** Small in-memory seam retained for existing parser regression fixtures. */
    internal fun parse(input: InputStream): Pair<List<GenericRow>, Map<String, ByteArray>> {
        val (zip, source) = sniff(input)
        return if (zip) {
            val result = PlaintextZip.readZip(source)
            result.rows to result.blobs
        } else parseCsv(source) to emptyMap()
    }

    private fun parseCsv(input: InputStream): List<GenericRow> {
        val bytes = ExportReadLimits.readBytes(input, ExportReadLimits.textBudget(),
            "This CSV is too large to import safely. Try a smaller export.")
        return parseGenericCsv(String(bytes, Charsets.UTF_8))
    }

    suspend fun existing(context: Context): GenericExportData {
        val db = FinManDatabase.get(context)
        val dao = db.vaultDao()
        return GenericExportData(logins = dao.getAllPasswords(), notes = dao.getAllNotes(),
            cards = dao.getAllCards(), banks = dao.getAllBankAccounts(), ids = dao.getAllIds(),
            documents = db.documentDao().getAll())
    }

    internal suspend fun apply(context: Context, prepared: PreparedGenericImport) {
        prepared.checkOpen()
        applyPlan(context, prepared.plan, prepared.epoch)
    }

    suspend fun apply(context: Context, plan: ImportPlan) = applyPlan(context, plan, null)

    internal suspend fun applyPlan(context: Context, plan: ImportPlan, epoch: Long?,
        encrypt: (Context, File, String, InputStream) -> Long = FileVault::encryptStreamTo,
    ) = withContext(Dispatchers.IO) {
        // Keep the synchronous file + Room transaction on one IO thread. Never
        // hold this reentrant lock across a suspending Room transaction.
        BackupOperations.exclusive {
            check(!VaultRestoreGate.busy && (epoch == null || epoch == VaultRestoreGate.epoch)) {
                "The vault changed. Choose the export again."
            }
            val db = FinManDatabase.get(context)
            val database = db.openHelper.writableDatabase
            ImportFileJournal.recover(context, database)
            check(ImportFileJournal.warning == null) { ImportFileJournal.warning.orEmpty() }
            val journal = if (plan.documents.isNotEmpty()) ImportFileJournal.begin(context, plan.documents.size, database) else null
            val encrypted = mutableListOf<Pair<DocumentImport, Pair<String, Long>>>()
            try {
                plan.documents.forEachIndexed { index, doc ->
                    val name = journal!!.names[index]
                    val input = doc.source?.open() ?: ByteArrayInputStream(doc.blob)
                    val size = input.use { encrypt(context, FileVault.vaultDocsDir(context), name, it) }
                    FileOutputStream(File(FileVault.vaultDocsDir(context), name), true).use { it.fd.sync() }
                    encrypted += doc to (name to size)
                }
                check(epoch == null || epoch == VaultRestoreGate.epoch) { "The vault changed. Choose the export again." }
                db.runInTransaction {
                    val dao = db.vaultDao()
                    val passwordIds = plan.logins.map { dao.insertPasswordBlocking(it) }
                    plan.notes.forEach { dao.insertNoteBlocking(it) }
                    val cardIds = plan.cards.map { dao.insertCardBlocking(it) }
                    plan.banks.forEach { dao.insertBankAccountBlocking(it) }
                    val idIds = plan.ids.map { dao.insertIdBlocking(it) }
                    val ownerLinks = mutableMapOf<ImportOwnerTarget, Pair<String, Long>>()
                    encrypted.forEach { (doc, file) ->
                        val owner = doc.ownerTarget?.let { target -> ownerLinks.getOrPut(target) {
                            resolveCommittedOwner(target, plan, dao, cardIds, passwordIds, idIds)
                        } }
                        db.documentDao().insertBlocking(DocumentEntry(name = doc.name, category = doc.category,
                            personName = doc.personName, mimeType = doc.mimeType, sizeBytes = file.second,
                            storedName = file.first, ownerType = owner?.first, ownerId = owner?.second, createdAt = doc.createdAt))
                    }
                }
                journal?.complete()
            } catch (failure: Throwable) {
                try { journal?.rollback(database) }
                catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }

    fun summary(plan: ImportPlan): String {
        val parts = mutableListOf<String>()
        if (plan.addedCount > 0) parts += "Imported ${plan.addedCount} item${if (plan.addedCount == 1) "" else "s"}"
        if (plan.skippedDuplicates > 0) parts += "skipped ${plan.skippedDuplicates} duplicate${if (plan.skippedDuplicates == 1) "" else "s"}"
        if (plan.skippedDocumentsNoFile > 0) {
            parts += "${plan.skippedDocumentsNoFile} document row${if (plan.skippedDocumentsNoFile == 1) "" else "s"} without file data (use the ZIP export to carry files)"
        }
        if (plan.unresolvedOwnerLinks > 0) parts += "${plan.unresolvedOwnerLinks} document${if (plan.unresolvedOwnerLinks == 1) "" else "s"} kept standalone because linked items could not be matched safely"
        if (plan.skippedUnsupported > 0) parts += "ignored ${plan.skippedUnsupported} unrecognised row${if (plan.skippedUnsupported == 1) "" else "s"}"
        return if (parts.isEmpty()) "Nothing new to import." else parts.joinToString("; ") + "."
    }
}
