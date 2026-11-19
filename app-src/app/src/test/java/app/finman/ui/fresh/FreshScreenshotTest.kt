package app.finman.ui.fresh

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.security.PinManager
import app.finman.ui.LockScreen
import app.finman.ui.theme.FinManTheme
import app.finman.ui.theme.finFontOverrideMono
import app.finman.ui.theme.finFontOverrideSans
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
 * Full-viewport JVM screenshots of the fresh FinVault design, rendered with
 * the REAL production composables over a real (in-memory, unencrypted) Room
 * database seeded with synthetic rows: fictional banks, fictional people,
 * sequential fake numbers, no real credentials. Record with:
 *   ./gradlew :app:recordRoborazziRelease
 * or any test task with -Pfinvault.recordScreenshots=true.
 * PNGs land in app/build/outputs/roborazzi/.
 *
 * Outside record mode every shot test SKIPs via JUnit assume (plain
 * testReleaseUnitTest stays green and isolates the real unit tests); in
 * record mode a missing PNG is a named failure, never a silent pass.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class FreshScreenshotTest {

    init {
        // Robolectric cannot load the bundled variable fonts; test-only
        // fallback families (see finFontOverride* in the theme).
        finFontOverrideSans = FontFamily.Default
        finFontOverrideMono = FontFamily.Monospace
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
    private var cardId: Long = -1L

    @Before
    fun seedVault() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        FinManDatabase.overrideForTesting(db)
        ProfilePrefs.setName(context, "Arjun Mehta")
        val dao = db.vaultDao()
        cardId = dao.insertCard(
            CardEntry(
                label = "HDFC Regalia",
                holderName = "ARJUN MEHTA",
                number = "4111111111111111",
                expiryMonth = 7,
                expiryYear = 2029,
                cvv = "123",
                bank = "HDFC",
                network = "Visa",
                cardType = "Credit",
            ),
        )
        dao.insertCard(
            CardEntry(
                label = "SBI Debit Card",
                holderName = "ARJUN MEHTA",
                number = "6011111111111117",
                expiryMonth = 1,
                expiryYear = 2030,
                cvv = "456",
            ),
        )
        dao.insertCard(
            CardEntry(
                label = "Amazon Pay ICICI",
                holderName = "ARJUN MEHTA",
                number = "5555555555554444",
                expiryMonth = 3,
                expiryYear = 2028,
                cvv = "789",
                owner = "Me",
                bank = "ICICI",
                network = "Mastercard",
                cardType = "Credit",
            ),
        )
        dao.insertPassword(
            PasswordEntry(
                title = "Google",
                username = "nandan.example@gmail.com",
                password = "synthetic-password-1",
                url = "accounts.google.com",
            ),
        )
        dao.insertPassword(
            PasswordEntry(
                title = "GitHub",
                username = "nandan-dev",
                password = "synthetic-password-1",
                url = "github.com",
            ),
        )
        dao.insertId(
            IdEntry(
                idType = "Aadhaar",
                label = "Aadhaar",
                idNumber = "1111 2222 3333",
                nameOnId = "Nandan Thakur",
            ),
        )
        dao.insertNote(
            SecureNoteEntry(
                title = "Insurance renewal checklist",
                body = "Fictional note body for layout testing.",
            ),
        )
        db.documentDao().insert(
            DocumentEntry(
                name = "Lease agreement.pdf",
                category = "Legal",
                mimeType = "application/pdf",
                sizeBytes = 482_311L,
                storedName = "synthetic-blob-1",
                ownerType = null,
                ownerId = null,
                createdAt = 1_795_075_200_000L,
            ),
        )
        // Pin the first card so Home shows the Pinned section. Toggle is
        // idempotent-guarded because SharedPreferences persist across tests.
        if (VaultUiPrefs.favouriteKey("CARD", cardId) !in VaultUiPrefs.favouriteIds(context)) {
            VaultUiPrefs.toggleFavourite(context, "CARD", cardId)
        }
        Unit
    }

    @After
    fun tearDown() {
        FinManDatabase.overrideForTesting(null)
        ProfilePrefs.setName(context, "")
    }

    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        // Skip before composing anything: outside record mode the 13 shot
        // tests cost no Robolectric rendering, keeping plain unit-test
        // runs fast. The pinned-login regression below stays always-on.
        assumeTrue(
            "Roborazzi record mode is OFF; screenshot test skipped",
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
        composeTestRule.waitForIdle()
        captureVerified(name)
    }

    @Test
    fun lock_biometric() = shot("fresh_lock_biometric") {
        LockScreen(error = null, onBiometricUnlock = {}, onPinUnlock = {})
    }

    @Test
    fun lock_pin() {
        PinManager.setPin(context, "1234")
        try {
            shot("fresh_lock_pin") {
                LockScreen(error = null, onBiometricUnlock = {}, onPinUnlock = {})
            }
        } finally {
            PinManager.clearPin(context)
        }
    }

    @Test
    fun home() = shot("fresh_home") {
        HomeTabFresh(
            onOpenSearch = {},
            onAdd = {},
            onOpenItem = { _, _ -> },
            onOpenVaultSection = {},
            onOpenSecurity = {},
            onOpenBackup = {},
        )
    }

    @Test
    fun vault_landing() = shot("fresh_vault_landing") {
        VaultTabFresh(
            requestedSection = -1,
            onRequestedSectionConsumed = {},
            resetToken = 0,
            searchToken = 0,
            onSectionChange = {},
            onSearchingChange = {},
            onOpenItem = { _, _ -> },
            onAdd = {},
            onShowMessage = {},
            autoPickDoc = false,
            onDocPickConsumed = {},
        )
    }

    @Test
    fun vault_cards() = shot("fresh_vault_cards") {
        VaultTabFresh(
            requestedSection = 0,
            onRequestedSectionConsumed = {},
            resetToken = 0,
            searchToken = 0,
            onSectionChange = {},
            onSearchingChange = {},
            onOpenItem = { _, _ -> },
            onAdd = {},
            onShowMessage = {},
            autoPickDoc = false,
            onDocPickConsumed = {},
        )
    }

    @Test
    fun card_detail() = shot("fresh_card_detail") {
        CardDetailScreenFresh(
            cardId = cardId,
            onBack = {},
            onEdit = {},
            currentTab = FreshTab.VAULT,
            onSelectTab = {},
        )
    }

    @Test
    fun add_card() = shot("fresh_add_card") {
        CardEditScreenFresh(
            cardId = null,
            onDone = {},
            onBack = {},
            onScanClick = {},
            onNfcClick = {},
            scanResult = null,
            onScanConsumed = {},
        )
    }

    @Test
    fun settings_landing() = shot("fresh_settings_landing") {
        SettingsLandingFresh(onOpenSection = {}, onLock = {})
    }

    @Test
    fun settings_security() = shot("fresh_settings_security") {
        SecurityScreenFresh(onBack = {}, onLock = {})
    }

    @Test
    fun settings_appearance() = shot("fresh_settings_appearance") {
        AppearanceScreenFresh(onBack = {})
    }

    @Test
    fun settings_vault_data() = shot("fresh_settings_vault_data") {
        VaultDataScreenFresh(onBack = {})
    }

    @Test
    fun profile() = shot("fresh_profile") {
        ProfileScreenFresh(
            onBack = {},
            onOpenSecurity = {},
            onOpenBackup = {},
            onLock = {},
        )
    }

    @Test
    fun customize_home() = shot("fresh_customize_home") {
        CustomizeHomeScreenFresh()
    }

    /** Regression: a login starred in the Vault tab must appear in Home's
     *  Pinned section (VaultUiPrefs stores kind "LOGIN"). */
    @Test
    fun pinnedLoginShowsOnHome() {
        val loginId = runBlocking {
            db.vaultDao().insertPassword(
                PasswordEntry(
                    title = "Pinned Bank Portal",
                    username = "arjun.mehta",
                    password = "synthetic-password-2",
                ),
            )
        }
        VaultUiPrefs.toggleFavourite(context, "LOGIN", loginId)
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    HomeTabFresh(
                        onOpenSearch = {},
                        onAdd = {},
                        onOpenItem = { _, _ -> },
                        onOpenVaultSection = {},
                        onOpenSecurity = {},
                        onOpenBackup = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Pinned Bank Portal").fetchSemanticsNode()
    }

    /**
     * Records and then PROVES the PNG exists: outside record mode the shot
     * tests SKIP (assume), in record mode a silent captureRoboImage no-op
     * becomes a named failure.
     */
    private fun assumeRecording() = assumeTrue(
        "Roborazzi record mode is OFF; screenshot test skipped",
        System.getProperty("roborazzi.test.record") == "true",
    )

    /**
     * Fully assembled tab shell: the real TabTopBar (brand, edit, lock,
     * profile) and FreshBottomBar around real tab content, mirroring what
     * HomeScreen lays out for tab roots.
     */
    private fun shell(tab: FreshTab, editHome: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Column(Modifier.fillMaxSize()) {
                        TabTopBar(
                            profileInitial = ProfilePrefs.initial(context),
                            onLock = {},
                            onProfile = {},
                            lockIcon = Icons.Outlined.Lock,
                            onEditHome = if (editHome) ({}) else null,
                            editIcon = if (editHome) Icons.Outlined.Edit else null,
                        )
                        Box(Modifier.weight(1f)) { content() }
                        FreshBottomBar(current = tab, onSelect = {})
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun vaultTab() {
        VaultTabFresh(
            requestedSection = -1,
            onRequestedSectionConsumed = {},
            resetToken = 0,
            searchToken = 0,
            onSectionChange = {},
            onSearchingChange = {},
            onOpenItem = { _, _ -> },
            onAdd = {},
            onShowMessage = {},
            autoPickDoc = false,
            onDocPickConsumed = {},
        )
    }

    @Test
    fun shell_home() {
        assumeRecording()
        shell(FreshTab.HOME, editHome = true) {
            HomeTabFresh(
                onOpenSearch = {},
                onAdd = {},
                onOpenItem = { _, _ -> },
                onOpenVaultSection = {},
                onOpenSecurity = {},
                onOpenBackup = {},
            )
        }
        captureVerified("fresh_shell_home")
    }

    @Test
    fun shell_vault() {
        assumeRecording()
        shell(FreshTab.VAULT) { vaultTab() }
        captureVerified("fresh_shell_vault")
    }

    @Test
    fun shell_settings() {
        assumeRecording()
        shell(FreshTab.SETTINGS) {
            SettingsLandingFresh(onOpenSection = {}, onLock = {})
        }
        captureVerified("fresh_shell_settings")
    }

    @Test
    fun search_results() {
        assumeRecording()
        shell(FreshTab.VAULT) { vaultTab() }
        composeTestRule.onNodeWithText("Search everything…").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasSetTextAction()).performTextInput("hdfc")
        composeTestRule.mainClock.advanceTimeBy(800)
        composeTestRule.waitForIdle()
        captureVerified("fresh_search_results")
    }

    @Test
    fun card_filters() {
        assumeRecording()
        shell(FreshTab.VAULT) {
            VaultTabFresh(
                requestedSection = 0,
                onRequestedSectionConsumed = {},
                resetToken = 0,
                searchToken = 0,
                onSectionChange = {},
                onSearchingChange = {},
                onOpenItem = { _, _ -> },
                onAdd = {},
                onShowMessage = {},
                autoPickDoc = false,
                onDocPickConsumed = {},
            )
        }
        composeTestRule.onNodeWithContentDescription("Filter").performClick()
        composeTestRule.waitForIdle()
        captureVerified("fresh_card_filters")
    }

    @Test
    fun documents() {
        assumeRecording()
        shell(FreshTab.VAULT) {
            VaultTabFresh(
                requestedSection = 3,
                onRequestedSectionConsumed = {},
                resetToken = 0,
                searchToken = 0,
                onSectionChange = {},
                onSearchingChange = {},
                onOpenItem = { _, _ -> },
                onAdd = {},
                onShowMessage = {},
                autoPickDoc = false,
                onDocPickConsumed = {},
            )
        }
        captureVerified("fresh_documents")
    }

    @Test
    fun form_card_errors() {
        assumeRecording()
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    CardEditScreenFresh(
                        cardId = null,
                        onDone = {},
                        onBack = {},
                        onScanClick = {},
                        onNfcClick = {},
                        scanResult = null,
                        onScanConsumed = {},
                    )
                }
            }
        }
        composeTestRule.onNodeWithText("Save card").performClick()
        composeTestRule.waitForIdle()
        captureVerified("fresh_form_card_errors")
    }

    @Test
    @org.robolectric.annotation.Config(sdk = [34], qualifiers = "w360dp-h800dp", fontScale = 1.3f)
    fun card_detail_fontscale() = shot("fresh_card_detail_fontscale") {
        CardDetailScreenFresh(
            cardId = cardId,
            onBack = {},
            onEdit = {},
            currentTab = FreshTab.VAULT,
            onSelectTab = {},
        )
    }

    private fun captureVerified(name: String) {
        val path = "build/outputs/roborazzi/$name.png"
        composeTestRule.onRoot().captureRoboImage(path)
        assertTrue(
            "screenshot was not recorded: ${File(path).absolutePath}",
            File(path).isFile,
        )
    }
}
