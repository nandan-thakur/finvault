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
 * Runs the real MIGRATION_12_13 SQL over an empty v12 fixture on a real
 * SQLite database (Robolectric) and round-trips a bank_accounts row.
 * Proves the new table is created with every column the entity maps, and
 * that a full read/write cycle through the migrated schema works.
 *
 * As with MigrationV11FixtureTest, this exercises the migration SQL
 * directly; Room's own schema validation runs on first open after the
 * update installs on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BankAccountMigrationTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val dbName = "bank_migration_fixture.db"

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun v12Database_gainsBankAccountsTable_withAllEntityColumns() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        // Nothing needed: MIGRATION_12_13 only ADDS a table,
                        // so an empty v12 database is a valid fixture.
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
            assertEquals(12, db.version)

            // Run the real migration object against the v12 fixture.
            FinManDatabase.MIGRATION_12_13.migrate(db)

            // The table exists with every column BankAccountEntry maps.
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`bank_accounts`)").use { c ->
                while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            }
            val expected = setOf(
                "id", "label", "bankName", "accountNumber", "ifsc", "branch",
                "accountType", "holderName", "ibUserId", "ibPassword",
                "passwordUpdatedAt", "notes", "createdAt", "updatedAt",
            )
            assertEquals(expected, cols)

            // Round-trip a fully populated row.
            db.execSQL(
                """INSERT INTO `bank_accounts`
                    (label, bankName, accountNumber, ifsc, branch, accountType, holderName,
                     ibUserId, ibPassword, passwordUpdatedAt, notes, createdAt, updatedAt)
                    VALUES
                    ('HDFC Savings', 'HDFC Bank', '50100234567890', 'HDFC0001234', 'Ranchi Main',
                     'Savings', 'NANDAN THAKUR', 'nandan123', 's3cret!', 1700000000000, 'salary a/c', 1600000000000, 1600000000000)""",
            )
            db.query("SELECT * FROM `bank_accounts`").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                fun col(name: String) = c.getColumnIndexOrThrow(name)
                assertEquals("HDFC Savings", c.getString(col("label")))
                assertEquals("HDFC Bank", c.getString(col("bankName")))
                assertEquals("50100234567890", c.getString(col("accountNumber")))
                assertEquals("HDFC0001234", c.getString(col("ifsc")))
                assertEquals("Ranchi Main", c.getString(col("branch")))
                assertEquals("Savings", c.getString(col("accountType")))
                assertEquals("NANDAN THAKUR", c.getString(col("holderName")))
                assertEquals("nandan123", c.getString(col("ibUserId")))
                assertEquals("s3cret!", c.getString(col("ibPassword")))
                assertEquals(1700000000000L, c.getLong(col("passwordUpdatedAt")))
                assertEquals("salary a/c", c.getString(col("notes")))
                assertEquals(1600000000000L, c.getLong(col("createdAt")))
                assertEquals(1600000000000L, c.getLong(col("updatedAt")))
            }

            // Optional columns default to empty strings, matching the entity defaults.
            db.execSQL(
                """INSERT INTO `bank_accounts` (label, bankName, accountNumber, passwordUpdatedAt, createdAt, updatedAt)
                    VALUES ('Bare', 'SBI', '123456789', 1700000000000, 1600000000000, 1600000000000)""",
            )
            db.query("SELECT ifsc, branch, accountType, holderName, ibUserId, ibPassword, notes FROM `bank_accounts` WHERE label = 'Bare'").use { c ->
                c.moveToFirst()
                for (i in 0 until c.columnCount) {
                    assertEquals("", c.getString(i))
                }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun migration_isIdempotent_viaIfNotExists() {
        // Running the migration twice must not fail (CREATE TABLE IF NOT EXISTS),
        // which protects partial-upgrade recovery paths.
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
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
            FinManDatabase.MIGRATION_12_13.migrate(db)
            FinManDatabase.MIGRATION_12_13.migrate(db)
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`bank_accounts`)").use { c ->
                while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            }
            assertTrue(cols.contains("accountNumber"))
        } finally {
            db.close()
        }
    }
}
