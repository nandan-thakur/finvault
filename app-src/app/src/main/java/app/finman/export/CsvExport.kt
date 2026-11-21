package app.finman.export

import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Plaintext CSV export of the vault for moving to another password manager.
 *
 * Grounded in docs/csv-export-research.md (vendor pages fetched 21 Nov
 * 2026): no single file imports natively into all five targets, so the
 * caller picks ONE [CsvTarget] and this writes that vendor's exact format.
 *
 * Security: the output is UNENCRYPTED. The UI must warn and confirm before
 * calling [generateCsv], and remind the user to delete the file after
 * importing. Never send the output off-device (no chat, no cloud).
 */
enum class CsvTarget(val label: String, val fileSlug: String) {
    BITWARDEN("Bitwarden", "bitwarden"),
    LASTPASS("LastPass", "lastpass"),
    NORDPASS("NordPass", "nordpass"),
    DASHLANE("Dashlane", "dashlane"),
    ONEPASSWORD("1Password", "1password"),
}

/** Everything the export can carry. Documents (binary files) are excluded by design. */
data class CsvExportData(
    val logins: List<PasswordEntry> = emptyList(),
    val notes: List<SecureNoteEntry> = emptyList(),
    val cards: List<CardEntry> = emptyList(),
    val banks: List<BankAccountEntry> = emptyList(),
    val ids: List<IdEntry> = emptyList(),
)

/** RFC 4180 quoting: quote when the value has a comma, quote or line break; double inner quotes. */
internal fun csvField(value: String): String =
    if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
        "\"" + value.replace("\"", "\"\"") + "\""
    } else {
        value
    }

private fun csvRow(vararg fields: String): String = fields.joinToString(",") { csvField(it) }

private fun bankDate(epochMillis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(epochMillis))

/** Card fields as readable note text (used where a target has no card columns). */
private fun cardAsNote(c: CardEntry): String = buildList {
    add("Card number: ${c.number}")
    add("Expiry: %02d/%04d".format(c.expiryMonth, c.expiryYear))
    if (c.holderName.isNotBlank()) add("Holder: ${c.holderName}")
    if (c.cvv.isNotEmpty()) add("CVV: ${c.cvv}")
    if (c.pin.isNotEmpty()) add("PIN: ${c.pin}")
    if (c.notes.isNotBlank()) add(c.notes)
}.joinToString("\n")

/** Bank account fields as readable note text, incl. the password-last-updated date. */
private fun bankAsNote(b: BankAccountEntry): String = buildList {
    add("Bank: ${b.bankName}")
    add("Account number: ${b.accountNumber}")
    if (b.ifsc.isNotBlank()) add("IFSC: ${b.ifsc}")
    if (b.branch.isNotBlank()) add("Branch: ${b.branch}")
    if (b.accountType.isNotBlank()) add("Account type: ${b.accountType}")
    if (b.holderName.isNotBlank()) add("Account holder: ${b.holderName}")
    if (b.ibPassword.isNotEmpty()) {
        add("Net-banking password last updated: ${bankDate(b.passwordUpdatedAt)}")
    }
    if (b.notes.isNotBlank()) add(b.notes)
}.joinToString("\n")

/** ID fields as readable note text (no vendor has an ID row type). */
private fun idAsNote(i: IdEntry): String = buildList {
    add("${i.idType}: ${i.idNumber}")
    if (i.nameOnId.isNotBlank()) add("Name: ${i.nameOnId}")
    if (i.validTill.isNotBlank()) add("Valid till: ${i.validTill}")
    if (i.address.isNotBlank()) add("Address: ${i.address}")
    if (i.notes.isNotBlank()) add(i.notes)
}.joinToString("\n")

/**
 * Builds the full CSV text (header + rows) for [target]. Returns an empty
 * string only when there is nothing to export; callers check [countRows].
 */
fun generateCsv(target: CsvTarget, data: CsvExportData): String = when (target) {
    CsvTarget.BITWARDEN -> bitwardenCsv(data)
    CsvTarget.LASTPASS -> lastPassCsv(data)
    CsvTarget.NORDPASS -> nordPassCsv(data)
    CsvTarget.DASHLANE -> dashlaneCsv(data)
    CsvTarget.ONEPASSWORD -> onePasswordCsv(data)
}

/** Number of vault items the export carries (for the confirmation text). */
fun countRows(data: CsvExportData): Int =
    data.logins.size + data.notes.size + data.cards.size + data.banks.size + data.ids.size

// ---------------------------------------------------------------- Bitwarden
// Header is case-sensitive per Bitwarden docs; CSV import supports ONLY
// logins and secure notes, so cards/banks/IDs become note/login rows.
private const val BITWARDEN_HEADER =
    "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp"

private fun bitwardenCsv(data: CsvExportData): String {
    val rows = mutableListOf(BITWARDEN_HEADER)
    data.logins.forEach { p ->
        rows += csvRow("FinVault", "0", "login", p.title, p.notes, "", "0", p.url, p.username, p.password, "")
    }
    data.notes.forEach { n ->
        rows += csvRow("FinVault", "0", "note", n.title, n.body, "", "0", "", "", "", "")
    }
    data.cards.forEach { c ->
        rows += csvRow("FinVault", "0", "note", c.label, cardAsNote(c), "", "0", "", "", "", "")
    }
    data.banks.forEach { b ->
        rows += csvRow("FinVault", "0", "login", b.label, bankAsNote(b), "", "0", "", b.ibUserId, b.ibPassword, "")
    }
    data.ids.forEach { i ->
        rows += csvRow("FinVault", "0", "note", i.label, idAsNote(i), "", "0", "", "", "", "")
    }
    return rows.joinToString("\r\n")
}

// ----------------------------------------------------------------- LastPass
// `url` doubles as record type: "http://sn" = secure note (record text in
// `extra`), "http://" = login without a URL.
private const val LASTPASS_HEADER = "url,username,password,totp,extra,name,grouping,fav"

private fun lastPassCsv(data: CsvExportData): String {
    val rows = mutableListOf(LASTPASS_HEADER)
    data.logins.forEach { p ->
        rows += csvRow(p.url.ifBlank { "http://" }, p.username, p.password, "", p.notes, p.title, "FinVault", "0")
    }
    data.notes.forEach { n ->
        rows += csvRow("http://sn", "", "", "", n.body, n.title, "FinVault", "0")
    }
    data.cards.forEach { c ->
        rows += csvRow("http://sn", "", "", "", cardAsNote(c), c.label, "FinVault", "0")
    }
    data.banks.forEach { b ->
        rows += csvRow("http://", b.ibUserId, b.ibPassword, "", bankAsNote(b), b.label, "FinVault", "0")
    }
    data.ids.forEach { i ->
        rows += csvRow("http://sn", "", "", "", idAsNote(i), i.label, "FinVault", "0")
    }
    return rows.joinToString("\r\n")
}

// ----------------------------------------------------------------- NordPass
// Template columns from NordPass support; one row type, card columns exist.
private const val NORDPASS_HEADER =
    "name,url,username,password,note,cardholdername,cardnumber,cvc,expirydate,zipcode,folder,full_name,phone_number,email,address1,address2,city,country,state,totp,shared_folder"

private fun nordPassCsv(data: CsvExportData): String {
    val rows = mutableListOf(NORDPASS_HEADER)
    data.logins.forEach { p ->
        rows += csvRow(p.title, p.url, p.username, p.password, p.notes,
            "", "", "", "", "", "FinVault", "", "", "", "", "", "", "", "", "", "")
    }
    data.notes.forEach { n ->
        rows += csvRow(n.title, "", "", "", n.body,
            "", "", "", "", "", "FinVault", "", "", "", "", "", "", "", "", "", "")
    }
    data.cards.forEach { c ->
        rows += csvRow(c.label, "", "", "", c.notes,
            c.holderName, c.number, c.cvv, "%02d/%04d".format(c.expiryMonth, c.expiryYear), "", "FinVault",
            "", "", "", "", "", "", "", "", "", "")
    }
    data.banks.forEach { b ->
        rows += csvRow(b.label, "", b.ibUserId, b.ibPassword, bankAsNote(b),
            "", "", "", "", "", "FinVault", "", "", "", "", "", "", "", "", "", "")
    }
    data.ids.forEach { i ->
        rows += csvRow(i.label, "", "", "", idAsNote(i),
            "", "", "", "", "", "FinVault", "", "", "", "", "", "", "", "", "", "")
    }
    return rows.joinToString("\r\n")
}

// ----------------------------------------------------------------- Dashlane
// Column names from Dashlane's CSV-template support article; Type is
// "Login" or "Secure Note". No native card columns: cards go in as notes.
private const val DASHLANE_HEADER = "collections,favorite,Type,name,note,username,url,password,totp"

private fun dashlaneCsv(data: CsvExportData): String {
    val rows = mutableListOf(DASHLANE_HEADER)
    data.logins.forEach { p ->
        rows += csvRow("FinVault", "0", "Login", p.title, p.notes, p.username, p.url, p.password, "")
    }
    data.notes.forEach { n ->
        rows += csvRow("FinVault", "0", "Secure Note", n.title, n.body, "", "", "", "")
    }
    data.cards.forEach { c ->
        rows += csvRow("FinVault", "0", "Secure Note", c.label, cardAsNote(c), "", "", "", "")
    }
    data.banks.forEach { b ->
        rows += csvRow("FinVault", "0", "Login", b.label, bankAsNote(b), b.ibUserId, "", b.ibPassword, "")
    }
    data.ids.forEach { i ->
        rows += csvRow("FinVault", "0", "Secure Note", i.label, idAsNote(i), "", "", "", "")
    }
    return rows.joinToString("\r\n")
}

// --------------------------------------------------------------- 1Password
// Headerless: 1Password's web importer labels columns interactively per
// row type. Login rows: title, website, username, password. Credit card
// rows: label, number, expiry MM/YY, cvv, holder. Note rows: title, body.
private fun onePasswordCsv(data: CsvExportData): String {
    val rows = mutableListOf<String>()
    data.logins.forEach { p ->
        rows += csvRow(p.title, p.url, p.username, p.password)
    }
    data.cards.forEach { c ->
        rows += csvRow(c.label, c.number, "%02d/%02d".format(c.expiryMonth, c.expiryYear % 100), c.cvv, c.holderName)
    }
    data.notes.forEach { n ->
        rows += csvRow(n.title, n.body)
    }
    // Bank accounts and IDs export as note rows (title, body): the user
    // marks them "Secure Note" during 1Password's interactive mapping.
    data.banks.forEach { b ->
        val creds = buildList {
            if (b.ibUserId.isNotBlank()) add("User ID: ${b.ibUserId}")
            if (b.ibPassword.isNotEmpty()) add("Password: ${b.ibPassword}")
        }.joinToString("\n")
        rows += csvRow(b.label, listOf(bankAsNote(b), creds).filter { it.isNotBlank() }.joinToString("\n"))
    }
    data.ids.forEach { i ->
        rows += csvRow(i.label, idAsNote(i))
    }
    return rows.joinToString("\r\n")
}

/**
 * Human-readable caveats for the confirmation dialog: exactly what the
 * chosen target will NOT carry natively, BEFORE anything is written.
 * Documents are always excluded (binary files stay in FinVault).
 */
fun targetCaveats(target: CsvTarget, data: CsvExportData): List<String> {
    val out = mutableListOf<String>()
    when (target) {
        CsvTarget.BITWARDEN -> {
            if (data.cards.isNotEmpty()) {
                out += "${data.cards.size} card(s) become secure notes - Bitwarden's CSV cannot import cards."
            }
            if (data.banks.isNotEmpty()) {
                out += "${data.banks.size} bank account(s) become login entries (user ID + password); the password-last-updated date is written into the entry's notes."
            }
            if (data.ids.isNotEmpty()) {
                out += "${data.ids.size} ID(s) become secure notes."
            }
        }
        CsvTarget.LASTPASS -> {
            if (data.banks.isNotEmpty()) {
                out += "${data.banks.size} bank account(s) become login entries (user ID + password); the password-last-updated date is written into the entry's notes."
            }
            if (data.cards.isNotEmpty() || data.ids.isNotEmpty()) {
                out += "${data.cards.size + data.ids.size} card(s)/ID(s) become secure notes."
            }
        }
        CsvTarget.NORDPASS -> {
            if (data.banks.isNotEmpty()) {
                out += "${data.banks.size} bank account(s) become login entries (user ID + password); the password-last-updated date is written into the entry's notes."
            }
            if (data.ids.isNotEmpty()) {
                out += "${data.ids.size} ID(s) become note-only entries."
            }
        }
        CsvTarget.DASHLANE -> {
            if (data.banks.isNotEmpty()) {
                out += "${data.banks.size} bank account(s) become login entries (user ID + password); the password-last-updated date is written into the entry's notes."
            }
            if (data.cards.isNotEmpty() || data.ids.isNotEmpty()) {
                out += "${data.cards.size + data.ids.size} card(s)/ID(s) become secure notes."
            }
        }
        CsvTarget.ONEPASSWORD -> {
            if (data.banks.isNotEmpty() || data.ids.isNotEmpty()) {
                out += "${data.banks.size + data.ids.size} bank account(s)/ID(s) export as note rows - mark those rows as Secure Note during 1Password's import."
            }
            out += "1Password's importer asks you to label each column; follow its prompts per row type."
        }
    }
    out += "Documents are never included (files stay in FinVault)."
    out += "Values are written verbatim - if a note or password starts with =, +, - or @, a spreadsheet app may treat it as a formula. Open the file in a text editor, or import it directly."
    return out
}
