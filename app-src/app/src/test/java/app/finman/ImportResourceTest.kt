package app.finman

import app.finman.export.GenericExportData
import app.finman.export.GenericImportCommit
import app.finman.export.PlaintextZip
import app.finman.export.generateGenericCsv
import app.finman.import.CappedImportStream
import app.finman.import.ExportReadLimits
import app.finman.import.ImportLimitException
import app.finman.import.PmImportException
import app.finman.import.PmReadLimits
import app.finman.import.parsePmExport
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportResourceTest {
    private val csv = "title,username,password,url\nSynthetic,user,secret,https://example.test\n"
    private fun archive(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
    private fun limits(metadata: Long = 4096, expanded: Long = 8192,
        compressed: Long = 8192, entries: Int = 20) = PmReadLimits(compressed, metadata, expanded, entries)
    private fun rejected(bytes: ByteArray, limits: PmReadLimits, fragment: String) {
        try {
            parsePmExport("synthetic.zip", ByteArrayInputStream(bytes), limits)
            fail("expected rejection")
        } catch (e: PmImportException.ParseFailed) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains(fragment))
        }
    }

    @Test fun textBudgetLeavesHeapForDecodedRowsAndTheOpenVault() {
        assertEquals(8L * 1024 * 1024, ExportReadLimits.textBudget(256L * 1024 * 1024))
        assertEquals(ExportReadLimits.TEXT_BYTES, ExportReadLimits.textBudget(8L * 1024 * 1024 * 1024))
    }

    @Test fun boundedReadAcceptsExactCapAndEmptyInput() {
        assertArrayEquals(byteArrayOf(1, 2), ExportReadLimits.readBytes(ByteArrayInputStream(byteArrayOf(1, 2)), 2, "limit"))
        assertEquals(0, ExportReadLimits.readBytes(ByteArrayInputStream(byteArrayOf()), 0, "limit").size)
    }

    @Test fun boundedReadStopsAtFirstExcessByte() {
        val source = ByteArrayInputStream(ByteArray(1000))
        try {
            ExportReadLimits.readBytes(source, 5, "limit")
            fail("expected limit")
        } catch (_: ImportLimitException) { assertEquals(994, source.available()) }
    }

    @Test fun boundedReadHandlesAZeroLengthProviderRead() {
        val bytes = ByteArrayInputStream(byteArrayOf(1, 2, 3))
        val source = object : InputStream() {
            override fun read() = bytes.read()
            override fun read(b: ByteArray, off: Int, len: Int) = 0
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), ExportReadLimits.readBytes(source, 3, "limit"))
    }

    @Test fun compressedCounterCoversSingleAndBulkReads() {
        val source = CappedImportStream(ByteArrayInputStream(ByteArray(100)), 5)
        assertEquals(0, source.read())
        assertEquals(4, source.read(ByteArray(4)))
        try { source.read(); fail("expected compressed cap") } catch (_: ImportLimitException) { }
    }

    @Test fun skippingCannotBypassCompressedByteCounter() {
        val source = CappedImportStream(ByteArrayInputStream(ByteArray(100)), 5)
        assertEquals(4L, source.skip(4))
        try { source.skip(2); fail("expected compressed cap") } catch (_: ImportLimitException) { }
    }

    @Test fun pickedTextIsBoundedBeforeParsing() {
        rejected(csv.toByteArray(), limits(metadata = 10), "too much text")
    }

    @Test fun compressedBytesAreCountedRatherThanTrustingAvailable() {
        rejected(archive("credentials.csv" to csv), limits(compressed = 16), "too large")
    }

    @Test fun nestedDashlaneBomPreservesTheFirstHeader() {
        val draft = parsePmExport("dashlane.zip", archive("folder/credentials.csv" to "\uFEFF$csv"))
        assertEquals("Dashlane", draft.sourceName)
        assertEquals("Synthetic", draft.logins.single().title)
        assertEquals("user", draft.logins.single().username)
    }

    @Test fun nestedOnePuxBomIsAccepted() {
        val draft = parsePmExport("one.1pux", archive("export.data" to "\uFEFF{\"accounts\":[]}"))
        assertEquals("1Password", draft.sourceName)
    }

    @Test fun metadataExpansionCannotExceedItsBudget() {
        rejected(archive("credentials.csv" to csv.repeat(100)), limits(metadata = 128, expanded = 20000), "expands")
    }

    @Test fun ignoredAttachmentsStillCountTowardExpansion() {
        rejected(archive("files/unused.bin" to "x".repeat(1000), "credentials.csv" to csv),
            limits(expanded = 100), "expands")
    }

    @Test fun directoryPayloadCannotBypassExpansionLimit() {
        rejected(archive("payload/" to "x".repeat(1000), "credentials.csv" to csv),
            limits(expanded = 100), "expands")
    }

    @Test fun entryCountIncludesEmptyUnknownEntries() {
        rejected(archive("a" to "", "b" to "", "credentials.csv" to csv), limits(entries = 1), "too many")
    }

    @Test fun duplicateMetadataInDifferentFoldersIsRejected() {
        rejected(archive("a/credentials.csv" to csv, "b/CREDENTIALS.CSV" to csv), limits(), "duplicate")
    }

    @Test fun metadataBudgetIsSharedAcrossEntries() {
        rejected(archive("credentials.csv" to csv, "payments.csv" to csv),
            limits(metadata = csv.toByteArray().size.toLong() + 1), "expands")
    }

    @Test fun ignoredAttachmentDoesNotChangeParsedMetadata() {
        val draft = parsePmExport("dashlane.zip", archive("files/unused.bin" to "x".repeat(20000), "credentials.csv" to csv))
        assertEquals("Synthetic", draft.logins.single().title)
    }

    @Test fun streamedPlaintextAcceptsExactByteLimits() {
        val bytes = "name,cardholdername,cardnumber,cvc,type\nSynthetic,Holder,4111,123,credit_card".toByteArray()
        val draft = parsePmExport("synthetic.csv", ByteArrayInputStream(bytes),
            limits(metadata = bytes.size.toLong(), compressed = bytes.size.toLong()))
        assertEquals("Synthetic", draft.cards.single().label)
    }

    @Test fun genericZipDoesNotCopyTrailingInput() {
        val bytes = archive("vault.csv" to generateGenericCsv(GenericExportData()))
        val source = ByteArrayInputStream(bytes + ByteArray(1024 * 1024))
        GenericImportCommit.parse(source)
        assertTrue(source.available() > 1000000)
    }

    @Test fun genericZipRejectsDuplicateDocumentFiles() {
        val bytes = archive("vault.csv" to generateGenericCsv(GenericExportData()), "files/a" to "first", "files/b" to "second")
        val name = "files/b".toByteArray()
        for (i in 0..bytes.size - name.size) {
            if (name.indices.all { bytes[i + it] == name[it] }) bytes[i + name.lastIndex] = 'a'.code.toByte()
        }
        try {
            PlaintextZip.readZip(ByteArrayInputStream(bytes))
            fail("expected duplicate-file rejection")
        } catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("duplicate")) }
    }

    @Test fun genericPickerStreamsCsvAndZipThroughTheSameParser() {
        val generic = generateGenericCsv(GenericExportData())
        val bare = GenericImportCommit.parse(ByteArrayInputStream(("\uFEFF" + generic).toByteArray()))
        val zipped = GenericImportCommit.parse(ByteArrayInputStream(archive("vault.csv" to generic)))
        assertTrue(bare.first.isEmpty())
        assertTrue(zipped.first.isEmpty())
        assertTrue(zipped.second.isEmpty())
    }
}
