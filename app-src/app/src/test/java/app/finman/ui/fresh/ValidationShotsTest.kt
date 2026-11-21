package app.finman.ui.fresh

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.ui.settings.CsvExportSection
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * LOCAL-ONLY validation captures for the 21 Nov feature block (bank item,
 * CSV export). Never committed: the strict CI gate pins exactly 21 fresh_*
 * PNGs and 78 cases, and this class would change both. Produces validation_*
 * PNGs in app/build/outputs/roborazzi/ for human pixel review.
 * All rows are synthetic: fictional banks/people, sequential fake numbers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ValidationShotsTest {

    init {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context
        get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    private lateinit var db: FinManDatabase
    private var bankId: Long = -1L

    @Before
    fun seedVault() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        FinManDatabase.overrideForTesting(db)
        val dao = db.vaultDao()
        dao.insertPassword(
            PasswordEntry(title = "Gmail", username = "me@example.com", password = "synthetic-1"),
        )
        dao.insertNote(
            SecureNoteEntry(title = "Journal", body = "synthetic note body"),
        )
        dao.insertCard(
            CardEntry(
                label = "HDFC Regalia", holderName = "ARJUN MEHTA",
                number = "4111111111111111", expiryMonth = 7, expiryYear = 2029,
                cvv = "123", bank = "HDFC", network = "Visa", cardType = "Credit",
            ),
        )
        dao.insertId(
            IdEntry(label = "Passport", idType = "Passport", idNumber = "A1234567"),
        )
        bankId = dao.insertBankAccount(
            BankAccountEntry(
                label = "HDFC Savings", bankName = "HDFC Bank",
                accountNumber = "50100234567890", ifsc = "HDFC0001234",
                branch = "Ranchi Main", accountType = "Savings",
                holderName = "Arjun Mehta", ibUserId = "arjun123",
                ibPassword = "synthetic-bank-pw", passwordUpdatedAt = 1700000000000,
            ),
        )
        Unit
    }

    @After
    fun tearDown() {
        FinManDatabase.overrideForTesting(null)
        db.close()
    }

    private fun capture(name: String) {
        val path = "build/outputs/roborazzi/$name.png"
        composeTestRule.onRoot().captureRoboImage(path)
        assertTrue("not recorded: $path", File(path).isFile)
    }

    private fun shell(content: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(
            "record mode OFF",
            System.getProperty("roborazzi.test.record") == "true",
        )
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    content()
                }
            }
        }
    }

    @Test
    fun bank_add_form_default_date() {
        shell { BankEditScreenFresh(bankId = null, onDone = {}, onBack = {}) }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Password last updated", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        run {
            val fields = composeTestRule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())
            fields[fields.fetchSemanticsNodes().size - 1].performScrollTo()
        }
        composeTestRule.waitForIdle()
        capture("validation_bank_add_date")
    }

    @Test
    fun bank_edit_form_existing_date() {
        shell { BankEditScreenFresh(bankId = bankId, onDone = {}, onBack = {}) }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Password last updated", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        run {
            val fields = composeTestRule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())
            fields[fields.fetchSemanticsNodes().size - 1].performScrollTo()
        }
        composeTestRule.waitForIdle()
        capture("validation_bank_edit_date")
    }

    @Test
    fun bank_detail_masked() {
        shell {
            BankDetailScreenFresh(
                bankId = bankId, onBack = {}, onEdit = {},
                currentTab = FreshTab.VAULT, onSelectTab = {},
            )
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("HDFC Savings", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture("validation_bank_detail")
    }

    @Test
    fun csv_target_list() {
        shell { CsvExportSection() }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Export for Bitwarden", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture("validation_csv_targets")
    }

    @Test
    fun csv_caveat_dialog() {
        shell { CsvExportSection() }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Export for Bitwarden", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Export for Bitwarden").performClick()
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("I understand, choose location", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // The AlertDialog renders in its own window; capture the dialog node itself.
        val path = "build/outputs/roborazzi/validation_csv_caveat.png"
        composeTestRule.onNodeWithText("I understand, choose location", useUnmergedTree = true)
            .captureRoboImage(path)
        assertTrue("not recorded: $path", File(path).isFile)
    }
}
