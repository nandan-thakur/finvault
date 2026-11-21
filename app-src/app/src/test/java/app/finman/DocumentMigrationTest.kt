package app.finman

import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import app.finman.data.FinManDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Runs the real MIGRATION_13_14 SQL over a v13-shaped `documents` fixture on
 * a real SQLite database (Robolectric) and reads the rows back. Proves:
 *  - `personName` is added with the empty-string default (unassigned),
 *  - the pre-v14 labels "ID Proof" / "Card Scan" / "Statement" normalise
 *    onto the v14 vocabulary ("ID" / "Cards" / "Bank statement"),
 *  - every other category label and every other column survives untouched.
 *
 * As with BankAccountMigrationTest, this exercises the migration SQL
 * directly; Room's own schema validation runs on first open on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentMigrationTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val dbName = "document_migration_fixture.db"

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun v13Documents_gainPersonName_andCategoriesNormalise() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        // v13-shape documents table (pre-personName).
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `documents` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `name` TEXT NOT NULL,
                                `category` TEXT NOT NULL,
                                `mimeType` TEXT NOT NULL,
                                `sizeBytes` INTEGER NOT NULL,
                                `storedName` TEXT NOT NULL,
                                `ownerType` TEXT,
                                `ownerId` INTEGER,
                                `createdAt` INTEGER NOT NULL)""".trimIndent(),
                        )
                        fun seed(id: Long, category: String) {
                            db.execSQL(
                                "INSERT INTO `documents` " +
                                    "(`id`, `name`, `category`, `mimeType`, `sizeBytes`, `storedName`, `ownerType`, `ownerId`, `createdAt`) " +
                                    "VALUES (?, ?, ?, 'application/pdf', 100, ?, NULL, NULL, 1700000000000)",
                                arrayOf(id, "doc$id.pdf", category, "blob-$id"),
                            )
                        }
                        seed(1, "ID Proof")
                        seed(2, "Card Scan")
                        seed(3, "Statement")
                        seed(4, "Legal") // unknown label: must survive verbatim
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )

        val db = helper.writableDatabase
        try {
            assertEquals(13, db.version)

            // Run the real migration object against the v13 fixture.
            FinManDatabase.MIGRATION_13_14.migrate(db)

            // personName column exists, defaults to unassigned.
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`documents`)").use { c ->
                while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            }
            assertTrue("personName" in cols)

            // Exact-match labels normalise; unknown labels and other columns survive.
            val rows = mutableMapOf<Long, Triple<String, String, String>>() // id -> (category, personName, storedName)
            db.query("SELECT `id`, `category`, `personName`, `storedName` FROM `documents` ORDER BY `id`").use { c ->
                while (c.moveToNext()) {
                    rows[c.getLong(0)] = Triple(c.getString(1), c.getString(2), c.getString(3))
                }
            }
            assertEquals(4, rows.size)
            assertEquals(Triple("ID", "", "blob-1"), rows[1])
            assertEquals(Triple("Cards", "", "blob-2"), rows[2])
            assertEquals(Triple("Bank statement", "", "blob-3"), rows[3])
            assertEquals(Triple("Legal", "", "blob-4"), rows[4])
        } finally {
            helper.close()
        }
    }
}
