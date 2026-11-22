package app.finman.ui.fresh

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.*
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.*
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34], qualifiers="w360dp-h800dp")
class DocumentFlowValidationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    init { shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx.packageName, ComponentActivity::class.java.name)) }
    @get:Rule val ui = createComposeRule()
    private lateinit var db: FinManDatabase
    private var mounted by mutableStateOf(true)
    private var adds = mutableListOf<VaultKind>()
    private val registry = object: ActivityResultRegistry() {
        var launches=0
        var lastCode=0
        override fun <I,O> onLaunch(requestCode: Int, contract: ActivityResultContract<I,O>, input: I, options: ActivityOptionsCompat?) {
            launches++
            lastCode=requestCode
        }
    }
    @Before fun setup() = runBlocking {
        // Keep Room flow queries in the test dispatcher lifecycle. The shared
        // background query pool can outlive composition disposal and query a
        // previous test's closed in-memory database. This suite tests picker
        // routing, not Room's executor scheduling.
        db=Room.inMemoryDatabaseBuilder(ctx, FinManDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        FinManDatabase.overrideForTesting(db)
        db.vaultDao().insertCard(CardEntry(label="Sample card", holderName="TEST USER", number="4111111111111111",expiryMonth=7,expiryYear=2030,cvv="123"))
        Unit
    }
    @After fun cleanup() {
        ui.runOnIdle { mounted=false }; ui.waitForIdle()
        FinManDatabase.overrideForTesting(null); db.close()
    }
    private fun capture(name: String, dialog: Boolean=false) {
        if (System.getProperty("roborazzi.test.record") != "true") return
        val nodes=ui.onAllNodes(isRoot())
        (if (dialog) nodes.onLast() else nodes.onFirst()).captureRoboImage("build/outputs/roborazzi/document_$name.png")
    }
    @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    private fun shell() {
        val owner=object: ActivityResultRegistryOwner { override val activityResultRegistry=registry }
        ui.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                FinManTheme(darkTheme=false) {
                    Surface(Modifier.fillMaxSize()) { if (mounted) {
                        androidx.compose.animation.SharedTransitionLayout {
                            val shared=this
                            androidx.compose.animation.AnimatedVisibility(visible=true) {
                                app.finman.ui.home.HomeScreen(sharedTransitionScope=shared,animatedVisibilityScope=this,
                                    onOpenCard={},onAddCard={ adds.add(VaultKind.CARD) },
                                    onOpenPassword={},onAddPassword={ adds.add(VaultKind.LOGIN) },
                                    onOpenId={},onAddId={ adds.add(VaultKind.ID) },
                                    onOpenNote={},onAddNote={ adds.add(VaultKind.NOTE) },
                                    onOpenBank={},onAddBank={ adds.add(VaultKind.BANK) },onScanCard={},onLock={})
                            }
                        }
                    } }
                }
            }
        }
        ui.waitForIdle()
    }
    private fun clickVault() = ui.onAllNodesWithText("Vault",useUnmergedTree=true).onLast().performClick()
    @Test fun addFromDocumentsPicksOnceAndCancelStaysInList() {
        shell(); clickVault(); ui.onNodeWithText("Documents").performClick()
        ui.onNodeWithContentDescription("Add item").performClick()
        ui.waitForIdle(); assertEquals(1,registry.launches)
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.lastCode,null) }
        ui.onNodeWithText("Documents").assertExists()
        ui.onNodeWithText("Search everything…").assertDoesNotExist()
        assertEquals(1,registry.launches)
        capture("documents_list")
    }
    @Test fun documentEmptyStatePicksOnce() {
        shell(); clickVault(); ui.onNodeWithText("Documents").performClick()
        ui.onNodeWithText("Add Doc").performClick()
        ui.waitForIdle(); assertEquals(1,registry.launches)
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.lastCode,null) }
        ui.onNodeWithText("Search documents…").assertExists()
        assertEquals(1,registry.launches)
    }
    @Test fun addFromHomePicksOnceAndCancelStaysInDocuments() {
        shell(); capture("roomier_home")
        ui.onNodeWithContentDescription("Add item").performClick()
        ui.onNodeWithText("Add document").performClick()
        ui.waitForIdle(); assertEquals(1,registry.launches)
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.lastCode,null) }
        ui.onNodeWithText("Documents").assertExists()
        ui.onNodeWithText("Search everything…").assertDoesNotExist()
        assertEquals(0,runBlocking { db.documentDao().observeAll().first().size })
        assertEquals(1,registry.launches)
    }
    // Robolectric #8460 loops on Dialog + text fields with width qualifiers above320dp.
    // Keep routing at360dp; exercise the unchanged real dialog at a narrower320dp.
    @Test @Config(qualifiers = "w320dp-h800dp") fun staticMetadataDialogRemainsUsable() {
        ui.setContent { FinManTheme { DocumentMetaDialog(title = "Static metadata", onSave = {}, onCancel = {}) {
            DocumentMetaFields(name = "Synthetic.pdf", onNameChange = {}, category = DocumentCategories.OTHER,
                onCategoryChange = {}, customType = "", onCustomTypeChange = {}, person = "", onPersonChange = {}, knownPersons = emptyList())
        } } }
        ui.onNodeWithText("Static metadata").assertIsDisplayed()
        ui.onNodeWithText("Save").assertIsDisplayed(); ui.onNodeWithText("Cancel").assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w320dp-h800dp") fun standaloneDocumentPickerConfirmsMetadataAndCancelKeepsTheSource() {
        val file = java.io.File(ctx.cacheDir, "synthetic-document.pdf").apply { writeText("synthetic only") }
        val before = app.finman.security.FileVault.listBlobs(ctx)
        shell(); clickVault(); ui.onNodeWithText("Documents").performClick(); ui.onNodeWithText("Add Doc").performClick()
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.lastCode, Uri.fromFile(file)) }
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Add document").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Save").assertIsDisplayed(); ui.onNodeWithText("Cancel").assertIsDisplayed()
        capture("add_confirm", dialog = true)
        ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertEquals(before, app.finman.security.FileVault.listBlobs(ctx)); assertTrue(file.exists())
        assertTrue(runBlocking { db.documentDao().getAll().isEmpty() }); file.delete()
    }
    @Test @Config(qualifiers = "w320dp-h800dp") fun attachmentPickerShowsTheOwnerBeforeSaveAndCancelKeepsItUnchanged() {
        val file = java.io.File(ctx.cacheDir, "synthetic-attachment.pdf").apply { writeText("synthetic only") }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        ui.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            FinManTheme { Surface(Modifier.fillMaxSize()) { Column { if (mounted) AttachmentSectionFresh("CARD", 1) } } }
        } }
        ui.onNodeWithText("Attach a file").performClick()
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.lastCode, Uri.fromFile(file)) }
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Linked to: Sample card").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Linked to: Sample card").assertIsDisplayed(); ui.onNodeWithText("Save").assertIsDisplayed()
        capture("attachment_confirm", dialog = true)
        ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertTrue(runBlocking { db.documentDao().getAll().isEmpty() }); assertEquals("Sample card", runBlocking { db.vaultDao().getCard(1)!!.label })
        assertTrue(file.exists()); file.delete()
    }
    @Test fun contextualPlusUsesEveryCategoryAndRootKeepsMenu() {
        shell()
        for ((title,kind) in listOf("Cards" to VaultKind.CARD,"Logins" to VaultKind.LOGIN,"IDs" to VaultKind.ID,"Notes" to VaultKind.NOTE)) {
            clickVault(); ui.onNodeWithText(title).performClick()
            capture("context_${kind.name.lowercase()}")
            ui.onNodeWithContentDescription("Add item").performClick()
            ui.runOnIdle { assertEquals(kind,adds.last()) }
            ui.onNodeWithText("Add document").assertDoesNotExist()
        }
        clickVault(); ui.onNodeWithContentDescription("Add item").performClick()
        ui.onNodeWithText("Add document").assertExists()
        capture("root_menu")
    }
}
