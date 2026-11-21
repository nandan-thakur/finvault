package app.finman

import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.export.CsvExportData
import app.finman.export.CsvTarget
import app.finman.export.countRows
import app.finman.export.generateCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure unit tests for the plaintext CSV export (app.finman.export).
 * Pin the exact vendor headers (importers reject anything else) and the
 * type-mapping decisions from docs/csv-export-research.md. All data is
 * synthetic. AUTHORED 21 Nov; not yet executed (no test run available).
 */
class CsvExportTest {

    /** RFC 4180 record splitter: record breaks are CRLF/LF OUTSIDE quoted
     *  fields only (kotlin .lines() would shred multi-line note fields). */
    private fun csvRecords(csv: String): List<String> {
        val records = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < csv.length) {
            val c = csv[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < csv.length && csv[i + 1] == '"') {
                        sb.append('"'); sb.append('"'); i++
                    } else {
                        inQuotes = !inQuotes
                        sb.append(c)
                    }
                }
                !inQuotes && c == '\r' && i + 1 < csv.length && csv[i + 1] == '\n' -> {
                    records += sb.toString(); sb.clear(); i++
                }
                !inQuotes && c == '\n' -> { records += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty()) records += sb.toString()
        return records
    }

    private fun sample() = CsvExportData(
        logins = listOf(
            PasswordEntry(
                id = 1, title = "Gmail", username = "me@example.com",
                password = "p@ss,word\"1", url = "https://mail.google.com",
                notes = "line one\nline two", createdAt = 1000, updatedAt = 1000,
            ),
        ),
        notes = listOf(
            SecureNoteEntry(id = 2, title = "Journal", body = "secret, with comma", createdAt = 1000, updatedAt = 1000),
        ),
        cards = listOf(
            CardEntry(
                id = 3, label = "HDFC Regalia", holderName = "NANDAN T",
                number = "4111111111111111", expiryMonth = 7, expiryYear = 2029,
                cvv = "123", pin = "", notes = "", owner = "Me", bank = "HDFC",
                cardType = "Credit", network = "Visa", createdAt = 1000, updatedAt = 1000,
            ),
        ),
        banks = listOf(
            BankAccountEntry(
                id = 4, label = "HDFC Savings", bankName = "HDFC Bank",
                accountNumber = "50100234567890", ifsc = "HDFC0001234",
                ibUserId = "nandan123", ibPassword = "s3cret!",
                passwordUpdatedAt = 1700000000000, createdAt = 1000, updatedAt = 1000,
            ),
        ),
    )

    @Test
    fun bitwarden_headerIsExact_andLoginsMapToLoginRows() {
        val csv = generateCsv(CsvTarget.BITWARDEN, sample())
        val lines = csvRecords(csv)
        assertEquals(
            "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp",
            lines[0],
        )
        val login = lines[1]
        assertTrue(login.startsWith("FinVault,0,login,Gmail,"))
        assertTrue(login.contains("https://mail.google.com,me@example.com"))
        // Password contains a comma and a quote: must be RFC 4180 quoted.
        assertTrue(login.contains("\"p@ss,word\"\"1\""))
        // Notes contain a newline: quoted field.
        assertTrue(login.contains("\"line one\nline two\""))
    }

    @Test
    fun bitwarden_cardsBecomeNotes_becauseCsvCannotCarryCards() {
        val csv = generateCsv(CsvTarget.BITWARDEN, sample())
        assertTrue(csv.contains("FinVault,0,note,HDFC Regalia,"))
        assertTrue(csv.contains("Card number: 4111111111111111"))
    }

    @Test
    fun bitwarden_bankMapsToLoginRow_withCredentials() {
        // The date string depends on the default timezone; pin UTC so the
        // expected DD/MM/YYYY is deterministic (14/11/2023 for the fixture).
        val previousTz = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        try {
            bankMapsToLoginRowAssert()
        } finally {
            java.util.TimeZone.setDefault(previousTz)
        }
    }

    private fun bankMapsToLoginRowAssert() {
        val csv = generateCsv(CsvTarget.BITWARDEN, sample())
        val bankRow = csvRecords(csv).first { it.contains("HDFC Savings") }
        assertTrue(bankRow.startsWith("FinVault,0,login,HDFC Savings,"))
        assertTrue(bankRow.endsWith(",nandan123,s3cret!,"))
        assertTrue(bankRow.contains("Net-banking password last updated: 14/11/2023"))
    }

    @Test
    fun lastpass_usesSentinelUrls_forNotesAndBareLogins() {
        val csv = generateCsv(CsvTarget.LASTPASS, sample())
        val lines = csvRecords(csv)
        assertEquals("url,username,password,totp,extra,name,grouping,fav", lines[0])
        assertTrue(lines.any { it.startsWith("http://sn,,,,") && it.endsWith(",Journal,FinVault,0") })
        // Bank account has no URL: the http:// sentinel, credentials inline.
        assertTrue(lines.any { it.startsWith("http://,nandan123,s3cret!,") })
    }

    @Test
    fun nordpass_cardsFillNativeCardColumns() {
        val csv = generateCsv(CsvTarget.NORDPASS, sample())
        val lines = csvRecords(csv)
        assertEquals(
            "name,url,username,password,note,cardholdername,cardnumber,cvc,expirydate,zipcode,folder,full_name,phone_number,email,address1,address2,city,country,state,totp,shared_folder",
            lines[0],
        )
        val cardRow = lines.first { it.startsWith("HDFC Regalia,") }
        assertTrue(cardRow.contains(",NANDAN T,4111111111111111,123,07/2029,"))
    }

    @Test
    fun onepassword_isHeaderless_andBanksExportAsNoteRows() {
        val csv = generateCsv(CsvTarget.ONEPASSWORD, sample())
        val lines = csvRecords(csv)
        // First line is data, not a header.
        assertTrue(lines[0].startsWith("Gmail,https://mail.google.com,me@example.com,"))
        // Card row: label, number, MM/YY, cvv, holder.
        assertTrue(lines.any { it == "HDFC Regalia,4111111111111111,07/29,123,NANDAN T" })
        // Bank row: label + note text carrying credentials.
        assertTrue(lines.any { it.startsWith("\"HDFC Savings\"") || it.startsWith("HDFC Savings,") })
    }

    @Test
    fun dashlane_usesTemplateColumns_andLoginType() {
        val csv = generateCsv(CsvTarget.DASHLANE, sample())
        val lines = csvRecords(csv)
        assertEquals("collections,favorite,Type,name,note,username,url,password,totp", lines[0])
        assertTrue(lines[1].startsWith("FinVault,0,Login,Gmail,"))
        assertTrue(lines.any { it.startsWith("FinVault,0,Secure Note,Journal,") })
    }

    @Test
    fun countRows_coversEveryExportableKind() {
        assertEquals(4, countRows(sample()))
        assertEquals(0, countRows(CsvExportData()))
    }

    @Test
    fun quoting_handlesCommasQuotesAndNewlines() {
        val data = CsvExportData(
            notes = listOf(
                SecureNoteEntry(id = 1, title = "plain", body = "a,b\"c\nd", createdAt = 0, updatedAt = 0),
            ),
        )
        val csv = generateCsv(CsvTarget.BITWARDEN, data)
        assertTrue(csv.contains("\"a,b\"\"c\nd\""))
        // Untouched simple values stay bare.
        assertFalse(csv.contains("\"plain\""))
    }
}

class CsvExportCaveatAndSafetyTest {

    @Test
    fun caveats_nameDroppedKindsAndBankSemantics_beforeExport() {
        val data = CsvExportData(
            cards = listOf(
                CardEntry(label = "C", holderName = "H", number = "4111111111111111", expiryMonth = 1, expiryYear = 2030, cvv = "1"),
            ),
            banks = listOf(
                BankAccountEntry(label = "B", bankName = "Bank", accountNumber = "123456789"),
            ),
        )
        val bw = app.finman.export.targetCaveats(CsvTarget.BITWARDEN, data)
        assertTrue(bw.any { it.contains("1 card(s) become secure notes") })
        assertTrue(bw.any { it.contains("1 bank account(s) become login entries") && it.contains("password-last-updated") })
        assertTrue(bw.any { it.contains("Documents are never included") })
        // Every target must disclose the spreadsheet-formula risk without mutating data.
        CsvTarget.entries.forEach { t ->
            assertTrue(app.finman.export.targetCaveats(t, data).any { it.contains("verbatim") })
        }
    }

    @Test
    fun formulaLeadingSecrets_arePreservedVerbatim_notSanitised() {
        // A password that looks like a spreadsheet formula must come out
        // byte-for-byte: silently mutating it would corrupt the credential.
        val evil = "=cmd|'/c calc'!A1"
        val data = CsvExportData(
            logins = listOf(PasswordEntry(title = "T", username = "+u", password = evil)),
        )
        val csv = generateCsv(CsvTarget.BITWARDEN, data)
        assertTrue(csv.contains(",$evil,") || csv.contains(",\"$evil\","))
        assertTrue(csv.contains("+u"))
    }
}
