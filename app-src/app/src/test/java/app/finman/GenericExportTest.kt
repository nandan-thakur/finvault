package app.finman

import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.export.GENERIC_CSV_HEADER
import app.finman.export.GenericExportData
import app.finman.export.PlaintextZip
import app.finman.export.col
import app.finman.export.countGenericRows
import app.finman.export.generateGenericCsv
import app.finman.export.parseGenericCsv
import app.finman.export.planGenericImport
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Generic plaintext interchange format (user scope 21 Nov 2026): header
 * exactness, RFC 4180 quoting, full-type roundtrip through the parser and
 * the import planner, duplicate skipping, and ZIP archive roundtrip with
 * document blobs. Synthetic data only.
 */
class GenericExportTest {

    private fun sampleData(): GenericExportData {
        val login = PasswordEntry(
            title = "Synth Gmail", username = "synth@example.com", password = "p@ss, \"word\"",
            url = "https://mail.example.com", notes = "line one\nline two ₹",
            createdAt = 1_700_000_000_000L, updatedAt = 1_700_000_100_000L,
        )
        val note = SecureNoteEntry(
            title = "Synth note", body = "body with, comma and \"quote\"",
            createdAt = 1_700_000_200_000L, updatedAt = 1_700_000_300_000L,
        )
        val card = CardEntry(
            label = "Synth HDFC", holderName = "TEST USER", number = "4111111111111111",
            expiryMonth = 7, expiryYear = 2030, cvv = "123", pin = "4321",
            owner = "Me", bank = "HDFC", cardType = "Credit", network = "Visa",
            notes = "", createdAt = 1_700_000_400_000L, updatedAt = 1_700_000_500_000L,
        )
        val bank = BankAccountEntry(
            label = "Synth Savings", bankName = "Synth Bank", accountNumber = "50100234567890",
            ifsc = "SYNB0001234", branch = "Main", accountType = "Savings", holderName = "TEST USER",
            ibUserId = "ibuser", ibPassword = "ibpass!", passwordUpdatedAt = 1_700_000_600_000L,
            notes = "bank note", createdAt = 1_700_000_700_000L, updatedAt = 1_700_000_800_000L,
        )
        val id = IdEntry(
            idType = "Aadhaar", label = "Synth Aadhaar", idNumber = "1111 2222 3333",
            nameOnId = "TEST USER", validTill = "", address = "Ranchi",
            notes = "", createdAt = 1_700_000_900_000L, updatedAt = 1_700_001_000_000L,
        )
        val doc = DocumentEntry(
            name = "synth.pdf", category = "Bank statement", personName = "Me",
            mimeType = "application/pdf", sizeBytes = 5, storedName = "blob-1",
            ownerType = null, ownerId = null, createdAt = 1_700_001_100_000L,
        )
        return GenericExportData(
            logins = listOf(login), notes = listOf(note), cards = listOf(card),
            banks = listOf(bank), ids = listOf(id), documents = listOf(doc),
        )
    }

    @Test
    fun headerIsExact() {
        val csv = generateGenericCsv(GenericExportData())
        assertEquals(GENERIC_CSV_HEADER, csv)
        assertEquals(40, GENERIC_CSV_HEADER.split(",").size)
    }

    @Test
    fun quotingAndUnicodeSurvive() {
        val csv = generateGenericCsv(sampleData())
        // CRLF record breaks, quoted multiline field intact.
        assertTrue(csv.contains("\r\n"))
        val rows = parseGenericCsv(csv)
        val login = rows.single { it.col("type") == "login" }
        assertEquals("p@ss, \"word\"", login.col("password"))
        assertEquals("line one\nline two ₹", login.col("notes"))
        val note = rows.single { it.col("type") == "note" }
        assertEquals("body with, comma and \"quote\"", note.col("body"))
    }

    @Test
    fun fieldsLandInNamedColumns() {
        val rows = parseGenericCsv(generateGenericCsv(sampleData()))
        val card = rows.single { it.col("type") == "card" }
        assertEquals("4111111111111111", card.col("number"))
        assertEquals("7", card.col("expiry_month"))
        assertEquals("2030", card.col("expiry_year"))
        assertEquals("HDFC", card.col("bank"))
        assertEquals("Visa", card.col("network"))
        assertEquals("4321", card.col("pin"))
        val bank = rows.single { it.col("type") == "bank" }
        assertEquals("50100234567890", bank.col("account_number"))
        assertEquals("SYNB0001234", bank.col("ifsc"))
        assertEquals("1700000600000", bank.col("password_updated_at"))
        val id = rows.single { it.col("type") == "id" }
        assertEquals("Aadhaar", id.col("id_type"))
        assertEquals("1111 2222 3333", id.col("id_number"))
        val doc = rows.single { it.col("type") == "document" }
        assertEquals("Bank statement", doc.col("category"))
        assertEquals("Me", doc.col("person_name"))
        assertEquals("5", doc.col("size_bytes"))
    }

    @Test
    fun roundtripThroughImportPlannerPreservesItems() {
        val data = sampleData()
        val csv = generateGenericCsv(data)
        val plan = planGenericImport(
            parseGenericCsv(csv),
            blobs = emptyMap(),
            existing = GenericExportData(),
            now = 1_800_000_000_000L,
        )
        assertEquals(1, plan.logins.size)
        assertEquals("Synth Gmail", plan.logins[0].title)
        assertEquals(1_700_000_000_000L, plan.logins[0].createdAt)
        assertEquals(1, plan.cards.size)
        assertEquals(7, plan.cards[0].expiryMonth)
        assertEquals(2030, plan.cards[0].expiryYear)
        assertEquals(1, plan.banks.size)
        assertEquals(1_700_000_600_000L, plan.banks[0].passwordUpdatedAt)
        assertEquals(1, plan.ids.size)
        assertEquals(1, plan.notes.size)
        // The one document row has no blob in a bare-CSV import.
        assertEquals(0, plan.documents.size)
        assertEquals(1, plan.skippedDocumentsNoFile)
        assertEquals(0, plan.skippedDuplicates)
    }

    @Test
    fun duplicatesAreSkippedAgainstExistingVault() {
        val data = sampleData()
        val plan = planGenericImport(
            parseGenericCsv(generateGenericCsv(data)),
            blobs = emptyMap(),
            existing = data,
            now = 1_800_000_000_000L,
        )
        assertEquals(0, plan.addedCount)
        assertEquals(6, plan.skippedDuplicates)
    }

    @Test
    fun parserRejectsNonGenericCsv() {
        try {
            parseGenericCsv("url,username,password\nhttp://x,u,p")
            fail("expected rejection of a non-generic CSV")
        } catch (e: IllegalArgumentException) {
            // expected: no type column
        }
    }

    @Test
    fun zipRoundtripCarriesCsvAndBlobs() {
        val data = sampleData()
        val blobBytes = "synth blob bytes ₹".toByteArray()
        val out = ByteArrayOutputStream()
        PlaintextZip.writeZip(
            data = data,
            openBlob = { name ->
                if (name == "blob-1") ByteArrayInputStream(blobBytes) else null
            },
            out = out,
        )
        val read = PlaintextZip.readZip(ByteArrayInputStream(out.toByteArray()))
        assertTrue(read.rows.any { it.col("type") == "login" })
        val docRow = read.rows.single { it.col("type") == "document" }
        assertEquals("files/blob-1", docRow.col("file_name"))
        assertTrue(read.blobs["blob-1"]!!.contentEquals(blobBytes))

        val plan = planGenericImport(read.rows, read.blobs, existing = GenericExportData(), now = 1L)
        assertEquals(1, plan.documents.size)
        assertEquals("synth.pdf", plan.documents[0].name)
        assertEquals("Me", plan.documents[0].personName)
        assertTrue(plan.documents[0].blob.contentEquals(blobBytes))
        assertEquals(6, plan.addedCount)
    }

    @Test
    fun zipFailsLoudlyWhenBlobMissing() {
        val data = sampleData()
        try {
            PlaintextZip.writeZip(data, openBlob = { null }, out = ByteArrayOutputStream())
            fail("expected missing-blob failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("missing from storage"))
        }
    }

    @Test
    fun countRowsCoversEveryType() {
        assertEquals(6, countGenericRows(sampleData()))
    }

    @Test
    fun multiPartNoteSurvivesZipRoundtripAndOldFilesStillImport() {
        val parts = listOf("first part\nwith line", "second, \"quoted\" part", "")
        val body = app.finman.data.NoteBlocks.encode(parts)
        val data = GenericExportData(notes = listOf(SecureNoteEntry(title = "Multi", body = body, createdAt = 5L, updatedAt = 6L)))
        val out = ByteArrayOutputStream()
        PlaintextZip.writeZip(data, openBlob = { null }, out = out)
        val read = PlaintextZip.readZip(ByteArrayInputStream(out.toByteArray()))
        // Flattened readable body stays in "body" for other apps.
        assertEquals("first part\nwith line\n\nsecond, \"quoted\" part\n\n", read.rows.single().col("body"))
        val plan = planGenericImport(read.rows, read.blobs, existing = GenericExportData(), now = 1L)
        assertEquals(parts, app.finman.data.NoteBlocks.decode(plan.notes.single().body))
        // A file from before the note_parts column (36 columns) imports as one part.
        val oldCsv = GENERIC_CSV_HEADER.split(",").take(36).joinToString(",") + "\nnote,Old,,,,,legacy text,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,\n"
        val oldPlan = planGenericImport(parseGenericCsv(oldCsv), emptyMap(), GenericExportData(), 1L)
        assertEquals(listOf("legacy text"), app.finman.data.NoteBlocks.decode(oldPlan.notes.single().body))
        // Single-part notes still export an empty note_parts.
        val single = generateGenericCsv(GenericExportData(notes = listOf(SecureNoteEntry(title = "One", body = "plain"))))
        assertTrue(parseGenericCsv(single).single().col("note_parts").isEmpty())
    }
}
