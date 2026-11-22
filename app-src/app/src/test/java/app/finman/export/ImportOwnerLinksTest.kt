package app.finman.export

import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class ImportOwnerLinksTest {
    private fun card(id: Long = 41) = CardEntry(id = id, label = "Synthetic card", holderName = "TEST", number = "4111111111111111",
        expiryMonth = 7, expiryYear = 2030, cvv = "123", owner = "Me")
    private fun login(id: Long = 41) = PasswordEntry(id = id, title = "Synthetic login", username = "test", password = "secret", url = "https://example.test")
    private fun identity(id: Long = 41) = IdEntry(id = id, label = "Synthetic ID", idType = "Passport", idNumber = "TEST123", nameOnId = "TEST")
    private fun doc(type: String? = "CARD", id: Long? = 41, name: String = "Synthetic.pdf") = DocumentEntry(name = name,
        category = "Other", mimeType = "application/pdf", sizeBytes = 4, storedName = name + ".enc", ownerType = type, ownerId = id, createdAt = 1)
    private fun data() = GenericExportData(cards = listOf(card()), logins = listOf(login()), ids = listOf(identity()),
        documents = listOf(doc(), doc("PASSWORD", name = "Login.pdf"), doc("ID", name = "ID.pdf")))
    private fun rows(data: GenericExportData) = parseGenericCsv(generateGenericCsv(data) { it.storedName })
    private fun plan(data: GenericExportData, existing: GenericExportData = GenericExportData()): ImportPlan = planRows(rows(data), existing)
    private fun planRows(rows: List<GenericRow>, existing: GenericExportData = GenericExportData()): ImportPlan = planGenericImport(rows,
        rows.filter { it.col("type") == "document" }.associate { it.col("file_name") to byteArrayOf(1, 2, 3, 4) }, existing, 2)

    @Test fun exportCarriesOptionalSourceAndOwnerColumns() {
        val rows = rows(data())
        assertEquals(40, GENERIC_CSV_HEADER.split(",").size)
        rows.filter { it.col("type") in setOf("card", "login", "id") }.forEach { assertEquals("41", it.col("source_id")) }
        rows.filter { it.col("type") == "document" }.forEach { assertEquals("41", it.col("owner_id")); assertTrue(it.col("owner_type").isNotEmpty()) }
    }
    @Test fun newOwnersResolveByTypeAndPlannedIndexNotSourceId() {
        val plan = plan(data())
        assertEquals(0, plan.unresolvedOwnerLinks)
        assertEquals(setOf("CARD", "PASSWORD", "ID"), plan.documents.map { it.ownerTarget!!.type }.toSet())
        plan.documents.forEach { assertNull(it.ownerTarget!!.existingId); assertEquals(0, it.ownerTarget!!.plannedIndex) }
    }
    @Test fun uniqueExistingOwnersUseTheirActualLocalIds() {
        val existing = GenericExportData(cards = listOf(card(7)), logins = listOf(login(8).copy(password = "current")), ids = listOf(identity(9)))
        val plan = plan(data(), existing)
        assertEquals(0, plan.cards.size + plan.logins.size + plan.ids.size)
        assertEquals(listOf(7L, 8L, 9L), plan.documents.map { it.ownerTarget!!.existingId })
        assertEquals(0, plan.unresolvedOwnerLinks)
    }
    @Test fun matchingLocalNumberWithoutSourceOwnerRowNeverLinks() {
        val plan = plan(GenericExportData(documents = listOf(doc())), GenericExportData(cards = listOf(card())))
        assertNull(plan.documents.single().ownerTarget); assertEquals(1, plan.unresolvedOwnerLinks)
    }
    @Test fun sourceOwnerWithoutSourceIdDoesNotFallBackToLocalId() {
        val plan = plan(GenericExportData(cards = listOf(card(0)), documents = listOf(doc())), GenericExportData(cards = listOf(card())))
        assertEquals(1, plan.unresolvedOwnerLinks); assertNull(plan.documents.single().ownerTarget)
    }
    @Test fun ambiguousExistingCardsRemainStandalone() {
        val plan = plan(GenericExportData(cards = listOf(card()), documents = listOf(doc())), GenericExportData(cards = listOf(card(7), card(8))))
        assertEquals(1, plan.unresolvedOwnerLinks)
    }
    @Test fun ambiguousExistingPasswordsRemainStandalone() {
        val plan = plan(GenericExportData(logins = listOf(login()), documents = listOf(doc("PASSWORD"))), GenericExportData(logins = listOf(login(7), login(8))))
        assertEquals(1, plan.unresolvedOwnerLinks)
    }
    @Test fun ambiguousExistingIdsRemainStandalone() {
        val plan = plan(GenericExportData(ids = listOf(identity()), documents = listOf(doc("ID"))), GenericExportData(ids = listOf(identity(7), identity(8))))
        assertEquals(1, plan.unresolvedOwnerLinks)
    }
    @Test fun numberOnlyDedupeIsNotEnoughToAssignACardOwner() {
        val source = GenericExportData(cards = listOf(card()), documents = listOf(doc()))
        listOf(card(7).copy(label = "Other"), card(7).copy(holderName = "OTHER"), card(7).copy(owner = "Someone else")).forEach {
            val plan = plan(source, GenericExportData(cards = listOf(it)))
            assertTrue(plan.cards.isEmpty()); assertEquals(1, plan.unresolvedOwnerLinks)
        }
    }
    @Test fun numberOnlyDedupeIsNotEnoughToAssignAnIdOwner() {
        val source = GenericExportData(ids = listOf(identity()), documents = listOf(doc("ID")))
        listOf(identity(7).copy(label = "Other"), identity(7).copy(nameOnId = "OTHER")).forEach {
            assertEquals(1, plan(source, GenericExportData(ids = listOf(it))).unresolvedOwnerLinks)
        }
    }
    @Test fun conflictingDuplicateSourceIdsCannotChooseTheFirstOwner() {
        val source = GenericExportData(cards = listOf(card(), card().copy(label = "Other", number = "5555555555554444")), documents = listOf(doc()))
        assertEquals(1, plan(source).unresolvedOwnerLinks)
        assertEquals(1, planRows(rows(source).reversed()).unresolvedOwnerLinks)
    }
    @Test fun identicalDuplicateSourceRowsCanResolveOneExistingOwner() {
        val source = GenericExportData(cards = listOf(card(), card()), documents = listOf(doc()))
        val plan = plan(source, GenericExportData(cards = listOf(card(7))))
        assertEquals(7L, plan.documents.single().ownerTarget!!.existingId); assertEquals(0, plan.unresolvedOwnerLinks)
    }
    @Test fun invalidOrPartialOwnerMetadataIsReportedWithoutDroppingFiles() {
        val original = rows(GenericExportData(documents = listOf(doc())))
        listOf("UNKNOWN" to "41", "CARD" to "", "" to "41", "CARD" to "0", "ID" to "-1", "PASSWORD" to "not-a-number").forEach { (type, id) ->
            val plan = planRows(original.map { it + mapOf("owner_type" to type, "owner_id" to id) })
            assertEquals(1, plan.documents.size); assertEquals(1, plan.unresolvedOwnerLinks); assertNull(plan.documents.single().ownerTarget)
        }
    }
    @Test fun defaultLabelsAndDocumentBeforeOwnerResolveSafely() {
        val source = GenericExportData(cards = listOf(card().copy(label = "")), documents = listOf(doc(" card ")))
        val plan = planRows(rows(source).reversed())
        assertEquals("Imported card", plan.cards.single().label); assertEquals(0, plan.unresolvedOwnerLinks)
        assertEquals(0, plan.documents.single().ownerTarget!!.plannedIndex)
    }
    @Test fun old37ColumnFilesRemainNormalStandaloneImports() {
        val csv = generateGenericCsv(data()) { it.storedName }
        val old = csvRecords(csv).joinToString("\n") { record -> record.take(37).joinToString(",") { csvField(it) } }
        assertEquals(37, csvRecords(old).first().size)
        val plan = planRows(parseGenericCsv(old))
        assertEquals(3, plan.documents.size); assertEquals(0, plan.unresolvedOwnerLinks)
        assertTrue(plan.documents.all { !it.ownerRequested && it.ownerTarget == null })
    }
    @Test fun duplicateHeadersAreRejectedBeforeOwnerAssociation() {
        listOf("source_id", "owner_type", "owner_id", "number").forEach { column ->
            try { parseGenericCsv("type,$column,$column\ncard,1,2"); fail("expected duplicate-column rejection") }
            catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("duplicate column")) }
        }
    }
    @Test fun unresolvedLinksAreExplicitInTheSummary() {
        val plan = plan(GenericExportData(documents = listOf(doc())))
        assertTrue(GenericImportCommit.summary(plan).contains("1 document kept standalone"))
        assertFalse(GenericImportCommit.summary(plan(GenericExportData(documents = listOf(doc(null, null))))).contains("standalone"))
    }
    @Test fun zipRoundtripPreservesAllThreeOwnerRequests() {
        val output = ByteArrayOutputStream()
        PlaintextZip.writeZip(data(), { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }, output)
        val read = PlaintextZip.readZip(ByteArrayInputStream(output.toByteArray()))
        val plan = planGenericImport(read.rows, read.blobs, GenericExportData(), 2)
        assertEquals(3, plan.documents.size); assertEquals(0, plan.unresolvedOwnerLinks)
        assertTrue(plan.documents.all { it.ownerTarget != null && it.blob.size == 4 })
    }
    @Test fun missingFileRowsDoNotInventAnUnresolvedImportedDocument() {
        val plan = planGenericImport(rows(data()), existing = GenericExportData(), now = 2)
        assertEquals(3, plan.skippedDocumentsNoFile); assertEquals(0, plan.unresolvedOwnerLinks)
    }
    @Test fun identicalBlankCardsStayAmbiguousRatherThanPickingOne() {
        val source = GenericExportData(cards = listOf(card().copy(number = ""), card(42).copy(number = "")),
            documents = listOf(doc(), doc(id = 42, name = "Other.pdf")))
        val plan = plan(source)
        assertEquals(2, plan.cards.size); assertEquals(2, plan.unresolvedOwnerLinks)
    }
}
