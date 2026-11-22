package app.finman.export

import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * FinVault's generic plaintext interchange format (user scope 21 Nov 2026:
 * ONE simple CSV export, replacing the per-vendor writers).
 *
 * One CSV carries every vault item, discriminated by the `type` column
 * (login / note / card / bank / id / document). Columns are the union of all
 * item fields; fields that do not apply to a row are empty. This same format
 * is used standalone ("Export to CSV") and inside the full unencrypted ZIP
 * export as `vault.csv`, and the matching importer reads both back, so a
 * FinVault export can be imported back into FinVault. Document links are
 * preserved only when their source owners can be matched unambiguously;
 * older exports without owner metadata remain standalone.
 *
 * Compatibility honesty: this is FinVault's own generic layout, not any
 * other app's native format. Other password managers can usually import a
 * CSV after mapping columns manually; nothing is guaranteed.
 *
 * Security: the output is UNENCRYPTED. The UI must warn and confirm before
 * writing, and remind the user to delete the file after use. Never send the
 * output off-device (no chat, no cloud).
 */

const val GENERIC_CSV_HEADER =
    "type,name,username,password,url,notes,body,holder,number,expiry_month,expiry_year,cvv,pin," +
        "owner,bank,card_type,network,account_number,ifsc,branch,account_type,ib_user_id," +
        "ib_password,password_updated_at,id_type,id_number,name_on_id,valid_till,address," +
        "category,person_name,mime_type,size_bytes,file_name,created_at,updated_at,note_parts,source_id,owner_type,owner_id"

private fun sourceId(id: Long): String = id.takeIf { it > 0 }?.toString().orEmpty()

/** Column order, derived from the header so rows can never drift out of alignment. */
private val GENERIC_COLUMNS = GENERIC_CSV_HEADER.split(",")

/** Everything the export can carry, including document metadata (blobs ride separately). */
data class GenericExportData(
    val logins: List<PasswordEntry> = emptyList(),
    val notes: List<SecureNoteEntry> = emptyList(),
    val cards: List<CardEntry> = emptyList(),
    val banks: List<BankAccountEntry> = emptyList(),
    val ids: List<IdEntry> = emptyList(),
    val documents: List<DocumentEntry> = emptyList(),
)

/** Total item count for confirmation text. */
fun countGenericRows(data: GenericExportData): Int =
    data.logins.size + data.notes.size + data.cards.size + data.banks.size + data.ids.size + data.documents.size

/** RFC 4180 quoting: quote when the value has a comma, quote or line break; double inner quotes. */
internal fun csvField(value: String): String =
    if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
        "\"" + value.replace("\"", "\"\"") + "\""
    } else {
        value
    }

/** One row from a sparse column->value map; missing columns are written empty. */
private fun csvRow(fields: Map<String, String>): String =
    GENERIC_COLUMNS.joinToString(",") { csvField(fields[it] ?: "") }

/** Password-updated date for display contexts (dd/MM/yyyy, the bank-item convention). */
internal fun bankDate(epochMillis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(epochMillis))

/**
 * Builds the full generic CSV (header + rows). Document rows reference their
 * blob by `file_name` (empty for a standalone CSV export; set to the ZIP
 * entry name by the ZIP exporter).
 */
fun generateGenericCsv(data: GenericExportData, fileNameOf: (DocumentEntry) -> String = { "" }): String {
    val rows = mutableListOf(GENERIC_CSV_HEADER)
    data.logins.forEach { p ->
        rows += csvRow(
            mapOf(
                "type" to "login", "source_id" to sourceId(p.id), "name" to p.title, "username" to p.username,
                "password" to p.password, "url" to p.url, "notes" to p.notes,
                "created_at" to p.createdAt.toString(), "updated_at" to p.updatedAt.toString(),
            ),
        )
    }
    data.notes.forEach { n ->
        rows += csvRow(
            mapOf(
                "type" to "note", "source_id" to sourceId(n.id), "name" to n.title, "body" to app.finman.data.NoteBlocks.plain(n.body),
                // Lossless FinVault-to-FinVault copy of multi-part notes. Other apps read "body".
                "note_parts" to (if (app.finman.data.NoteBlocks.decode(n.body).size > 1) n.body else ""),
                "created_at" to n.createdAt.toString(), "updated_at" to n.updatedAt.toString(),
            ),
        )
    }
    data.cards.forEach { c ->
        rows += csvRow(
            buildMap {
                put("type", "card")
                put("source_id", sourceId(c.id))
                put("name", c.label)
                put("notes", c.notes)
                put("holder", c.holderName)
                put("number", c.number)
                if (c.expiryMonth in 1..12) put("expiry_month", c.expiryMonth.toString())
                if (c.expiryYear > 0) put("expiry_year", c.expiryYear.toString())
                put("cvv", c.cvv)
                put("pin", c.pin)
                put("owner", c.owner)
                put("bank", c.bank)
                put("card_type", c.cardType)
                put("network", c.network)
                put("created_at", c.createdAt.toString())
                put("updated_at", c.updatedAt.toString())
            },
        )
    }
    data.banks.forEach { b ->
        rows += csvRow(
            mapOf(
                "type" to "bank", "source_id" to sourceId(b.id), "name" to b.label, "notes" to b.notes,
                "holder" to b.holderName, "bank" to b.bankName,
                "account_number" to b.accountNumber, "ifsc" to b.ifsc, "branch" to b.branch,
                "account_type" to b.accountType, "ib_user_id" to b.ibUserId,
                "ib_password" to b.ibPassword,
                "password_updated_at" to b.passwordUpdatedAt.toString(),
                "created_at" to b.createdAt.toString(), "updated_at" to b.updatedAt.toString(),
            ),
        )
    }
    data.ids.forEach { i ->
        rows += csvRow(
            mapOf(
                "type" to "id", "source_id" to sourceId(i.id), "name" to i.label, "notes" to i.notes,
                "id_type" to i.idType, "id_number" to i.idNumber, "name_on_id" to i.nameOnId,
                "valid_till" to i.validTill, "address" to i.address,
                "created_at" to i.createdAt.toString(), "updated_at" to i.updatedAt.toString(),
            ),
        )
    }
    data.documents.forEach { d ->
        rows += csvRow(
            mapOf(
                "type" to "document", "source_id" to sourceId(d.id), "name" to d.name,
                "owner_type" to d.ownerType.orEmpty(), "owner_id" to (d.ownerId?.let(::sourceId).orEmpty()),
                "category" to d.category, "person_name" to d.personName,
                "mime_type" to d.mimeType, "size_bytes" to d.sizeBytes.toString(),
                "file_name" to fileNameOf(d),
                "created_at" to d.createdAt.toString(),
            ),
        )
    }
    return rows.joinToString("\r\n")
}

// ------------------------------------------------------------------ parsing

/** One parsed data row: column name -> value (missing trailing columns read as ""). */
typealias GenericRow = Map<String, String>

/**
 * Parses generic CSV text into rows keyed by the header. Tolerant: unknown
 * columns are kept, missing trailing columns read empty, fully blank records
 * are skipped. Throws [IllegalArgumentException] when the header is absent
 * or has no `type` column, or when column names are duplicated.
 */
fun parseGenericCsv(text: String): List<GenericRow> {
    val records = csvRecords(text.removePrefix("\uFEFF"))
    if (records.isEmpty()) throw IllegalArgumentException("The file is empty.")
    val header = records.first()
    require(header.distinct().size == header.size) { "The CSV contains duplicate column names." }
    if ("type" !in header) {
        throw IllegalArgumentException("Not a FinVault CSV export (missing the \"type\" column).")
    }
    return records.drop(1)
        .filter { rec -> rec.any { it.isNotEmpty() } }
        .map { rec ->
            header.indices.associate { i -> header[i] to (rec.getOrElse(i) { "" }) }
        }
}

/**
 * Quote-aware RFC 4180 splitter: quoted fields may contain commas, doubled
 * quotes and line breaks. CRLF and LF both terminate records.
 */
internal fun csvRecords(text: String): List<List<String>> {
    val records = mutableListOf<List<String>>()
    var record = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    fun endField() {
        record += field.toString()
        field.clear()
    }
    fun endRecord() {
        endField()
        records += record
        record = mutableListOf()
    }
    while (i < text.length) {
        val c = text[i]
        if (inQuotes) {
            when {
                c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> inQuotes = false
                else -> field.append(c)
            }
        } else {
            when (c) {
                '"' -> inQuotes = true
                ',' -> endField()
                '\r' -> Unit // terminated by the following \n
                '\n' -> endRecord()
                else -> field.append(c)
            }
        }
        i++
    }
    // A final record not terminated by a newline still counts.
    if (field.isNotEmpty() || record.isNotEmpty()) endRecord()
    return records
}

/** Column accessor with a blank default. */
fun GenericRow.col(name: String): String = this[name] ?: ""

/** Numeric column (epoch millis / sizes); blank or junk -> 0. */
fun GenericRow.epochOf(name: String): Long = col(name).toLongOrNull() ?: 0L
