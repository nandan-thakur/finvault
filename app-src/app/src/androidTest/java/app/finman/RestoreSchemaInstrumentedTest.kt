package app.finman

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.backup.SqlCipherRekeyer
import app.finman.data.FinManDatabase
import app.finman.security.CryptoManager
import java.io.File
import net.sqlcipher.database.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestoreSchemaInstrumentedTest {
    @Test fun futureSchemaRejectedWithoutTouchingLiveVault() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val live = FinManDatabase.get(context)
        live.openHelper.writableDatabase
        val original = context.getDatabasePath("finman.db")
        val probe = File(context.cacheDir, "future-schema.db")
        probe.delete()
        SQLiteDatabase.openDatabase(probe.path, CryptoManager.getDbPassphrase(context), null, SQLiteDatabase.CREATE_IF_NECESSARY, null, null).use { db ->
            db.execSQL("CREATE TABLE future_data (id INTEGER PRIMARY KEY)")
            db.version = 999
        }
        try { FinManDatabase.validateRestore(context, probe); fail("newer schema must be rejected") }
        catch (_: IllegalStateException) { }
        assertTrue(original.exists())
        live.openHelper.writableDatabase.query("PRAGMA user_version").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(14, cursor.getInt(0))
        }
        probe.delete()
    }
    @Test fun legacySameInstallationCandidateIsValidatedBeforeSwap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val live = FinManDatabase.get(context)
        live.openHelper.writableDatabase.query("PRAGMA user_version").use { assertTrue(it.moveToFirst()) }
        FinManDatabase.close()
        val bytes = context.getDatabasePath("finman.db").readBytes()
        app.finman.backup.BackupFiles.restoreDbFromPlainBytes(context, bytes)
        FinManDatabase.get(context).openHelper.writableDatabase.query("PRAGMA user_version").use {
            assertTrue(it.moveToFirst()); assertEquals(14, it.getInt(0))
        }
    }

}
