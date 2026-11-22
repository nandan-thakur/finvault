package app.finman.export

import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry

/**
 * Plans an import of the generic plaintext format (standalone CSV or the
 * full ZIP, user scope 21 Nov 2026) against the CURRENT vault contents.
 *
 * Pure function, fully unit-tested: the UI layer supplies the existing items
 * and then applies the returned plan with the real DAOs and FileVault.
 *
 * Additive, never destructive: rows whose identity already exists in the
 * vault are skipped as duplicates; nothing is updated or deleted.
 * Documents import only when their file bytes are present in the archive.
 */
data class DocumentImport(
    val name: String,
    val category: String,
    val personName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Long,
    val blob: ByteArray = byteArrayOf(),
    val source: ImportBlob? = null,
    val ownerRef: ImportOwnerRef? = null,
    val ownerRequested: Boolean = false,
    val ownerTarget: ImportOwnerTarget? = null,
)

data class ImportPlan(
    val logins: List<PasswordEntry> = emptyList(),
    val notes: List<SecureNoteEntry> = emptyList(),
    val cards: List<CardEntry> = emptyList(),
    val banks: List<BankAccountEntry> = emptyList(),
    val ids: List<IdEntry> = emptyList(),
    val documents: List<DocumentImport> = emptyList(),
    val skippedDuplicates: Int = 0,
    /** Document rows whose file bytes were not in the archive (e.g. standalone CSV import). */
    val skippedDocumentsNoFile: Int = 0,
    /** Rows with an unrecognised `type`. */
    val skippedUnsupported: Int = 0,
) {
    val unresolvedOwnerLinks: Int get() = documents.count { it.ownerRequested && it.ownerTarget == null }
    val addedCount: Int
        get() = logins.size + notes.size + cards.size + banks.size + ids.size + documents.size
}

fun planGenericImport(
    rows: List<GenericRow>,
    blobs: Map<String, ByteArray> = emptyMap(),
    existing: GenericExportData,
    now: Long,
    sources: Map<String, ImportBlob> = emptyMap(),
): ImportPlan {
    val seenLogins = existing.logins.map { Triple(it.title, it.username, it.url) }.toMutableSet()
    val seenNotes = existing.notes.map { it.title to app.finman.data.NoteBlocks.plain(it.body) }.toMutableSet()
    val seenCards = existing.cards.map { it.number }.toMutableSet()
    val seenBanks = existing.banks.map { it.accountNumber }.toMutableSet()
    val seenIds = existing.ids.map { it.idType to it.idNumber }.toMutableSet()
    val seenDocs = existing.documents.map { it.name to it.sizeBytes }.toMutableSet()

    val logins = mutableListOf<PasswordEntry>()
    val notes = mutableListOf<SecureNoteEntry>()
    val cards = mutableListOf<CardEntry>()
    val banks = mutableListOf<BankAccountEntry>()
    val ids = mutableListOf<IdEntry>()
    val documents = mutableListOf<DocumentImport>()
    var dupes = 0
    var noFile = 0
    var unsupported = 0

    for (row in rows) {
        when (row.col("type")) {
            "login" -> {
                val key = Triple(row.col("name"), row.col("username"), row.col("url"))
                if (!seenLogins.add(key)) { dupes++; continue }
                logins += PasswordEntry(
                    title = row.col("name").ifBlank { "Imported login" },
                    username = row.col("username"),
                    password = row.col("password"),
                    url = row.col("url"),
                    notes = row.col("notes"),
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    updatedAt = row.epochOf("updated_at").takeIf { it > 0 } ?: now,
                )
            }
            "note" -> {
                // note_parts (FinVault export) keeps the separate parts; older files and
                // other apps only have the flattened "body".
                val parts = row.col("note_parts")
                val storedBody = if (app.finman.data.NoteBlocks.decode(parts).size > 1) parts else row.col("body")
                val key = row.col("name") to app.finman.data.NoteBlocks.plain(storedBody)
                if (!seenNotes.add(key)) { dupes++; continue }
                notes += SecureNoteEntry(
                    title = row.col("name").ifBlank { "Imported note" },
                    body = storedBody,
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    updatedAt = row.epochOf("updated_at").takeIf { it > 0 } ?: now,
                )
            }
            "card" -> {
                // Blank numbers never dedupe against each other.
                val key = row.col("number").ifBlank { "blank:${row.col("name")}:${row.col("created_at")}:${cards.size + dupes}" }
                if (!seenCards.add(key)) { dupes++; continue }
                cards += CardEntry(
                    label = row.col("name").ifBlank { "Imported card" },
                    holderName = row.col("holder"),
                    number = row.col("number"),
                    expiryMonth = row.col("expiry_month").toIntOrNull() ?: 0,
                    expiryYear = row.col("expiry_year").toIntOrNull() ?: 0,
                    cvv = row.col("cvv"),
                    pin = row.col("pin"),
                    owner = row.col("owner"),
                    bank = row.col("bank"),
                    cardType = row.col("card_type"),
                    network = row.col("network"),
                    notes = row.col("notes"),
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    updatedAt = row.epochOf("updated_at").takeIf { it > 0 } ?: now,
                )
            }
            "bank" -> {
                val key = row.col("account_number").ifBlank { "blank:${row.col("name")}:${row.col("created_at")}:${banks.size + dupes}" }
                if (!seenBanks.add(key)) { dupes++; continue }
                val pwd = row.col("ib_password")
                banks += BankAccountEntry(
                    label = row.col("name").ifBlank { "Imported account" },
                    bankName = row.col("bank"),
                    accountNumber = row.col("account_number"),
                    ifsc = row.col("ifsc"),
                    branch = row.col("branch"),
                    accountType = row.col("account_type"),
                    holderName = row.col("holder"),
                    ibUserId = row.col("ib_user_id"),
                    ibPassword = pwd,
                    passwordUpdatedAt = row.epochOf("password_updated_at")
                        .takeIf { it > 0 }
                        ?: if (pwd.isNotEmpty()) now else 0L,
                    notes = row.col("notes"),
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    updatedAt = row.epochOf("updated_at").takeIf { it > 0 } ?: now,
                )
            }
            "id" -> {
                val key = row.col("id_type") to row.col("id_number")
                if (!seenIds.add(key)) { dupes++; continue }
                ids += IdEntry(
                    idType = row.col("id_type"),
                    label = row.col("name").ifBlank { "Imported ID" },
                    idNumber = row.col("id_number"),
                    nameOnId = row.col("name_on_id"),
                    validTill = row.col("valid_till"),
                    address = row.col("address"),
                    notes = row.col("notes"),
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    updatedAt = row.epochOf("updated_at").takeIf { it > 0 } ?: now,
                )
            }
            "document" -> {
                val key = row.col("name") to row.epochOf("size_bytes")
                if (!seenDocs.add(key)) { dupes++; continue }
                val fileName = row.col("file_name").removePrefix(PlaintextZip.FILES_PREFIX)
                val blob = blobs[fileName]
                val source = sources[fileName]
                if (blob == null && source == null) { noFile++; continue }
                documents += DocumentImport(
                    name = row.col("name").ifBlank { "Imported document" },
                    category = row.col("category").ifBlank { "Other" },
                    personName = row.col("person_name"),
                    mimeType = row.col("mime_type").ifBlank { "*/*" },
                    sizeBytes = row.epochOf("size_bytes").takeIf { it > 0 } ?: (source?.sizeBytes ?: blob!!.size.toLong()),
                    createdAt = row.epochOf("created_at").takeIf { it > 0 } ?: now,
                    blob = blob ?: byteArrayOf(),
                    source = source,
                    ownerRef = importOwnerRef(row.col("owner_type"), row.col("owner_id")),
                    ownerRequested = row.col("owner_type").isNotBlank() || row.col("owner_id").isNotBlank(),
                )
            }
            else -> unsupported++
        }
    }

    return resolveImportOwners(rows, existing, ImportPlan(
        logins = logins,
        notes = notes,
        cards = cards,
        banks = banks,
        ids = ids,
        documents = documents,
        skippedDuplicates = dupes,
        skippedDocumentsNoFile = noFile,
        skippedUnsupported = unsupported,
    ))
}
