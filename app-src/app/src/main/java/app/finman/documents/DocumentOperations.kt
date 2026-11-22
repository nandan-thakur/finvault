package app.finman.documents

import android.content.Context
import app.finman.backup.BackupOperations
import app.finman.backup.VaultRestoreGate
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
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

internal data class DocumentOwner(val type: String, val id: Long, val identity: List<String>, val label: String) {
    val description: String get() = when (type) {
        "CARD" -> "Card · ${identity.getOrNull(1).orEmpty()} · ending ${identity.getOrNull(2).orEmpty().takeLast(4)}"
        "PASSWORD" -> "Login · ${identity.getOrNull(1).orEmpty()} · ${identity.getOrNull(2).orEmpty()}"
        else -> "ID · ${identity.getOrNull(1).orEmpty()} · ending ${identity.getOrNull(2).orEmpty().takeLast(4)}"
    }
}
internal data class NewDocument(val name: String, val category: String, val person: String, val mimeType: String, val owner: DocumentOwner?)
internal enum class DocumentFileState { PRESENT, MISSING, UNAVAILABLE }
internal data class DocumentHealth(val file: DocumentFileState, val ownerMissing: Boolean, val ownerLabel: String?)
internal data class DocumentOwnerChoices(val items: List<DocumentOwner>, val ambiguousCount: Int)
internal data class DocumentInventory(val total: Int, val issues: List<Pair<DocumentEntry, DocumentHealth>>, val unreferencedFiles: Int)

/** Guarded document writes and non-destructive diagnosis. Never deletes historical blobs. */
internal object DocumentOperations {
    private fun checkEpoch(epoch: Long) {
        check(!VaultRestoreGate.busy && epoch == VaultRestoreGate.epoch) { "The vault changed. Choose the document again." }
    }
    private fun owner(card: CardEntry) = DocumentOwner("CARD", card.id, listOf(card.label, card.holderName, card.number, card.owner), card.label)
    private fun owner(login: PasswordEntry) = DocumentOwner("PASSWORD", login.id, listOf(login.title, login.username, login.url), login.title)
    private fun owner(id: IdEntry) = DocumentOwner("ID", id.id, listOf(id.label, id.idType, id.idNumber, id.nameOnId), id.label)
    private fun owner(dao: VaultDao, type: String, id: Long): DocumentOwner? = when (type) {
        "CARD" -> dao.getCardBlocking(id)?.let(::owner)
        "PASSWORD" -> dao.getPasswordBlocking(id)?.let(::owner)
        "ID" -> dao.getIdBlocking(id)?.let(::owner)
        else -> null
    }
    private fun documentFile(context: Context, name: String): File? = name.takeIf {
        it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it && '\u0000' !in it
    }?.let { File(FileVault.vaultDocsDir(context), it) }
    private fun current(db: FinManDatabase, expected: DocumentEntry) {
        check(db.documentDao().getByIdBlocking(expected.id) == expected) { "This document changed or was removed. Open it again before making changes." }
    }
    private fun missing(context: Context, expected: DocumentEntry) {
        val file = checkNotNull(documentFile(context, expected.storedName)) { "This document has an invalid storage reference. Nothing was replaced." }
        check(!file.exists()) { "The previous storage entry is present. Nothing was replaced. Recheck this document." }
    }
    suspend fun inspect(context: Context, expected: DocumentEntry, epoch: Long): DocumentHealth = withContext(Dispatchers.IO) {
        BackupOperations.exclusive {
            checkEpoch(epoch)
            val db = FinManDatabase.get(context); current(db, expected)
            val file = documentFile(context, expected.storedName)
            val state = when { file == null -> DocumentFileState.UNAVAILABLE; file.isFile -> DocumentFileState.PRESENT
                file.exists() -> DocumentFileState.UNAVAILABLE; else -> DocumentFileState.MISSING }
            val requested = expected.ownerType != null || expected.ownerId != null
            val linked = if (expected.ownerType != null && expected.ownerId != null && expected.ownerId > 0)
                owner(db.vaultDao(), expected.ownerType, expected.ownerId) else null
            DocumentHealth(state, requested && linked == null, linked?.label)
        }
    }
    suspend fun inventory(context: Context, epoch: Long): DocumentInventory = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        BackupOperations.exclusive {
            job.ensureActive(); checkEpoch(epoch)
            val db = FinManDatabase.get(context)
            var docs = emptyList<DocumentEntry>()
            var owners = emptyMap<String, Set<Long>>()
            db.runInTransaction {
                docs = db.documentDao().getAllBlocking()
                owners = mapOf("CARD" to db.vaultDao().getCardIdsBlocking().toSet(),
                    "PASSWORD" to db.vaultDao().getPasswordIdsBlocking().toSet(), "ID" to db.vaultDao().getIdIdsBlocking().toSet())
            }
            val disk = checkNotNull(FileVault.vaultDocsDir(context).listFiles()) { "Couldn't inspect document storage safely." }
            val issues = docs.mapNotNull { doc ->
                job.ensureActive()
                val file = documentFile(context, doc.storedName)
                val state = when { file == null -> DocumentFileState.UNAVAILABLE; file.isFile -> DocumentFileState.PRESENT
                    file.exists() -> DocumentFileState.UNAVAILABLE; else -> DocumentFileState.MISSING }
                val requested = doc.ownerType != null || doc.ownerId != null
                val ownerExists = doc.ownerId != null && doc.ownerId > 0 && owners[doc.ownerType]?.contains(doc.ownerId) == true
                val health = DocumentHealth(state, requested && !ownerExists, null)
                if (state != DocumentFileState.PRESENT || health.ownerMissing) doc to health else null
            }
            val references = docs.map { it.storedName }.toSet()
            DocumentInventory(docs.size, issues, disk.count { it.isFile && it.name.endsWith(".enc") && it.name !in references })
        }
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
    suspend fun ownerChoices(context: Context, epoch: Long): DocumentOwnerChoices = withContext(Dispatchers.IO) {
        checkEpoch(epoch)
        val dao = FinManDatabase.get(context).vaultDao()
        val all = dao.getAllCards().map(::owner) + dao.getAllPasswords().map(::owner) + dao.getAllIds().map(::owner)
        checkEpoch(epoch)
        val groups = all.filter { it.id > 0 }.groupBy { Triple(it.type, it.label, it.description) }
        DocumentOwnerChoices(groups.values.filter { it.size == 1 }.map { it.single() }.sortedBy { it.label.lowercase() },
            groups.values.filter { it.size > 1 }.sumOf { it.size })
    }
    suspend fun updateOwner(context: Context, expected: DocumentEntry, selected: DocumentOwner?, epoch: Long) = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        BackupOperations.exclusive {
            job.ensureActive(); checkEpoch(epoch)
            val db = FinManDatabase.get(context)
            db.runInTransaction {
                job.ensureActive(); checkEpoch(epoch); current(db, expected)
                val oldOwner = if (expected.ownerType != null && expected.ownerId != null && expected.ownerId > 0)
                    owner(db.vaultDao(), expected.ownerType, expected.ownerId) else null
                check(oldOwner == null) { "The linked item is available again. Recheck before changing its link." }
                selected?.let { check(owner(db.vaultDao(), it.type, it.id) == it) { "The selected item changed or was removed. Choose it again." } }
                job.ensureActive()
                check(db.documentDao().updateBlocking(expected.copy(ownerType = selected?.type, ownerId = selected?.id)) == 1)
            }
        }
    }
    suspend fun add(context: Context, draft: NewDocument, epoch: Long, open: () -> InputStream,
        encrypt: (Context, File, String, InputStream) -> Long = FileVault::encryptStreamTo,
    ): DocumentEntry {
        require(draft.name.isNotBlank()) { "Give this document a name." }
        return write(context, epoch, open, encrypt) { db, storedName, size ->
            draft.owner?.let { expected -> check(owner(db.vaultDao(), expected.type, expected.id) == expected) {
                "The linked item changed or was removed. Choose the document again."
            } }
            val row = DocumentEntry(name = draft.name, category = draft.category, personName = draft.person,
                mimeType = draft.mimeType.ifBlank { "*/*" }, sizeBytes = size, storedName = storedName,
                ownerType = draft.owner?.type, ownerId = draft.owner?.id, createdAt = System.currentTimeMillis())
            row.copy(id = db.documentDao().insertBlocking(row))
        }
    }
    suspend fun replaceMissing(context: Context, expected: DocumentEntry, mimeType: String, epoch: Long, open: () -> InputStream,
        encrypt: (Context, File, String, InputStream) -> Long = FileVault::encryptStreamTo,
    ): DocumentEntry = write(context, epoch, open, encrypt, before = { db -> current(db, expected); missing(context, expected) }) { db, name, size ->
        current(db, expected); missing(context, expected)
        val updated = expected.copy(storedName = name, sizeBytes = size,
            mimeType = mimeType.takeIf { it.isNotBlank() && it != "*/*" } ?: expected.mimeType)
        check(db.documentDao().updateBlocking(updated) == 1)
        updated
    }
    private suspend fun write(context: Context, epoch: Long, open: () -> InputStream,
        encrypt: (Context, File, String, InputStream) -> Long, before: (FinManDatabase) -> Unit = {},
        commit: (FinManDatabase, String, Long) -> DocumentEntry,
    ): DocumentEntry = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        BackupOperations.exclusive {
            job.ensureActive(); checkEpoch(epoch)
            val db = FinManDatabase.get(context); val database = db.openHelper.writableDatabase
            before(db)
            ImportFileJournal.recover(context, database)
            check(ImportFileJournal.warning == null) { ImportFileJournal.warning.orEmpty() }
            val journal = ImportFileJournal.begin(context, 1, database)
            val storedName = journal.names.single()
            try {
                val size = open().use { source ->
                    val cancellable = object : FilterInputStream(source) {
                        override fun read(): Int { job.ensureActive(); return source.read() }
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int { job.ensureActive(); return source.read(buffer, offset, length) }
                    }
                    encrypt(context, FileVault.vaultDocsDir(context), storedName, cancellable)
                }
                FileOutputStream(File(FileVault.vaultDocsDir(context), storedName), true).use { it.fd.sync() }
                var result: DocumentEntry? = null
                db.runInTransaction { job.ensureActive(); checkEpoch(epoch); result = commit(db, storedName, size) }
                journal.complete()
                checkNotNull(result)
            } catch (failure: Throwable) {
                try { journal.rollback(database) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}
