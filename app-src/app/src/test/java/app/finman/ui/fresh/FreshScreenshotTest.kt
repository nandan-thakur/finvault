package app.finman.ui.fresh

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
        // Real bundled fonts: they load fine under Robolectric now that the
        // TTFs are valid, so no finFontOverride* fallback is installed.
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
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Pinned Bank Portal", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Pinned Bank Portal", useUnmergedTree = true).assertExists()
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

    // ---- Expanded-batch states (synthetic data only) ----

    private fun themed(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun captureDialog(name: String) {
        val path = "build/outputs/roborazzi/$name.png"
        composeTestRule.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage(path)
        assertTrue("screenshot was not recorded: ${File(path).absolutePath}", File(path).isFile)
    }

    @Test
    fun autobackup_configured() {
        assumeRecording()
        app.finman.security.AutoBackupKey.wrapKeyOverride =
            javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        try {
            app.finman.security.AutoBackupKey.store(context, "SYNTH-ETICK-EYONL-YFORT")
            app.finman.backup.AutoBackupConfig.setFolder(context, "content://com.android.externalstorage.documents/tree/primary%3AFinVaultBackups")
            app.finman.backup.AutoBackupConfig.setEnabled(context, true)
            app.finman.backup.AutoBackupConfig.setTime(context, 2, 30)
            app.finman.backup.AutoBackupConfig.recordSuccess(context, "Automatic backup saved.")
            app.finman.backup.AutoBackupConfig.recordFailure(context, "Backup folder is no longer accessible or writable.")
            themed {
                androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) { AutoBackupSecuritySection() }
            }
            captureVerified("fresh_autobackup_configured")
        } finally {
            app.finman.security.AutoBackupKey.clear(context)
            app.finman.security.AutoBackupKey.wrapKeyOverride = null
            context.getSharedPreferences("finman_autobackup", 0).edit().clear().apply()
        }
    }

    @Test
    fun autobackup_recovery_key_dialog() {
        assumeRecording()
        themed {
            RecoveryKeyDialog(
                shownKey = "SYNTH-ETICK-EYONL-YFORT",
                savedConfirmed = false,
                onConfirmedChange = {},
                onContinue = {},
                onCancel = {},
            )
        }
        captureDialog("fresh_autobackup_key_dialog")
    }

    /**
     * Inline fields only. The surrounding dialog window could not be
     * captured: a focused text field inside a Robolectric dialog never
     * idles (cursor blink), so the window itself stays unverified here.
     */
    @Test
    fun document_meta_fields() {
        assumeRecording()
        themed {
            androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) {
                app.finman.ui.fresh.DocumentMetaFields(
                    name = "Blood test.pdf", onNameChange = {},
                    category = "Medical report", onCategoryChange = {},
                    customType = "", onCustomTypeChange = {},
                    person = "Asha Rao", onPersonChange = {},
                    knownPersons = listOf("Asha Rao", "Vikram Rao"),
                )
            }
        }
        captureVerified("fresh_document_meta_fields")
    }

    @Test
    fun export_format_chooser() {
        assumeRecording()
        themed { app.finman.ui.settings.CsvExportSection() }
        composeTestRule.onNodeWithText("Export vault data").performClick()
        composeTestRule.waitForIdle()
        captureDialog("fresh_export_chooser")
    }

    @Test
    fun documents_by_person() {
        assumeRecording()
        runBlocking {
            db.documentDao().insert(
                DocumentEntry(
                    name = "Blood test.pdf", category = "Medical report", mimeType = "application/pdf",
                    sizeBytes = 120_000L, storedName = "synthetic-blob-2", ownerType = null, ownerId = null,
                    createdAt = 1_795_075_300_000L, personName = "Asha Rao",
                ),
            )
        }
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
            )
        }
        // Room emits asynchronously; composition idleness alone does not mean
        // the first document list has arrived. Keep the content assertion.
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Legal").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Legal").assertExists()
        composeTestRule.onNodeWithText("Lease agreement.pdf").assertDoesNotExist()
        captureVerified("fresh_documents_by_category")
        composeTestRule.onNodeWithText("By person").performClick()
        composeTestRule.waitForIdle()
        // Level 1: person names with counts, no documents on this screen yet.
        composeTestRule.onNodeWithText("Asha Rao").assertExists()
        assertTrue(composeTestRule.onAllNodesWithText("1 document").fetchSemanticsNodes().size == 2)
        composeTestRule.onNodeWithText("Blood test.pdf").assertDoesNotExist()
        captureVerified("fresh_documents_by_person")
        // Level 2: tapping the name opens that person's documents.
        composeTestRule.onNodeWithText("Asha Rao").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Blood test.pdf").assertExists()
        captureVerified("fresh_documents_person_drilldown")
    }

    @Test
    fun card_detail_revealed_shows_cvv() {
        assumeRecording()
        themed {
            CardDetailScreenFresh(
                cardId = cardId, onBack = {}, onEdit = {}, currentTab = FreshTab.VAULT, onSelectTab = {},
            )
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithContentDescription("Reveal card details").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Number and CVV start hidden", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Reveal card details").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("123").assertExists()
        captureVerified("fresh_card_detail_revealed")
    }

    @Test
    fun card_detail_revealed_with_pin_and_cvv() {
        assumeRecording()
        val id = runBlocking {
            db.vaultDao().insertCard(
                CardEntry(
                    label = "Synthetic PIN card", holderName = "TEST HOLDER", number = "5555555555554444",
                    expiryMonth = 11, expiryYear = 2030, cvv = "456", pin = "7392",
                    bank = "Synthetic Bank", network = "Mastercard", cardType = "Debit",
                ),
            )
        }
        themed {
            CardDetailScreenFresh(cardId = id, onBack = {}, onEdit = {}, currentTab = FreshTab.VAULT, onSelectTab = {})
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithContentDescription("Reveal card details").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("7392").assertDoesNotExist()
        composeTestRule.onNodeWithText("456").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Reveal card details").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("7392").assertExists()
        composeTestRule.onNodeWithText("456").assertExists()
        captureVerified("fresh_card_detail_revealed_pin")
    }

    @Test
    fun note_edit_add_remove_parts() {
        assumeRecording()
        val id = runBlocking {
            db.vaultDao().insertNote(
                SecureNoteEntry(
                    title = "Wi-Fi and locker",
                    body = app.finman.data.NoteBlocks.encode(listOf("Router admin: synthetic-1", "Locker 14, code is synthetic")),
                ),
            )
        }
        themed { app.finman.ui.fresh.NoteEditScreenFresh(noteId = id, onDone = {}, onBack = {}) }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("+ Add another note part").fetchSemanticsNodes().isNotEmpty()
        }
        // The Add button sits below the first parts; scroll to it like a user would.
        composeTestRule.onNodeWithText("+ Add another note part").performScrollTo()
        composeTestRule.waitForIdle()
        captureVerified("fresh_note_edit_add_button")
        composeTestRule.onNodeWithText("+ Add another note part").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Note 3").assertExists()
        composeTestRule.onNodeWithContentDescription("Remove note part 3").assertExists()
        captureVerified("fresh_note_edit_parts")
    }

    @Test
    fun network_logos() {
        assumeRecording()
        themed {
            androidx.compose.foundation.layout.Column(
                Modifier.padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                listOf("Visa", "Mastercard", "Amex", "RuPay", "Discover", "Diners").forEach { n ->
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                    ) {
                        app.finman.ui.fresh.CardArtThumb("Card", n)
                        app.finman.ui.fresh.NetworkLogo(n, height = 28.dp)
                    }
                }
                app.finman.ui.fresh.CardArtLarge(
                    label = "Test", networkLabel = "Mastercard", typeLabel = "Credit",
                    maskedNumber = "•••• •••• •••• 4444", holder = "Test Holder", expires = "12/30", bank = "Synthetic Bank",
                )
            }
        }
        captureVerified("fresh_network_logos")
    }

    @Test
    fun note_multiblock_detail() {
        assumeRecording()
        val id = runBlocking {
            db.vaultDao().insertNote(
                SecureNoteEntry(
                    title = "Wi-Fi and locker",
                    body = app.finman.data.NoteBlocks.encode(listOf("Router admin: synthetic-1", "Locker 14, code is synthetic")),
                ),
            )
        }
        themed {
            app.finman.ui.fresh.NoteDetailScreenFresh(
                noteId = id, onBack = {}, onEdit = {}, currentTab = FreshTab.VAULT, onSelectTab = {},
            )
        }
        composeTestRule.onNodeWithContentDescription("Copy note part 1").assertExists()
        composeTestRule.onNodeWithContentDescription("Copy note part 2").assertExists()
        captureVerified("fresh_note_multiblock")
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
