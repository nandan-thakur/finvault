package app.finman.ui.home

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.ui.cards.CardDetailContent
import app.finman.ui.cards.CardFormContent
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.VaultDetailScaffold
import app.finman.ui.docs.DocumentsTabContent
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Full-viewport JVM screenshots of the production card detail screen, the
 * production Add-card form and the production Documents tab. Each shot
 * renders the real production composables (VaultDetailScaffold +
 * CardDetailContent, EditFormScaffold + CardFormContent, DocumentsTabContent)
 * with synthetic data; the only fabricated parts are empty click callbacks.
 * All content is fictional. Record with:
 *   ./gradlew :app:recordRoborazziDebug
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class FormAndDetailScreenshotTest {

    init {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private val base = 1_795_075_200_000L // 2026-11-19T09:00:00+05:30

    private val card = CardEntry(
        id = 1, label = "HDFC Regalia", holderName = "Priya Sharma Venkataraman",
        number = "4111111111111111", expiryMonth = 8, expiryYear = 2029,
        cvv = "123", pin = "4321",
        notes = "Family card shared with Amma; lounge access 12/year, international markup 2% + GST on foreign spends",
        createdAt = base - 90L * 86_400_000, updatedAt = base - 2 * 86_400_000,
    )

    private val docs = listOf(
        DocumentEntry(
            id = 1, name = "Lease agreement renewed final signed copy",
            category = "Housing", mimeType = "application/pdf",
            sizeBytes = 2_516_582, storedName = "fictional-lease.enc",
            ownerType = null, ownerId = null, createdAt = base - 86_400_000,
        ),
        DocumentEntry(
            id = 2, name = "Vaccination record Aarav",
            category = "Medical", mimeType = "image/jpeg",
            sizeBytes = 812_043, storedName = "fictional-vax.enc",
            ownerType = null, ownerId = null, createdAt = base - 2 * 86_400_000,
        ),
    )

    // ---- Card detail (production VaultDetailScaffold + CardDetailContent) -

    @Test
    fun detailCard_light() = detailCard(dark = false)

    @Test
    fun detailCard_dark() = detailCard(dark = true)

    private fun detailCard(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                VaultDetailScaffold(
                    title = card.label,
                    onBack = {},
                    onEdit = {},
                    onDeleteConfirmed = {},
                    deleteTitle = "Delete card?",
                    deleteMessage = "This deletes the card from your vault.",
                    snackbarHostState = remember { SnackbarHostState() },
                    onShare = {},
                ) {
                    // attachments = null: AttachmentSection reads the database;
                    // the document row pattern is covered by the docs shots.
                    CardDetailContent(card = card, onCopied = {}, attachments = null)
                }
            }
        }
        composeTestRule.captureVerified("detail_card_${if (dark) "dark" else "light"}")
    }

    // ---- Add card (production EditFormScaffold + full CardFormContent) ---

    @Test
    fun formCard_light() = formCard(dark = false)

    @Test
    fun formCard_dark() = formCard(dark = true)

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h700dp")
    fun formCard_smallViewport_light() = formCardShot("form_card_small_light", dark = false)

    @Test
    fun formCard_largeFont_light() {
        // 1.3x font scale: verifies the sticky Save/Cancel footer never
        // covers fields (the form area scrolls above it).
        RuntimeEnvironment.setFontScale(1.3f)
        try {
            formCardShot("form_card_fontscale_light", dark = false)
        } finally {
            RuntimeEnvironment.setFontScale(1.0f)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h700dp")
    fun formCard_smallViewport_scrolledToEnd_light() {
        // Scroll-to-end evidence at 320dp: after a failed Save with a short
        // number, scroll to the production validation error line (the LAST
        // node in the scrollable column, below the Notes field). The shot
        // must show the error line and the sticky Save/Cancel footer
        // together: the whole form scrolls and the footer never covers it.
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditFormScaffold(
                        title = "Add card",
                        dirty = true,
                        onBackRequest = {},
                        onSave = {},
                        saveLabel = "Save card",
                    ) {
                        CardFormContent(
                            isNew = true,
                            onScanClick = {},
                            onNfcClick = {},
                            label = "",
                            onLabelChange = {},
                            holderName = "",
                            onHolderNameChange = {},
                            number = "41111",
                            onNumberChange = {},
                            expiry = "",
                            onExpiryChange = {},
                            cvv = "",
                            onCvvChange = {},
                            pin = "",
                            onPinChange = {},
                            notes = "",
                            onNotesChange = {},
                            // The exact string CardEditScreen's save
                            // validation produces for a short number.
                            error = "Enter the full card number (13\u201319 digits)",
                        )
                    }
                }
            }
        }
        composeTestRule.onNodeWithText("Enter the full card number (13\u201319 digits)").performScrollTo()
        composeTestRule.captureVerified("form_card_small_scrolled_light")
    }

    private fun formCard(dark: Boolean) = formCardShot("form_card_${if (dark) "dark" else "light"}", dark)

    private fun formCardShot(name: String, dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                // EditFormScaffold is a bare Column; MainActivity paints the
                // theme background at the root, so the test does the same.
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditFormScaffold(
                        title = "Add card",
                        dirty = false,
                        onBackRequest = {},
                        onSave = {},
                        saveLabel = "Save card",
                    ) {
                        CardFormContent(
                            isNew = true,
                            onScanClick = {},
                            onNfcClick = {},
                            label = "HDFC Regalia Family Long Nickname",
                            onLabelChange = {},
                            holderName = "Priya Sharma Venkataraman",
                            onHolderNameChange = {},
                            number = "4111111111111111",
                            onNumberChange = {},
                            expiry = "08/29",
                            onExpiryChange = {},
                            cvv = "123",
                            onCvvChange = {},
                            pin = "",
                            onPinChange = {},
                            notes = "",
                            onNotesChange = {},
                            error = null,
                        )
                    }
                }
            }
        }
        composeTestRule.captureVerified(name)
    }

    // ---- Documents tab (production DocumentsTabContent in the Vault shell) -

    @Test
    fun documents_light() = documents(dark = false)

    @Test
    fun documents_dark() = documents(dark = true)

    @Composable
    private fun DocsScaffold(content: @Composable (PaddingValues) -> Unit) {
        Scaffold(
            topBar = { HomeTopBar(onLock = {}) },
            bottomBar = { HomeBottomBar(currentRoute = HomeRoutes.VAULT, onSelect = {}) },
            floatingActionButton = {
                HomeFab(
                    currentRoute = HomeRoutes.VAULT,
                    vaultAtLanding = false,
                    vaultSection = 3,
                    onShowAddChooser = {},
                    onAddCard = {}, onAddPassword = {}, onAddId = {}, onAddNote = {},
                )
            },
        ) { padding -> content(padding) }
    }

    private fun documents(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                DocsScaffold { padding ->
                    // Mirrors VaultTab's Docs branch: the Vault search bar is
                    // hidden for section 3; DocumentsTab brings its own.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp),
                    ) {
                        CategoryHeader(
                            title = "Docs",
                            count = 0,
                            onBack = {},
                            sharedTransitionScope = null,
                            animatedVisibilityScope = null,
                            section = 3,
                        )
                        DocumentsTabContent(
                            docs = docs,
                            onOpen = {}, onShare = {}, onSaveToFile = {},
                            onRename = {}, onDelete = {},
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        composeTestRule.captureVerified("documents_${if (dark) "dark" else "light"}")
    }

    @Test
    fun documentsEmpty_light() {
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                DocsScaffold { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp),
                    ) {
                        CategoryHeader(
                            title = "Docs",
                            count = 0,
                            onBack = {},
                            sharedTransitionScope = null,
                            animatedVisibilityScope = null,
                            section = 3,
                        )
                        DocumentsTabContent(
                            docs = emptyList(),
                            onOpen = {}, onShare = {}, onSaveToFile = {},
                            onRename = {}, onDelete = {},
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        composeTestRule.captureVerified("documents_empty_light")
    }

    /**
     * Records and then PROVES the PNG exists: if Roborazzi is not in
     * record mode, captureRoboImage is a documented no-op, which used to
     * pass silently and leave CI with an empty artifact. The existence
     * check turns a no-op into a named test failure.
     */
    private fun androidx.compose.ui.test.junit4.ComposeTestRule.captureVerified(name: String) {
        // Record mode must have been set explicitly on this JVM
        // (-Pfinvault.recordScreenshots=true, or the recordRoborazzi*
        // task which sets the same property); otherwise captureRoboImage
        // is a silent no-op.
        // Outside record mode the shot tests SKIP (not fail): plain unit
        // runs stay green and real unit tests are isolated from the
        // screenshot suite. The existence assert below still turns a
        // silent record-mode no-op into a named failure.
        assumeTrue(
            "Roborazzi record mode is OFF; screenshot test skipped",
            System.getProperty("roborazzi.test.record") == "true",
        )
        val path = "build/outputs/roborazzi/$name.png"
        onRoot().captureRoboImage(path)
        assertTrue(
            "screenshot was not recorded: ${File(path).absolutePath} (cwd=${System.getProperty("user.dir")})",
            File(path).isFile,
        )
    }
}
