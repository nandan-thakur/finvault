package app.finman.export

import androidx.room.withTransaction
import android.content.Context
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import app.finman.import.ExportReadLimits

/**
 * Device side of the generic plaintext import (user scope 21 Nov 2026):
 * reads a FinVault export file (ZIP or bare CSV) and applies the planned
 * items to the real vault. The planning itself (parsing + duplicate
 * skipping) is pure and unit-tested in PlaintextImport.kt.
 */
object GenericImportCommit {

    /** Sniffs and parses a picked file: ZIP archive or bare generic CSV. */
    fun parse(context: Context, uri: android.net.Uri): Pair<List<GenericRow>, Map<String, ByteArray>> {
        return context.contentResolver.openInputStream(uri)?.use { parse(it) }
            ?: throw IllegalStateException("Couldn't read the chosen file.")
    }

    /** ZIP documents stream into the archive reader without copying the compressed file. */
    internal fun parse(input: InputStream): Pair<List<GenericRow>, Map<String, ByteArray>> {
        val source = PushbackInputStream(input, 4)
        val prefix = ByteArray(4)
        var count = 0
        while (count < prefix.size) {
            val next = source.read()
            if (next < 0) break
            prefix[count++] = next.toByte()
        }
        source.unread(prefix, 0, count)
        return if (count >= 4 && prefix[0] == 'P'.code.toByte() && prefix[1] == 'K'.code.toByte()) {
            val result = PlaintextZip.readZip(source)
            result.rows to result.blobs
        } else {
            val bytes = ExportReadLimits.readBytes(source, ExportReadLimits.textBudget(),
                "This CSV is too large to import safely. Try a smaller export.")
            parseGenericCsv(String(bytes, Charsets.UTF_8)) to emptyMap()
        }
    }

    /** Snapshots the current vault for duplicate detection. */
    suspend fun existing(context: Context): GenericExportData {
        val db = FinManDatabase.get(context)
        val dao = db.vaultDao()
        return GenericExportData(
            logins = dao.getAllPasswords(),
            notes = dao.getAllNotes(),
            cards = dao.getAllCards(),
            banks = dao.getAllBankAccounts(),
            ids = dao.getAllIds(),
            documents = db.documentDao().getAll(),
        )
    }

    /**
     * Applies a plan: inserts every item; document blobs are encrypted into
     * the vault with fresh random stored names. Additive only.
     */
    suspend fun apply(context: Context, plan: ImportPlan) {
        val db = FinManDatabase.get(context)
        val encrypted = mutableListOf<Pair<DocumentImport, Pair<String, Long>>>()
        try {
            // Encrypt all files first. Rows become visible only when the single
            // Room transaction commits. A failed batch removes its new blobs.
            plan.documents.forEach { doc ->
                encrypted += doc to FileVault.encryptToVault(context, ByteArrayInputStream(doc.blob))
            }
            db.withTransaction {
                val dao = db.vaultDao()
                plan.logins.forEach { dao.insertPassword(it) }
                plan.notes.forEach { dao.insertNote(it) }
                plan.cards.forEach { dao.insertCard(it) }
                plan.banks.forEach { dao.insertBankAccount(it) }
                plan.ids.forEach { dao.insertId(it) }
                encrypted.forEach { (doc, file) ->
                    db.documentDao().insert(DocumentEntry(
                        name = doc.name, category = doc.category, personName = doc.personName,
                        mimeType = doc.mimeType, sizeBytes = file.second, storedName = file.first,
                        ownerType = null, ownerId = null, createdAt = doc.createdAt,
                    ))
                }
            }
        } catch (failure: Throwable) {
            encrypted.forEach { (_, file) -> FileVault.deleteBlob(context, file.first) }
            throw failure
        }
    }

    /** User-facing summary of an applied plan. */
    fun summary(plan: ImportPlan): String {
        val parts = mutableListOf<String>()
        if (plan.addedCount > 0) parts += "Imported ${plan.addedCount} item${if (plan.addedCount == 1) "" else "s"}"
        if (plan.skippedDuplicates > 0) parts += "skipped ${plan.skippedDuplicates} duplicate${if (plan.skippedDuplicates == 1) "" else "s"}"
        if (plan.skippedDocumentsNoFile > 0) {
            parts += "${plan.skippedDocumentsNoFile} document row${if (plan.skippedDocumentsNoFile == 1) "" else "s"} without file data (use the ZIP export to carry files)"
        }
        if (plan.skippedUnsupported > 0) parts += "ignored ${plan.skippedUnsupported} unrecognised row${if (plan.skippedUnsupported == 1) "" else "s"}"
        return if (parts.isEmpty()) "Nothing new to import." else parts.joinToString("; ") + "."
    }
}
