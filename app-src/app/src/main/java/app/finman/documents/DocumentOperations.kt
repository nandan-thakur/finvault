package app.finman.documents

import android.content.Context
import app.finman.backup.BackupOperations
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.VaultDao
import app.finman.export.ImportFileJournal
import app.finman.security.FileVault
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class DocumentOwner(val type: String, val id: Long, val identity: List<String>, val label: String)
internal data class NewDocument(val name: String, val category: String, val person: String, val mimeType: String, val owner: DocumentOwner?)

/** Synchronous guarded file + Room commit. No live encrypted file is left unowned on failure. */
internal object DocumentOperations {
    private fun checkEpoch(epoch: Long) {
        check(!VaultRestoreGate.busy && epoch == VaultRestoreGate.epoch) { "The vault changed. Choose the document again." }
    }
    private fun owner(dao: VaultDao, type: String, id: Long): DocumentOwner? = when (type) {
        "CARD" -> dao.getCardBlocking(id)?.let { DocumentOwner(type, it.id, listOf(it.label, it.holderName, it.number, it.owner), it.label) }
        "PASSWORD" -> dao.getPasswordBlocking(id)?.let { DocumentOwner(type, it.id, listOf(it.title, it.username, it.url), it.title) }
        "ID" -> dao.getIdBlocking(id)?.let { DocumentOwner(type, it.id, listOf(it.label, it.idType, it.idNumber, it.nameOnId), it.label) }
        else -> null
    }
    suspend fun readOwner(context: Context, type: String?, id: Long?, epoch: Long): DocumentOwner? = withContext(Dispatchers.IO) {
        BackupOperations.exclusive {
            checkEpoch(epoch)
            if (type == null && id == null) null
            else {
                require(type != null && id != null && id > 0) { "The linked item is unavailable. Open it again before attaching a file." }
                checkNotNull(owner(FinManDatabase.get(context).vaultDao(), type, id)) { "The linked item is unavailable. Open it again before attaching a file." }
            }
        }
    }
    suspend fun add(
        context: Context,
        draft: NewDocument,
        epoch: Long,
        open: () -> InputStream,
        encrypt: (Context, File, String, InputStream) -> Long = FileVault::encryptStreamTo,
    ): DocumentEntry = withContext(Dispatchers.IO) {
        require(draft.name.isNotBlank()) { "Give this document a name." }
        val job = currentCoroutineContext()
        BackupOperations.exclusive {
            job.ensureActive(); checkEpoch(epoch)
            val db = FinManDatabase.get(context)
            val database = db.openHelper.writableDatabase
            ImportFileJournal.recover(context, database)
            check(ImportFileJournal.warning == null) { ImportFileJournal.warning.orEmpty() }
            val journal = ImportFileJournal.begin(context, 1, database)
            val storedName = journal.names.single()
            try {
                val size = open().use { source ->
                    val cancellable = object : FilterInputStream(source) {
                        override fun read(): Int { job.ensureActive(); return source.read() }
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                            job.ensureActive(); return source.read(buffer, offset, length)
                        }
                    }
                    encrypt(context, FileVault.vaultDocsDir(context), storedName, cancellable)
                }
                FileOutputStream(File(FileVault.vaultDocsDir(context), storedName), true).use { it.fd.sync() }
                var result = DocumentEntry(name = draft.name, category = draft.category, personName = draft.person,
                    mimeType = draft.mimeType.ifBlank { "*/*" }, sizeBytes = size, storedName = storedName,
                    ownerType = draft.owner?.type, ownerId = draft.owner?.id, createdAt = System.currentTimeMillis())
                db.runInTransaction {
                    job.ensureActive(); checkEpoch(epoch)
                    draft.owner?.let { expected ->
                        check(owner(db.vaultDao(), expected.type, expected.id) == expected) {
                            "The linked item changed or was removed. Choose the document again."
                        }
                    }
                    result = result.copy(id = db.documentDao().insertBlocking(result))
                }
                journal.complete()
                result
            } catch (failure: Throwable) {
                try { journal.rollback(database) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}
