package app.finman.import

import androidx.room.withTransaction
import android.content.Context
import android.net.Uri
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Imports logins + cards (+ notes/IDs) from other password managers.
 *
 * Supported exports (all plaintext — the user deletes the file after import):
 * - Bitwarden: unencrypted JSON export (Tools → Export Vault, .json)
 * - 1Password: 1PUX unencrypted export (.1pux zip) or CSV export
 * - Dashlane: "Export your data to a CSV file" (zip of per-category CSVs)
 * - Bitwarden CSV (lossy upstream: logins + notes only)
 * - NordPass: CSV export (Settings → Export vault, .csv)
 *
 * Detection is by content, not file extension. Encrypted exports are refused
 * with a clear message rather than misparsed.
 */
data class PmImportDraft(
    val sourceName: String,
    val logins: List<PasswordEntry>,
    val cards: List<CardEntry>,
    val ids: List<IdEntry>,
    val skipped: Int,
)

sealed class PmImportException(message: String) : Exception(message) {
    class UnsupportedFormat :
        PmImportException("Couldn't recognize this file. Export an unencrypted JSON/CSV from Bitwarden, a 1PUX/CSV from 1Password, the CSV zip from Dashlane, or the CSV from NordPass.")
    class EncryptedExport :
        PmImportException("This export is encrypted. Export it again without a password (unencrypted) to import it here — then delete the file.")
    class ParseFailed(detail: String) :
        PmImportException("Couldn't read this export ($detail).")
}

internal data class PmReadLimits(
    val compressed: Long = ExportReadLimits.PM_COMPRESSED_BYTES,
    val metadata: Long = ExportReadLimits.textBudget(),
    val expanded: Long = ExportReadLimits.PM_EXPANDED_BYTES,
    val entries: Int = ExportReadLimits.PM_ENTRIES,
)

fun parsePmExport(displayName: String, bytes: ByteArray): PmImportDraft =
    parsePmExport(displayName, ByteArrayInputStream(bytes))

fun parsePmExport(displayName: String, input: InputStream): PmImportDraft =
    parsePmExport(displayName, input, PmReadLimits())

internal fun parsePmExport(displayName: String, input: InputStream, limits: PmReadLimits): PmImportDraft {
    try {
        val source = PushbackInputStream(CappedImportStream(input, limits.compressed), 4)
        val prefix = ByteArray(4)
        var count = 0
        while (count < prefix.size) {
            val next = source.read()
            if (next < 0) break
            prefix[count++] = next.toByte()
        }
        source.unread(prefix, 0, count)
        if (count >= 4 && prefix[0] == 0x50.toByte() && prefix[1] == 0x4B.toByte()) {
            return parseZipExport(displayName, source, limits)
        }
        val bytes = ExportReadLimits.readBytes(source, limits.metadata,
            "This export has too much text to import safely. Try a smaller export.")
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF').trimStart()
        return when {
            text.startsWith("{") -> parseBitwardenJson(displayName, text)
            else -> parseCsvExport(displayName, text)
        }
    } catch (e: ImportLimitException) {
        throw PmImportException.ParseFailed(e.message ?: "export size limit exceeded")
    }
}

// ---------- ZIP (1PUX / Dashlane) ----------

private fun readZipEntries(input: InputStream, limits: PmReadLimits): Map<String, ByteArray> {
    val out = mutableMapOf<String, ByteArray>()
    val supported = setOf("export.data", "credentials.csv", "payments.csv", "securenotes.csv", "ids.csv")
    var expanded = 0L
    var metadata = 0L
    var entries = 0
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (++entries > limits.entries) throw ImportLimitException("This export has too many ZIP entries.")
            val name = entry.name.substringAfterLast('/').lowercase(Locale.ROOT)
            run {
                val keep = !entry.isDirectory && name in supported
                if (keep && out.containsKey(name)) throw PmImportException.ParseFailed("duplicate export data in ZIP")
                val buffer = ByteArray(16 * 1024)
                val retained = if (keep) java.io.ByteArrayOutputStream() else null
                while (true) {
                    val remaining = minOf(limits.expanded - expanded,
                        if (keep) limits.metadata - metadata else Long.MAX_VALUE)
                    val count = zip.read(buffer, 0, minOf(buffer.size.toLong(), remaining + 1).toInt())
                    if (count < 0) break
                    if (count == 0) continue
                    if (count > remaining) throw ImportLimitException("This ZIP expands beyond the safe import limit. Try a smaller export.")
                    expanded += count
                    if (keep) {
                        metadata += count
                        retained!!.write(buffer, 0, count)
                    }
                }
                if (keep) out[name] = retained!!.toByteArray()
            }
            zip.closeEntry()
        }
    }
    return out
}

private fun parseZipExport(displayName: String, input: InputStream, limits: PmReadLimits): PmImportDraft {
    val entries = try {
        readZipEntries(input, limits)
    } catch (e: ImportLimitException) {
        throw e
    } catch (e: PmImportException) {
        throw e
    } catch (e: Exception) {
        throw PmImportException.ParseFailed("not a readable zip")
    }
    return when {
        entries.keys.any { it.endsWith("export.data") } -> parseOnePux(displayName, entries)
        entries.keys.any { it.endsWith("credentials.csv") || it.endsWith("payments.csv") } ->
            parseDashlaneZip(displayName, entries)
        else -> throw PmImportException.UnsupportedFormat()
    }
}

// ---------- Bitwarden JSON ----------

private fun parseBitwardenJson(displayName: String, text: String): PmImportDraft {
    val root = try {
        JSONObject(text)
    } catch (e: Exception) {
        throw PmImportException.ParseFailed("invalid JSON")
    }
    if (root.optBoolean("encrypted", false)) throw PmImportException.EncryptedExport()
    val items = root.optJSONArray("items") ?: throw PmImportException.UnsupportedFormat()
    val logins = mutableListOf<PasswordEntry>()
    val cards = mutableListOf<CardEntry>()
    val ids = mutableListOf<IdEntry>()
    var skipped = 0
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val name = item.optString("name", "").ifBlank { "Untitled" }
        val notes = item.optString("notes", "")
        when (item.optInt("type", 0)) {
            1 -> { // login
                val login = item.optJSONObject("login")
                val uris = login?.optJSONArray("uris")
                val url = (0 until (uris?.length() ?: 0))
                    .mapNotNull { uris?.optJSONObject(it)?.optString("uri", "")?.ifBlank { null } }
                    .firstOrNull().orEmpty()
                val totp = login?.optString("totp", "").orEmpty()
                val fullNotes = if (totp.isNotBlank()) {
                    (notes + "\nTOTP: $totp").trim()
                } else notes
                logins += PasswordEntry(
                    title = name,
                    username = login?.optString("username", "").orEmpty(),
                    password = login?.optString("password", "").orEmpty(),
                    url = url,
                    notes = fullNotes,
                )
            }
            2 -> { // secure note → login entry with notes only
                logins += PasswordEntry(title = "[Note] $name", username = "", password = "", notes = notes)
            }
            3 -> { // card
                val card = item.optJSONObject("card")
                val month = card?.optString("expMonth", "")?.toIntOrNull()?.takeIf { it in 1..12 } ?: 1
                val yearRaw = card?.optString("expYear", "")?.toIntOrNull()
                val year = when {
                    yearRaw == null -> 2000
                    yearRaw < 100 -> 2000 + yearRaw
                    else -> yearRaw
                }
                val brand = card?.optString("brand", "").orEmpty()
                cards += CardEntry(
                    label = name,
                    holderName = card?.optString("cardholderName", "").orEmpty(),
                    number = card?.optString("number", "").orEmpty().filter(Char::isDigit),
                    expiryMonth = month,
                    expiryYear = year,
                    cvv = card?.optString("code", "").orEmpty(),
                    notes = if (brand.isNotBlank()) brand else "",
                )
            }
            4 -> { // identity
                val id = item.optJSONObject("identity")
                val fullName = listOf(
                    id?.optString("firstName", ""), id?.optString("middleName", ""), id?.optString("lastName", ""),
                ).filter { it?.isNotBlank() == true }.joinToString(" ")
                val addr = listOf(
                    id?.optString("address1", ""), id?.optString("address2", ""), id?.optString("city", ""),
                    id?.optString("state", ""), id?.optString("postalCode", ""), id?.optString("country", ""),
                ).filter { it?.isNotBlank() == true }.joinToString(", ")
                ids += IdEntry(
                    idType = "Other",
                    label = name,
                    idNumber = "",
                    nameOnId = fullName,
                    notes = listOf(addr, notes).filter { it.isNotBlank() }.joinToString("\n"),
                )
            }
            else -> skipped++
        }
    }
    return PmImportDraft("Bitwarden", logins, cards, ids, skipped)
}

// ---------- 1Password 1PUX ----------

private fun JSONObject.optNested(vararg keys: String): JSONObject? {
    var cur: JSONObject? = this
    for (k in keys) cur = cur?.optJSONObject(k)
    return cur
}

private fun parseOnePux(displayName: String, entries: Map<String, ByteArray>): PmImportDraft {
    val dataBytes = entries.entries.first { it.key.endsWith("export.data") }.value
    val root = try {
        JSONObject(dataBytes.toString(Charsets.UTF_8).trimStart('\uFEFF'))
    } catch (e: Exception) {
        throw PmImportException.ParseFailed("invalid export.data")
    }
    val logins = mutableListOf<PasswordEntry>()
    val cards = mutableListOf<CardEntry>()
    val ids = mutableListOf<IdEntry>()
    var skipped = 0
    val accounts = root.optJSONArray("accounts") ?: JSONArray()
    for (a in 0 until accounts.length()) {
        val vaults = accounts.optJSONObject(a)?.optJSONArray("vaults") ?: continue
        for (v in 0 until vaults.length()) {
            val items = vaults.optJSONObject(v)?.optJSONArray("items") ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val overview = item.optJSONObject("overview")
                val title = overview?.optString("title", "")?.ifBlank { "Untitled" } ?: "Untitled"
                val details = item.optJSONObject("details")
                val notesPlain = details?.optString("notesPlain", "").orEmpty()
                when (item.optString("categoryUuid", "")) {
                    "001" -> { // login
                        val fields = details?.optJSONArray("loginFields")
                        var username = ""
                        var password = ""
                        for (f in 0 until (fields?.length() ?: 0)) {
                            val lf = fields?.optJSONObject(f) ?: continue
                            when (lf.optString("designation", "")) {
                                "username" -> username = lf.optString("value", "")
                                "password" -> password = lf.optString("value", "")
                            }
                        }
                        var url = overview?.optString("url", "").orEmpty()
                        if (url.isBlank()) {
                            url = overview?.optJSONArray("urls")?.optJSONObject(0)
                                ?.optString("url", "").orEmpty()
                        }
                        logins += PasswordEntry(
                            title = title, username = username, password = password,
                            url = url, notes = notesPlain + totpNotes(details),
                        )
                    }
                    "002" -> { // credit card
                        var holder = ""
                        var number = ""
                        var brand = ""
                        var cvv = ""
                        var month = 1
                        var year = 2000
                        val sections = details?.optJSONArray("sections")
                        for (s in 0 until (sections?.length() ?: 0)) {
                            val flds = sections?.optJSONObject(s)?.optJSONArray("fields") ?: continue
                            for (f in 0 until flds.length()) {
                                val value = flds.optJSONObject(f)?.optJSONObject("value") ?: continue
                                when {
                                    value.has("creditCardNumber") ->
                                        number = value.optString("creditCardNumber", "").filter(Char::isDigit)
                                    value.has("string") && holder.isEmpty() ->
                                        holder = value.optString("string", "")
                                    value.has("creditCardType") ->
                                        brand = value.optString("creditCardType", "")
                                    value.has("monthYear") -> {
                                        val ym = value.optInt("monthYear", 0)
                                        if (ym > 0) {
                                            year = ym / 100
                                            month = (ym % 100).takeIf { it in 1..12 } ?: 1
                                        }
                                    }
                                    value.has("concealed") && cvv.isEmpty() ->
                                        cvv = value.optString("concealed", "")
                                    value.has("totp") -> Unit // appended to notes below
                                }
                            }
                        }
                        val extra = (if (brand.isNotBlank()) brand else "") + totpNotes(details)
                        cards += CardEntry(
                            label = title, holderName = holder, number = number,
                            expiryMonth = month, expiryYear = year, cvv = cvv,
                            notes = extra.trim(),
                        )
                    }
                    "003" -> { // secure note
                        logins += PasswordEntry(
                            title = "[Note] $title", username = "", password = "",
                            notes = (notesPlain + totpNotes(details)).trim(),
                        )
                    }
                    "004" -> { // identity
                        ids += IdEntry(
                            idType = "Other", label = title, idNumber = "",
                            nameOnId = overview?.optString("subtitle", "").orEmpty(),
                            notes = (notesPlain + totpNotes(details)).trim(),
                        )
                    }
                    else -> skipped++
                }
            }
        }
    }
    return PmImportDraft("1Password", logins, cards, ids, skipped)
}

/** Collects TOTP secrets from 1Password section fields into a notes suffix. */
private fun totpNotes(details: JSONObject?): String {
    if (details == null) return ""
    val sb = StringBuilder()
    val sections = details.optJSONArray("sections") ?: return ""
    for (s in 0 until sections.length()) {
        val flds = sections.optJSONObject(s)?.optJSONArray("fields") ?: continue
        for (f in 0 until flds.length()) {
            val value = flds.optJSONObject(f)?.optJSONObject("value") ?: continue
            if (value.has("totp")) {
                val secret = value.optString("totp", "")
                if (secret.isNotBlank()) sb.append("\nTOTP: $secret")
            }
        }
    }
    return sb.toString()
}

// ---------- CSV (1Password / Bitwarden / Dashlane single) ----------

/** Minimal RFC-4180 reader: quotes, escaped quotes, CRLF. */
private fun parseCsvRows(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cur = StringBuilder()
    var inQuotes = false
    var i = if (text.startsWith('\uFEFF')) 1 else 0
    while (i < text.length) {
        val c = text[i]
        when {
            inQuotes && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                cur.append('"'); i += 2
            }
            c == '"' -> { inQuotes = !inQuotes; i++ }
            !inQuotes && c == ',' -> { row += cur.toString(); cur.clear(); i++ }
            !inQuotes && (c == '\n' || c == '\r') -> {
                row += cur.toString(); cur.clear()
                if (row.any { it.isNotEmpty() }) rows += row
                row = mutableListOf()
                i++
                if (c == '\r' && i < text.length && text[i] == '\n') i++
            }
            else -> { cur.append(c); i++ }
        }
    }
    row += cur.toString()
    if (row.any { it.isNotEmpty() }) rows += row
    return rows
}

private fun parseCsvExport(displayName: String, text: String): PmImportDraft {
    val rows = parseCsvRows(text)
    if (rows.isEmpty()) throw PmImportException.UnsupportedFormat()
    val header = rows[0].map { it.trim().lowercase() }
    return when {
        "cardholdername" in header && "cardnumber" in header -> parseNordPassCsv(header, rows.drop(1))
        "login_username" in header -> parseBitwardenCsv(header, rows.drop(1))
        header.getOrNull(0) == "title" && "website" in header -> parseOnePasswordCsv(header, rows.drop(1))
        else -> throw PmImportException.UnsupportedFormat()
    }
}

private fun col(header: List<String>, vararg names: String): Int =
    names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1

private fun List<String>.getC(i: Int): String = if (i in indices) this[i] else ""

private fun parseOnePasswordCsv(header: List<String>, rows: List<List<String>>): PmImportDraft {
    val t = col(header, "title"); val w = col(header, "website")
    val u = col(header, "username"); val p = col(header, "password")
    val n = col(header, "notes"); val otp = col(header, "one-time password", "one time password")
    val logins = rows.mapNotNull { r ->
        val title = r.getC(t).ifBlank { return@mapNotNull null }
        val notes = r.getC(n)
        val secret = r.getC(otp)
        PasswordEntry(
            title = title, username = r.getC(u), password = r.getC(p), url = r.getC(w),
            notes = (notes + if (secret.isNotBlank()) "\nTOTP: $secret" else "").trim(),
        )
    }
    return PmImportDraft("1Password CSV", logins, emptyList(), emptyList(), 0)
}

private fun parseBitwardenCsv(header: List<String>, rows: List<List<String>>): PmImportDraft {
    val type = col(header, "type"); val name = col(header, "name")
    val notes = col(header, "notes"); val uri = col(header, "login_uri")
    val user = col(header, "login_username"); val pass = col(header, "login_password")
    val totp = col(header, "login_totp")
    val logins = mutableListOf<PasswordEntry>()
    var skipped = 0
    for (r in rows) {
        val title = r.getC(name)
        if (title.isBlank()) continue
        when (r.getC(type).lowercase()) {
            "login" -> {
                val secret = r.getC(totp)
                val noteText = r.getC(notes)
                logins += PasswordEntry(
                    title = title, username = r.getC(user), password = r.getC(pass),
                    url = r.getC(uri),
                    notes = (noteText + if (secret.isNotBlank()) "\nTOTP: $secret" else "").trim(),
                )
            }
            "note" -> logins += PasswordEntry(
                title = "[Note] $title", username = "", password = "", notes = r.getC(notes),
            )
            else -> skipped++
        }
    }
    return PmImportDraft("Bitwarden CSV", logins, emptyList(), emptyList(), 0)
}

// ---------- NordPass CSV ----------

private fun parseMmYy(raw: String): Pair<Int, Int> {
    val t = raw.trim()
    // "YYYY-MM" (year first), "MM/YY", "MM/YYYY", "MM-YY", "MMYY".
    val ym = Regex("""^(\d{4})[-/](\d{1,2})$""").matchEntire(t)
    if (ym != null) {
        val m = ym.groupValues[2].toInt()
        if (m in 1..12) return m to ym.groupValues[1].toInt()
    }
    val compact = Regex("""^(\d{2})(\d{2})$""").matchEntire(t)
    val parts = if (compact != null) listOf(compact.groupValues[1], compact.groupValues[2]) else t.split("/", "-")
    val month = parts.getOrNull(0)?.trim()?.toIntOrNull()?.takeIf { it in 1..12 } ?: 1
    val yearRaw = parts.getOrNull(1)?.trim()?.toIntOrNull()
    val year = when {
        yearRaw == null -> 2000
        yearRaw < 100 -> 2000 + yearRaw
        else -> yearRaw
    }
    return month to year
}

private fun parseNordPassCsv(header: List<String>, rows: List<List<String>>): PmImportDraft {
    val name = col(header, "name")
    val url = col(header, "url")
    val user = col(header, "username")
    val pass = col(header, "password")
    val note = col(header, "note")
    val holder = col(header, "cardholdername")
    val num = col(header, "cardnumber")
    val cvc = col(header, "cvc")
    val pin = col(header, "pin")
    val exp = col(header, "expirydate")
    val type = col(header, "type")
    val logins = mutableListOf<PasswordEntry>()
    val cards = mutableListOf<CardEntry>()
    var skipped = 0
    for (r in rows) {
        val title = r.getC(name).trim()
        if (title.isBlank()) continue
        when (r.getC(type).trim().lowercase()) {
            "password" -> logins += PasswordEntry(
                title = title,
                username = r.getC(user).trim(),
                password = r.getC(pass),
                url = r.getC(url).trim(),
                notes = r.getC(note).trim(),
            )
            "credit_card" -> {
                val (month, year) = parseMmYy(r.getC(exp))
                cards += CardEntry(
                    label = title,
                    holderName = r.getC(holder).trim(),
                    number = r.getC(num).filter(Char::isDigit),
                    expiryMonth = month,
                    expiryYear = year,
                    cvv = r.getC(cvc).trim(),
                    pin = r.getC(pin).trim(),
                    notes = r.getC(note).trim(),
                )
            }
            else -> skipped++ // "folder" rows and anything else
        }
    }
    return PmImportDraft("NordPass", logins, cards, emptyList(), skipped)
}

// ---------- Dashlane ZIP ----------

private fun parseDashlaneZip(displayName: String, entries: Map<String, ByteArray>): PmImportDraft {
    fun csv(name: String): List<List<String>> {
        val bytes = entries.entries.firstOrNull { it.key.endsWith(name) }?.value
            ?: return emptyList()
        return parseCsvRows(bytes.toString(Charsets.UTF_8))
    }
    val logins = mutableListOf<PasswordEntry>()
    val cards = mutableListOf<CardEntry>()
    val ids = mutableListOf<IdEntry>()
    var skipped = 0

    val creds = csv("credentials.csv")
    if (creds.isNotEmpty()) {
        val h = creds[0].map { it.trim().lowercase() }
        val title = col(h, "title"); val user = col(h, "username")
        val pass = col(h, "password"); val note = col(h, "note")
        val url = col(h, "url"); val otp = col(h, "otpsecret", "otpurl")
        for (r in creds.drop(1)) {
            val t = r.getC(title)
            if (t.isBlank()) continue
            val secret = r.getC(otp)
            logins += PasswordEntry(
                title = t, username = r.getC(user), password = r.getC(pass), url = r.getC(url),
                notes = (r.getC(note) + if (secret.isNotBlank()) "\nTOTP: $secret" else "").trim(),
            )
        }
    }

    val payments = csv("payments.csv")
    if (payments.isNotEmpty()) {
        val h = payments[0].map { it.trim().lowercase() }
        val type = col(h, "type"); val name = col(h, "account_name")
        val holder = col(h, "account_holder"); val num = col(h, "cc_number")
        val code = col(h, "code"); val em = col(h, "expiration_month"); val ey = col(h, "expiration_year")
        val bank = col(h, "issuing_bank")
        for (r in payments.drop(1)) {
            val isCard = r.getC(type).contains("card", ignoreCase = true) || r.getC(num).isNotBlank()
            if (!isCard) {
                skipped++ // bank accounts: no vault type for these yet
                continue
            }
            cards += CardEntry(
                label = r.getC(name).ifBlank { "Card" },
                holderName = r.getC(holder),
                number = r.getC(num).filter(Char::isDigit),
                expiryMonth = r.getC(em).toIntOrNull()?.takeIf { it in 1..12 } ?: 1,
                expiryYear = r.getC(ey).toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: 2000,
                cvv = r.getC(code),
                notes = r.getC(bank),
            )
        }
    }

    val notes = csv("securenotes.csv")
    if (notes.isNotEmpty()) {
        val h = notes[0].map { it.trim().lowercase() }
        val title = col(h, "title"); val note = col(h, "note")
        for (r in notes.drop(1)) {
            val t = r.getC(title)
            if (t.isBlank()) continue
            logins += PasswordEntry(title = "[Note] $t", username = "", password = "", notes = r.getC(note))
        }
    }

    val idsCsv = csv("ids.csv")
    if (idsCsv.isNotEmpty()) {
        val h = idsCsv[0].map { it.trim().lowercase() }
        val type = col(h, "type"); val number = col(h, "number"); val name = col(h, "name")
        val exp = col(h, "expiration_date")
        for (r in idsCsv.drop(1)) {
            val t = r.getC(name)
            if (t.isBlank()) continue
            ids += IdEntry(
                idType = when (r.getC(type).lowercase()) {
                    "passport" -> "Passport"
                    "license", "driving_license" -> "Driving Licence"
                    else -> "Other"
                },
                label = t, idNumber = r.getC(number), validTill = r.getC(exp),
            )
        }
    }

    return PmImportDraft("Dashlane", logins, cards, ids, skipped)
}

// ---------- Commit to the vault (with dedupe) ----------

/**
 * Inserts the draft into the vault, skipping exact duplicates
 * (same title+username for logins, same number for cards, same label+number for IDs).
 * Returns Triple(insertedLogins, insertedCards, insertedIds).
 */
suspend fun commitPmImport(context: Context, draft: PmImportDraft): Triple<Int, Int, Int> {
    val db = FinManDatabase.get(context)
    return db.withTransaction {
    val dao = db.vaultDao()
    val existingLogins = dao.getAllPasswords().map { it.title to it.username }.toMutableSet()
    val existingCards = dao.getAllCards().map { it.number }.toMutableSet()
    val existingIds = dao.getAllIds().map { it.label to it.idNumber }.toMutableSet()

    var li = 0
    var ci = 0
    var ii = 0
    for (e in draft.logins) {
        if (existingLogins.add(e.title to e.username)) {
            dao.insertPassword(e); li++
        }
    }
    for (e in draft.cards) {
        if (e.number.isNotBlank() && existingCards.add(e.number)) {
            dao.insertCard(e); ci++
        } else if (e.number.isBlank()) {
            dao.insertCard(e); ci++
        }
    }
    for (e in draft.ids) {
        if (existingIds.add(e.label to e.idNumber)) {
            dao.insertId(e); ii++
        }
    }
    Triple(li, ci, ii)
    }
}

/** Streams the picked export through the same bounded parser used by tests. */
fun readPmExport(context: Context, uri: Uri, displayName: String): PmImportDraft =
    context.contentResolver.openInputStream(uri)?.use { parsePmExport(displayName, it) }
        ?: throw PmImportException.ParseFailed("couldn't read the file")

/** Compatibility helper for callers needing bytes; never allocates an unbounded picked file. */
fun readExportBytes(context: Context, uri: Uri): ByteArray =
    context.contentResolver.openInputStream(uri)?.use {
        ExportReadLimits.readBytes(it, ExportReadLimits.PM_COMPRESSED_BYTES,
            "This export is too large to import safely. Try a smaller export.")
    } ?: throw PmImportException.ParseFailed("couldn't read the file")
