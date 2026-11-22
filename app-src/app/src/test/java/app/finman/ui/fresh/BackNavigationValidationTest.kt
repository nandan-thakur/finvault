package app.finman.ui.fresh

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.*
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

/**
 * System Back (hardware button / swipe gesture) must mirror the in-app
 * arrows inside the Vault tab: from any of the five category lists it
 * returns to the vault landing, not to the app Home tab, and an open
 * search closes before the category list backs out. Regresses the bug
 * where the tab NavHost popped the Vault destination straight to Home.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class BackNavigationValidationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    init {
        shadowOf(ctx.packageManager).addActivityIfNotPresent(
            ComponentName(ctx.packageName, ComponentActivity::class.java.name),
        )
    }
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var db: FinManDatabase
    private var mounted by mutableStateOf(true)
    private var requestedTab by mutableStateOf<String?>(null)
    private var requestedSection by mutableStateOf<Int?>(null)

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ctx, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db)
        db.vaultDao().insertCard(
            CardEntry(label = "Sample card", holderName = "TEST USER", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123"),
        )
        Unit
    }

    @After fun cleanup() {
        ui.runOnIdle { mounted = false }
        ui.waitForIdle()
        FinManDatabase.overrideForTesting(null)
        db.close()
    }

    @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    private fun shell() {
        ui.setContent {
            FinManTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    if (mounted) {
                        androidx.compose.animation.SharedTransitionLayout {
                            val shared = this
                            androidx.compose.animation.AnimatedVisibility(visible = true) {
                                app.finman.ui.home.HomeScreen(
                                    sharedTransitionScope = shared,
                                    animatedVisibilityScope = this,
                                    requestedTab = requestedTab,
                                    onRequestedTabConsumed = { requestedTab = null },
                                    requestedVaultSection = requestedSection,
                                    onRequestedVaultSectionConsumed = { requestedSection = null },
                                    onOpenCard = {}, onAddCard = {},
                                    onOpenPassword = {}, onAddPassword = {},
                                    onOpenId = {}, onAddId = {},
                                    onOpenNote = {}, onAddNote = {},
                                    onOpenBank = {}, onAddBank = {},
                                    onScanCard = {}, onLock = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        ui.waitForIdle()
    }

    private fun capture(name: String) {
        if (System.getProperty("roborazzi.test.record") != "true") return
        ui.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/backnav_$name.png")
    }

    private fun clickVault() = ui.onAllNodesWithText("Vault", useUnmergedTree = true).onLast().performClick()

    private fun systemBack() {
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }

    private fun assertVaultLanding() {
        ui.onNodeWithText("encrypted on this phone only", substring = true).assertExists()
        ui.onNodeWithText("Search everything…").assertExists()
        // Not the app Home tab.
        ui.onNodeWithText("Search your vault…").assertDoesNotExist()
    }

    @Test fun widgetSettingsIsReachableAndBackReturnsToSettings() {
        shell()
        ui.runOnIdle { requestedTab = app.finman.ui.home.HomeRoutes.SETTINGS }
        ui.onNodeWithText("Home-screen widgets").performScrollTo().performClick()
        ui.onNodeWithText("No widgets added yet").assertIsDisplayed()
        systemBack()
        ui.onNodeWithText("Security").assertExists()
    }

    @Test fun warmShortcutSwitchesFromCardsToDocuments() {
        shell()
        ui.runOnIdle { requestedTab = app.finman.ui.home.HomeRoutes.VAULT; requestedSection = 0 }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Sample card").fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { requestedTab = app.finman.ui.home.HomeRoutes.VAULT; requestedSection = 3 }
        ui.waitUntil(5000) { ui.onAllNodesWithText("No documents yet").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("No documents yet").assertIsDisplayed()
    }

    @Test fun systemBackFromEveryCategoryListReturnsToVaultLanding() {
        shell()
        val categories = listOf(
            "Cards" to "Search cards…",
            "Logins" to "Search logins…",
            "IDs" to "Search ids…",
            "Documents" to "Search documents…",
            "Notes" to "Search notes…",
        )
        for ((title, searchHint) in categories) {
            clickVault()
            ui.onNodeWithText(title).performClick()
            ui.onNodeWithText(searchHint).assertExists()
            if (title == "Cards") capture("cards_before_back")
            systemBack()
            assertVaultLanding()
            if (title == "Cards") capture("landing_after_system_back")
        }
    }

    @Test fun systemBackFromSearchClosesSearchBeforeBackingOut() {
        shell()
        clickVault()
        ui.onNodeWithText("Search everything…").performClick()
        ui.onNode(hasSetTextAction()).assertExists()
        systemBack()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        assertVaultLanding()
    }

    @Test fun inAppArrowAndTabReselectStillReturnToLanding() {
        shell()
        clickVault()
        ui.onNodeWithText("Cards").performClick()
        ui.onNodeWithText("Search cards…").assertExists()
        // In-app arrow unchanged.
        ui.onNodeWithContentDescription("Back").performClick()
        assertVaultLanding()
        // Re-tapping the active Vault tab still resets a category to the root.
        ui.onNodeWithText("Cards").performClick()
        ui.onNodeWithText("Search cards…").assertExists()
        clickVault()
        assertVaultLanding()
    }
}
