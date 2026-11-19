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
 * Runs the real MIGRATION_11_12 SQL over a v11-shaped `cards` fixture on a
 * real SQLite database (Robolectric) and reads the rows back. Proves the
 * additive upgrade keeps every pre-existing value and exposes the four new
 * columns as empty strings (the "unknown until edited" state).
 *
 * Note: this exercises the migration SQL and the data mapping directly. A
 * full Room open of a whole v11 vault file is not reproducible locally
 * (no exported schema JSONs); that path is Room's own validation on first
 * open after the update installs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationV11FixtureTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val dbName = "migration_fixture.db"

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun v11Cards_surviveMigration_withEmptyNewColumns() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(11) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        // v11-shape cards table (pre-owner/bank/cardType/network).
                        db.execSQL(
                            """CREATE TABLE `cards` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `label` TEXT NOT NULL,
                                `holderName` TEXT NOT NULL,
                                `number` TEXT NOT NULL,
                                `expiryMonth` INTEGER NOT NULL,
                                `expiryYear` INTEGER NOT NULL,
                                `cvv` TEXT NOT NULL,
                                `pin` TEXT NOT NULL,
                                `notes` TEXT NOT NULL,
                                `createdAt` INTEGER NOT NULL,
                                `updatedAt` INTEGER NOT NULL)""".trimIndent(),
                        )
                        db.execSQL(
                            """INSERT INTO `cards`
                                (label, holderName, number, expiryMonth, expiryYear, cvv, pin, notes, createdAt, updatedAt)
                                VALUES
                                ('HDFC Regalia', 'NANDAN THAKUR', '4111111111111111', 7, 2029, '123', '', 'flight card', 1000, 1001),
                                ('Pocket card', 'ME', '378282246310005', 1, 2030, '456', '', '', 1002, 1003)""",
                        )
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
            assertEquals(11, db.version)

            // Run the real migration object against the v11 fixture.
            FinManDatabase.MIGRATION_11_12.migrate(db)

            // New columns exist.
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`cards`)").use { c ->
                while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            }
            assertTrue("owner" in cols && "bank" in cols && "cardType" in cols && "network" in cols)

            // Every pre-existing value survives; new columns read empty.
            db.query(
                "SELECT label, holderName, number, expiryMonth, expiryYear, cvv, pin, notes, owner, bank, cardType, network FROM `cards` ORDER BY id",
            ).use { c ->
                assertEquals(2, c.count)
                c.moveToFirst()
                assertEquals("HDFC Regalia", c.getString(0))
                assertEquals("NANDAN THAKUR", c.getString(1))
                assertEquals("4111111111111111", c.getString(2))
                assertEquals(7, c.getInt(3))
                assertEquals(2029, c.getInt(4))
                assertEquals("123", c.getString(5))
                assertEquals("flight card", c.getString(7))
                assertEquals("", c.getString(8))
                assertEquals("", c.getString(9))
                assertEquals("", c.getString(10))
                assertEquals("", c.getString(11))
                c.moveToNext()
                assertEquals("Pocket card", c.getString(0))
                assertEquals("378282246310005", c.getString(2))
                assertEquals("", c.getString(8))
            }
        } finally {
            db.close()
        }
    }
}
