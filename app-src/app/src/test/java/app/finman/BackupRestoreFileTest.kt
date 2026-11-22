package app.finman

import app.finman.backup.BackupCrypto
import app.finman.backup.BackupFiles
import app.finman.backup.LegacyRestore
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * File-level backup/restore coverage (local JVM, Robolectric). The whole-file
 * backup encrypts the raw DB bytes with the backup passphrase, so the v11->v12
 * schema rides along automatically; restore must place the bytes back exactly
 * and clear stale WAL/SHM/journal sidecars. Synthetic bytes use the file-swap
 * seam with an explicit test validator. Native schema/key validation is covered
 * by RestoreSchemaInstrumentedTest; production never accepts these fake bytes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreFileTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun backupCrypto_roundTrip_and_wrongPassphraseRejected() {
        val plain = "synthetic vault bytes ₹ v12".toByteArray()
        val blob = BackupCrypto.encrypt(plain, "synthetic-passphrase-1")
        assertArrayEquals(plain, BackupCrypto.decrypt(blob, "synthetic-passphrase-1"))
        try {
            BackupCrypto.decrypt(blob, "synthetic-passphrase-2")
            fail("wrong passphrase must throw")
        } catch (_: Exception) {
            // expected: authentication tag mismatch
        }
    }

    @Test
    fun restore_replacesDbFile_clearsWalSidecars_keepsSafetyCopy() {
        val dbFile = context.getDatabasePath("finman.db")
        dbFile.parentFile!!.mkdirs()
        val original = "original-db-bytes".toByteArray()
        dbFile.writeBytes(original)
        val wal = context.getDatabasePath("finman.db-wal").apply { writeBytes("wal".toByteArray()) }
        val shm = context.getDatabasePath("finman.db-shm").apply { writeBytes("shm".toByteArray()) }
        val journal = context.getDatabasePath("finman.db-journal").apply { writeBytes("journal".toByteArray()) }

        val plain = "restored-db-bytes".toByteArray()
        LegacyRestore.install(dbFile, File(context.filesDir, "vault_docs"), plain, validate = { emptyList() }, beforeSwap = {})

        assertArrayEquals(plain, dbFile.readBytes())
        assertFalse(wal.exists())
        assertFalse(shm.exists())
        assertFalse(journal.exists())
        assertArrayEquals(original, context.getDatabasePath("finman.db.pre-restore").readBytes())
    }

    @Test
    fun export_then_restore_roundTrip_preservesExactBytes() {
        // Mirror of BackupFiles.exportTo's byte path without needing a SAF Uri:
        // encrypt the current DB file, mutate the file, restore, compare.
        val dbFile = context.getDatabasePath("finman.db")
        dbFile.parentFile!!.mkdirs()
        val snapshot = "v12-db-with-card-owner-columns".toByteArray()
        dbFile.writeBytes(snapshot)

        val blob = BackupCrypto.encrypt(dbFile.readBytes(), "round-trip-passphrase")
        dbFile.writeBytes("mutated".toByteArray())

        LegacyRestore.install(dbFile, File(context.filesDir, "vault_docs"), BackupCrypto.decrypt(blob, "round-trip-passphrase"),
            validate = { emptyList() }, beforeSwap = {})
        assertEquals(snapshot.toList(), dbFile.readBytes().toList())
        assertTrue(context.getDatabasePath("finman.db.pre-restore").exists())
    }
}
