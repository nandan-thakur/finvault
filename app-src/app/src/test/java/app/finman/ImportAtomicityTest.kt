package app.finman

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.export.GenericImportCommit
import app.finman.export.ImportPlan
import app.finman.import.PmImportDraft
import app.finman.import.commitPmImport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportAtomicityTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var db: FinManDatabase
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db)
    }
    @After fun cleanup() { FinManDatabase.close() }
    private fun login(title: String) = PasswordEntry(id = 42, title = title, username = "synthetic", password = "test-only")
    @Test fun passwordManagerMidBatchConstraintFailureRollsBackEarlierRows() = runBlocking {
        try { commitPmImport(context, PmImportDraft("synthetic", listOf(login("one"), login("two")), emptyList(), emptyList(), 0)); fail("must fail") }
        catch (_: android.database.SQLException) { }
        assertTrue(db.vaultDao().getAllPasswords().isEmpty())
    }
    @Test fun genericFailureInLaterCategoryRollsBackPreviousCategory() = runBlocking {
        try { GenericImportCommit.apply(context, ImportPlan(logins = listOf(login("one")), notes = listOf(
            SecureNoteEntry(id = 42, title = "one", body = "synthetic"), SecureNoteEntry(id = 42, title = "two", body = "synthetic")))); fail("must fail") }
        catch (_: android.database.SQLException) { }
        assertTrue(db.vaultDao().getAllPasswords().isEmpty()); assertTrue(db.vaultDao().getAllNotes().isEmpty())
    }
    @Test fun passwordManagerSkipsRepeatedRowsWithinOneBatch() = runBlocking {
        val row = login("same").copy(id = 0)
        val counts = commitPmImport(context, PmImportDraft("synthetic", listOf(row, row), emptyList(), emptyList(), 0))
        assertEquals(1, counts.first)
        assertEquals(1, db.vaultDao().getAllPasswords().size)
    }

}
