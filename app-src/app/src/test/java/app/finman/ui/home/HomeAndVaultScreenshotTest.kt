package app.finman.ui.home

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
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
 * Full-viewport JVM screenshots of the production Home and Vault surfaces.
 * Every shot assembles the REAL production composables — HomeScreen's
 * scaffold pieces (HomeTopBar / HomeBottomBar / HomeFab) plus the stateless
 * production content (HomeTabContent, VaultLandingContent, CategoryHeader,
 * ThinSearchBar, CardList) — with synthetic data instead of the encrypted
 * database. Nothing here is a re-layout: the arrangement mirrors VaultTab's
 * branches one for one. All content is fictional: made-up banks, made-up
 * people, sequential fake numbers. Lists are sized like a real used vault
 * (27 cards) so density and scrolling proportions are honest.
 * Record with:
 *   ./gradlew :app:recordRoborazziDebug
 * PNGs land in app/build/outputs/roborazzi/.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class HomeAndVaultScreenshotTest {

    init {
        // Same release-variant host-activity registration as
        // SettingsScreenshotTest: never via the shipped manifest.
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    // ---- Synthetic vault data (fictional banks, people, documents) -------

    private val base = 1_795_075_200_000L // 2026-11-19T09:00:00+05:30

    private val fakeBanks = listOf(
        "Aurora Bank", "Crestline", "Northgate", "Bluepine", "Meridian",
        "Solstice", "Riverstone", "Lakeshore", "Copperfield",
    )

    private val fakeHolders = listOf(
        "Priya Sharma", "Rohan Verma", "Ananya Iyer", "Kabir Mehta",
    )

    /** 27 fictional cards so the list viewport is realistically long. */
    private val cards: List<CardEntry> = (1..27).map { i ->
        val bank = fakeBanks[i % fakeBanks.size]
        val holder = fakeHolders[i % fakeHolders.size]
        // i == 9 is the clipping case: deliberately long label + holder,
        // sorted into the first viewport (A) so the shot proves ellipsis.
        CardEntry(
            id = i.toLong(),
            label = if (i == 9) "Aurora Bank International Premium Travel Rewards"
            else "$bank ${listOf("Platinum", "Everyday", "Rewards", "Travel")[i % 4]}",
            holderName = if (i == 9) "Priya Sharma Venkataraman" else holder,
            number = "41111111%08d".format(1000_0000 + i),
            expiryMonth = (i % 12) + 1,
            expiryYear = 2026 + (i % 5),
            cvv = "%03d".format(100 + i),
            createdAt = base - i * 86_400_000L,
        )
    }

    private val logins = listOf(
        PasswordEntry(
            id = 2, title = "Example Mail", username = "priya.sharma@example.in",
            password = "example-pass-123", createdAt = base - 4 * 86_400_000,
        ),
        PasswordEntry(
            id = 5, title = "Banking Portal", username = "priya.s",
            password = "example-pass-123", createdAt = base - 5 * 86_400_000,
        ),
    )

    private val ids = listOf(
        IdEntry(
            id = 1, idType = "Aadhaar", label = "Priya — Aadhaar",
            idNumber = "000000000000", createdAt = base - 6 * 86_400_000,
        ),
    )

    private val notes = listOf(
        SecureNoteEntry(
            id = 1, title = "Insurance renewal checklist",
            body = "Renew before March.\nCompare two quotes.",
            createdAt = base - 7 * 86_400_000,
        ),
    )

    private val docs = listOf(
        DocumentEntry(
            id = 3, name = "Lease agreement", category = "Housing",
            mimeType = "application/pdf", sizeBytes = 2_516_582,
            storedName = "fictional-lease.enc", ownerType = null, ownerId = null,
            createdAt = base - 8 * 86_400_000,
        ),
    )

    private val categories = listOf(
        VaultCategory("Credit Cards", Icons.Filled.CreditCard, 27),
        VaultCategory("Logins", Icons.Filled.Key, 2),
        VaultCategory("IDs", Icons.Filled.Badge, 1),
        VaultCategory("Docs", Icons.Filled.Description, 1),
        VaultCategory("Notes", Icons.Filled.NoteAlt, 1),
    )

    /** The production HomeScreen scaffold, assembled from its extracted parts. */
    @Composable
    private fun HomeScaffold(
        route: String,
        vaultAtLanding: Boolean,
        vaultSection: Int,
        content: @Composable (PaddingValues) -> Unit,
    ) {
        Scaffold(
            // Mirrors HomeScreen: the brand bar hides while a Vault
            // category is open; the section header carries lock there.
            topBar = {
                if (!(route == HomeRoutes.VAULT && !vaultAtLanding)) {
                    HomeTopBar(onLock = {})
                }
            },
            bottomBar = { HomeBottomBar(currentRoute = route, onSelect = {}) },
            floatingActionButton = {
                HomeFab(
                    currentRoute = route,
                    vaultAtLanding = vaultAtLanding,
                    vaultSection = vaultSection,
                    onShowAddChooser = {},
                    onAddCard = {}, onAddPassword = {}, onAddId = {}, onAddNote = {},
                )
            },
        ) { padding -> content(padding) }
    }

    // ---- Home tab (full screen) ------------------------------------------

    @Test
    fun homeFull_light() = homeFull(dark = false)

    @Test
    fun homeFull_dark() = homeFull(dark = true)

    @Test
    fun homeFullNoPinned_light() = homeFull(dark = false, pinned = false)

    private fun homeFull(dark: Boolean, pinned: Boolean = true) {
        if (pinned) {
            // Coherent with the vault_cards fixture (card id 1 starred) and
            // the pinned-login regression: Home shows both.
            val context = ApplicationProvider.getApplicationContext<android.app.Application>()
            VaultUiPrefs.toggleFavourite(context, "CARD", 1)
            VaultUiPrefs.toggleFavourite(context, "LOGIN", logins.first().id)
        }
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                HomeScaffold(route = HomeRoutes.HOME, vaultAtLanding = true, vaultSection = 0) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        HomeTabContent(
                            cardsOrNull = cards,
                            passwordsOrNull = logins,
                            idsOrNull = ids,
                            notesOrNull = notes,
                            docsOrNull = docs,
                            onAddCard = {}, onAddPassword = {}, onAddId = {},
                            onAddDoc = {}, onAddNote = {},
                            onOpenSettings = {},
                            onOpenVaultSection = {},
                            onOpenCard = {}, onOpenPassword = {}, onOpenId = {},
                            onOpenNote = {}, onOpenDoc = {},
                        )
                    }
                }
            }
        }
        composeTestRule.captureVerified(
            "home_full_${if (dark) "dark" else "light"}" + if (pinned) "" else "_nopinned",
        )
    }

    // ---- Vault tab: Categories landing (full screen, with FAB) ------------

    @Test
    fun vaultLanding_light() = vaultLanding(dark = false)

    @Test
    fun vaultLanding_dark() = vaultLanding(dark = true)

    private fun vaultLanding(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                HomeScaffold(route = HomeRoutes.VAULT, vaultAtLanding = true, vaultSection = 0) { padding ->
                    // Mirrors VaultTab's landing branch: the outer Column with
                    // horizontal padding, the search bar (hidden only for
                    // Docs), then the landing content.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp),
                    ) {
                        ThinSearchBar(query = "", onQueryChange = {}, onSearchSubmit = {})
                        VaultLandingContent(categories = categories, onOpenCategory = {})
                    }
                }
            }
        }
        composeTestRule.captureVerified("vault_landing_${if (dark) "dark" else "light"}")
    }

    // ---- Vault tab: Cards list open (full screen, with FAB + filter) -----

    @Test
    fun vaultCards_light() = vaultCards(dark = false)

    @Test
    fun vaultCards_dark() = vaultCards(dark = true)

    @Test
    fun vaultCards_fontscale_light() {
        // Real large-font evidence: holder truncates, last4 and expiry
        // keep their fixed slots at 1.3x system font scale.
        RuntimeEnvironment.setFontScale(1.3f)
        try {
            vaultCards(dark = false, name = "vault_cards_fontscale_light")
        } finally {
            RuntimeEnvironment.setFontScale(1.0f)
        }
    }

    private fun vaultCards(dark: Boolean, name: String = "vault_cards_${if (dark) "dark" else "light"}") {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                HomeScaffold(route = HomeRoutes.VAULT, vaultAtLanding = false, vaultSection = 0) { padding ->
                    // Mirrors VaultTab's open-section branch: the merged
                    // header (back + title + count + filter + sort), search
                    // bar, then the list.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp),
                    ) {
                        CategoryHeader(
                            title = "Credit Cards",
                            count = cards.size,
                            onBack = {},
                            sharedTransitionScope = null,
                            animatedVisibilityScope = null,
                            section = 0,
                            showFilter = true,
                            activeFilterCount = 0,
                            onShowFilterSheet = {},
                            sort = CardSort.AZ,
                            onSortChange = {},
                            onLock = {},
                        )
                        ThinSearchBar(query = "", onQueryChange = {}, onSearchSubmit = {})
                        Box(modifier = Modifier.weight(1f)) {
                            CardList(
                                cards = cards,
                                listState = rememberLazyListState(),
                                sort = CardSort.AZ,
                                favourites = setOf(VaultUiPrefs.favouriteKey("CARD", 1)),
                                onToggleFavourite = {},
                                onOpenCard = {},
                                searching = false,
                                query = "",
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.captureVerified(name)
    }

    // ---- Regression: pinned logins must appear in Home's Pinned list ----

    @Test
    fun pinnedLoginShowsOnHome() {
        // Regression for the favourite-kind mismatch: Home filtered pinned
        // items with kind "PASSWORD" while VaultUiPrefs stores "LOGIN", so
        // a login starred in the Vault tab never appeared on Home.
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        VaultUiPrefs.toggleFavourite(context, "LOGIN", logins.first().id)
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                HomeTabContent(
                    cardsOrNull = cards,
                    passwordsOrNull = logins,
                    idsOrNull = ids,
                    notesOrNull = notes,
                    docsOrNull = docs,
                    onAddCard = {}, onAddPassword = {}, onAddId = {},
                    onAddDoc = {}, onAddNote = {},
                    onOpenSettings = {},
                    onOpenVaultSection = {},
                    onOpenCard = {}, onOpenPassword = {}, onOpenId = {},
                    onOpenNote = {}, onOpenDoc = {},
                )
            }
        }
        // fetchSemanticsNode throws when the node is absent.
        composeTestRule.onNodeWithText("Pinned").fetchSemanticsNode()
        composeTestRule.onNodeWithText(logins.first().title).fetchSemanticsNode()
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
