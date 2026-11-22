package app.finman.backup

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyRestoreTest {
    @get:Rule val temp = TemporaryFolder()
    private fun fixture(): Pair<File, File> {
        val root = temp.newFolder()
        return File(root, "vault.db").apply { writeText("current") } to
            File(root, "docs").apply { mkdirs(); File(this, "proof.enc").writeText("existing file") }
    }
    @Test fun failedValidationNeverClosesOrOverwritesCurrentVault() {
        val (db, docs) = fixture(); var closed = false
        try { LegacyRestore.install(db, docs, "wrong-key".toByteArray(), { error("invalid schema/key") }, { closed = true }); fail("must fail") }
        catch (_: IllegalStateException) { }
        assertFalse(closed); assertEquals("current", db.readText()); assertTrue(File(docs, "proof.enc").exists())
    }
    @Test fun missingDocumentFailsBeforeSwapWithoutDroppingExistingFiles() {
        val (db, docs) = fixture(); var closed = false
        try { LegacyRestore.install(db, docs, "candidate".toByteArray(), { listOf("missing.enc") }, { closed = true }); fail("must fail") }
        catch (_: IllegalArgumentException) { }
        assertFalse(closed); assertEquals("current", db.readText()); assertTrue(File(docs, "proof.enc").exists())
    }
    @Test fun sameInstallationRestorePreservesDocumentsAndKeepsSafetyCopy() {
        val (db, docs) = fixture(); var checked = false
        LegacyRestore.install(db, docs, "valid old database".toByteArray(), {
            assertEquals("valid old database", it.readText()); checked = true; listOf("proof.enc")
        }, { assertTrue(checked) })
        assertEquals("valid old database", db.readText())
        assertEquals("existing file", File(docs, "proof.enc").readText())
        assertEquals("current", File(db.path + ".pre-restore").readText())
    }
    @Test fun invalidReferenceCannotEscapeDocumentDirectory() {
        val (db, docs) = fixture()
        try { LegacyRestore.install(db, docs, byteArrayOf(1), { listOf("../vault.db") }, { fail("must not swap") }); fail("must fail") }
        catch (_: IllegalArgumentException) { }
        assertEquals("current", db.readText())
    }
}
