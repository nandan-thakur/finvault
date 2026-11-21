package app.finman.widget

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import app.finman.MainActivity
import app.finman.data.FinManDatabase
import app.finman.security.PinManager
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real Activity lifecycle and real PIN path on a throwaway test installation. */
@RunWith(AndroidJUnit4::class)
class WidgetRoutingInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    @Before fun setup() {
        FinManDatabase.close()
        context.getDatabasePath("finman.db").delete()
        PinManager.setPin(context, "1234")
    }
    @After fun clear() { scenario?.close(); FinManDatabase.close(); PinManager.clearPin(context) }
    private fun intent(action: QuickAction) = Intent(context, MainActivity::class.java).apply {
        putExtra(WidgetActions.EXTRA_ACTION, action.name)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    private fun unlock() {
        listOf("1", "2", "3", "4").forEach { compose.onNodeWithText(it, useUnmergedTree = true).performClick() }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Enter your PIN").fetchSemanticsNodes().isEmpty() }
    }
    @Test fun coldLockedCardsUnlockThenWarmDocuments() {
        scenario = ActivityScenario.launch(intent(QuickAction.CARDS))
        compose.onNodeWithText("Enter your PIN").assertIsDisplayed()
        compose.onNodeWithText("No cards yet").assertDoesNotExist()
        unlock()
        compose.onNodeWithText("No cards yet").assertIsDisplayed()
        scenario!!.onActivity { it.startActivity(intent(QuickAction.DOCUMENTS)) }
        compose.onNodeWithText("No documents yet").assertIsDisplayed()
    }
    @Test fun coldLockedAddNoteOpensCreationAfterPinUnlock() {
        scenario = ActivityScenario.launch(intent(QuickAction.ADD_NOTE))
        compose.onNodeWithText("Enter your PIN").assertIsDisplayed()
        compose.onNodeWithText("Add note").assertDoesNotExist()
        unlock()
        compose.onNodeWithText("Add note").assertIsDisplayed()
    }
}
