package app.finman.backup

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreSwapTest {
    @get:Rule val temp = TemporaryFolder()
    private fun fixture(old: Boolean = true): List<File> {
        val root = temp.newFolder()
        val db = File(root, "vault.db"); val docs = File(root, "docs")
        if (old) { db.writeText("old database"); docs.mkdirs(); File(docs, "old.enc").writeText("old document") }
        val stagedDb = File(root, "new.db").apply { writeText("new database") }
        val stagedDocs = File(root, "new-docs").apply { mkdirs(); File(this, "new.enc").writeText("new document") }
        return listOf(db, docs, stagedDb, stagedDocs)
    }
    @Test fun successInstallsMatchingPairAndKeepsSafetyCopies() {
        val (db, docs, sd, sf) = fixture()
        RestoreSwap.install(db, docs, sd, sf)
        assertEquals("new database", db.readText()); assertTrue(File(docs, "new.enc").exists())
        assertEquals("old database", File(db.path + ".pre-restore").readText())
        assertFalse(File(db.path + ".restore-pending").exists())
    }
    @Test fun everyMoveFailureRestoresBothOldParts() {
        for (failAt in 1..4) {
            val (db, docs, sd, sf) = fixture()
            var moves = 0
            try { RestoreSwap.install(db, docs, sd, sf) { a, b -> if (++moves == failAt) false else a.renameTo(b) }; fail("must fail") }
            catch (_: IllegalStateException) { }
            assertEquals("old database", db.readText())
            assertEquals("old document", File(docs, "old.enc").readText())
            assertFalse(File(docs, "new.enc").exists())
        }
    }
    @Test fun freshInstallFailureDoesNotLeaveNewDatabase() {
        val (db, docs, sd, sf) = fixture(false)
        try { RestoreSwap.install(db, docs, sd, sf) { a, b -> if (a == sf) false else a.renameTo(b) }; fail("must fail") }
        catch (_: IllegalStateException) { }
        assertFalse(db.exists()); assertFalse(docs.exists())
    }
    @Test fun startupRecoversCrashAfterNewDbInstalled() {
        val (db, docs, sd, _) = fixture()
        File(db.path + ".restore-pending").writeText("true,true")
        db.renameTo(File(db.path + ".pre-restore")); docs.renameTo(File(docs.path + ".pre-restore")); sd.renameTo(db)
        RestoreSwap.recover(db, docs)
        assertEquals("old database", db.readText()); assertTrue(File(docs, "old.enc").exists())
        RestoreSwap.recover(db, docs) // idempotent
    }
}
