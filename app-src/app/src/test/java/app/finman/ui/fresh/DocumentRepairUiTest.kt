package app.finman.ui.fresh

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class DocumentRepairUiTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    init { shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context.packageName, ComponentActivity::class.java.name)) }
    @get:Rule val ui = createComposeRule()
    private lateinit var db: FinManDatabase
    private lateinit var original: DocumentEntry
    private var mounted by mutableStateOf(true)
    private val sources = mutableListOf<File>()
    private val card = CardEntry(id = 7, label = "Synthetic card", holderName = "TEST", number = "4111111111111111", expiryMonth = 7, expiryYear = 2030, cvv = "123")
    private val directory get() = FileVault.vaultDocsDir(context)
    private val registry = object : ActivityResultRegistry() {
        var code = 0
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { code = requestCode }
    }
    @Before fun setup() = runBlocking {
        directory.deleteRecursively(); File(context.filesDir, "import_pending").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries()
            .setQueryExecutor { it.run() }.setTransactionExecutor { it.run() }.build()
        FinManDatabase.overrideForTesting(db)
        val row = DocumentEntry(name = "Synthetic.pdf", category = "Medical report", personName = "Me", mimeType = "application/pdf",
            sizeBytes = 99, storedName = "missing.enc", ownerType = "CARD", ownerId = 999, createdAt = 1)
        original = row.copy(id = db.documentDao().insert(row)); Unit
    }
    @After fun cleanup() {
        ui.runOnIdle { mounted = false }; ui.waitForIdle()
        FinManDatabase.overrideForTesting(null); db.close(); directory.deleteRecursively(); sources.forEach { it.delete() }
    }
    private fun mount() {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        ui.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { FinManTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    val rows by remember { db.documentDao().observeAll() }.collectAsState(initial = listOf(original))
                    if (mounted) rows.firstOrNull()?.let { DocumentRepairSection(it) }
                }
            }
        } } }
        ui.waitUntil(15_000) { ui.onAllNodesWithText("The linked card, login or ID is unavailable.", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun mountChecks(screen: Boolean = false) {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        ui.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { FinManTheme {
            Surface(Modifier.fillMaxSize()) { if (mounted) {
                if (screen) VaultDataScreenFresh(onBack = {})
                else Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { DocumentChecksSection() }
            } }
        } } }
    }
    private fun capture(name: String, dialog: Boolean = false) {
        if (System.getProperty("roborazzi.test.record") != "true") return
        val file = File("build/outputs/roborazzi/document_repair_$name.png").apply { parentFile!!.mkdirs() }
        (if (dialog) ui.onNode(isDialog()) else ui.onRoot()).captureRoboImage(file.path)
        assertTrue(file.isFile)
    }
    private fun current() = runBlocking { db.documentDao().getById(original.id)!! }
    private fun selectCard() {
        ui.onNodeWithText("Relink", substring = false).performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText(card.label).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Save link").assertIsNotEnabled()
        ui.onNodeWithText(card.label).performClick()
        ui.onNodeWithText("Save link").assertIsEnabled()
    }
    @Test fun missingFileAndOwnerAreDiagnosedWithoutMutation() {
        mount()
        ui.onNodeWithText("The encrypted file is missing.", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Choose replacement file").assertIsDisplayed()
        ui.onNodeWithText("Keep standalone", substring = false).assertIsDisplayed(); ui.onNodeWithText("Relink", substring = false).assertIsDisplayed()
        capture("missing")
        assertEquals(original, current()); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun standaloneRequiresConfirmationAndPreservesTheExistingFile() {
        val file = File(directory, original.storedName).apply { writeText("keep") }
        mount(); ui.onNodeWithText("Keep standalone", substring = false).performClick()
        capture("standalone", dialog = true)
        ui.onNodeWithText("Cancel").performClick(); assertEquals(original, current())
        ui.onNodeWithText("Keep standalone", substring = false).performClick()
        ui.onNode(hasText("Keep standalone", substring = false) and hasAnyAncestor(isDialog())).performClick()
        ui.waitUntil(15_000) { current().ownerId == null }
        assertEquals(original.copy(ownerType = null, ownerId = null), current()); assertEquals("keep", file.readText())
    }
    @Test fun explicitRelinkUsesTheSelectedOwnerAndKeepsTheFileReference() {
        runBlocking { db.vaultDao().insertCard(card) }; mount(); selectCard()
        capture("relink", dialog = true)
        ui.onNodeWithText("Cancel").performClick(); assertEquals(original, current())
        selectCard(); ui.onNodeWithText("Save link").performClick()
        ui.waitUntil(15_000) { current().ownerId == 7L }
        assertEquals(original.copy(ownerType = "CARD", ownerId = 7), current()); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun cancellingTheReplacementPickerKeepsTheMetadata() {
        mount(); ui.onNodeWithText("Choose replacement file").performClick()
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.code, null) }; ui.waitForIdle()
        assertEquals(original, current()); assertTrue(FileVault.listBlobs(context).isEmpty())
        ui.onNodeWithText("Choose replacement file").assertIsEnabled()
    }
    @Test fun aPickedReplacementHasASecondConfirmationAndCancelKeepsTheSource() {
        val source = File(context.cacheDir, "synthetic-replacement.pdf").apply { writeText("synthetic only") }.also { sources += it }
        mount(); ui.onNodeWithText("Choose replacement file").performClick()
        ui.runOnIdle { registry.dispatchResult<Uri?>(registry.code, Uri.fromFile(source)) }
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Replace missing file?").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Replace file", substring = false).assertIsDisplayed(); ui.onNodeWithText("Cancel").assertIsDisplayed()
        capture("replacement", dialog = true)
        assertEquals(original, current()); ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertTrue(source.exists()); assertEquals("synthetic only", source.readText()); assertEquals(original, current())
        assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun anOwnerChangedAfterSelectionCannotSilentlyReceiveTheLink() {
        runBlocking { db.vaultDao().insertCard(card) }; mount(); selectCard()
        runBlocking { db.vaultDao().updateCard(card.copy(holderName = "CHANGED")) }
        ui.onNodeWithText("Save link").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Link was not changed:", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(original, current()); assertTrue(FileVault.listBlobs(context).isEmpty())
    }
    @Test fun inventoryListsAffectedDocumentsWithoutDeletingUnreferencedFiles() {
        val orphan = File(directory, "historical.enc").apply { writeText("keep historical bytes") }
        mountChecks(); ui.onNodeWithText("Check documents").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("1 document checked; 1 needs attention.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(original.name).assertIsDisplayed()
        ui.onNodeWithText("1 file has no current document entry.", substring = true).assertIsDisplayed()
        capture("inventory")
        ui.onNodeWithText(original.name).performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Choose replacement file").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Back to checked documents").performClick()
        assertEquals("keep historical bytes", orphan.readText()); assertEquals(original, current())
    }
    @Test fun inventoryRepairIsConfirmedAndThenRefreshesTheCheckedList() {
        val file = File(directory, original.storedName).apply { writeText("keep") }
        mountChecks(); ui.onNodeWithText("Check documents").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText(original.name).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(original.name).performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Keep standalone", substring = false).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Keep standalone", substring = false).performClick()
        ui.onNode(hasText("Keep standalone", substring = false) and hasAnyAncestor(isDialog())).performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("No missing files or unavailable links found.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(original.copy(ownerType = null, ownerId = null), current()); assertEquals("keep", file.readText())
    }
    @Test fun documentChecksAreReachableFromVaultAndDataSettings() {
        mountChecks(screen = true)
        ui.onNodeWithText("Check documents").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Check documents").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText(original.name).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(original.name).performScrollTo().assertIsDisplayed()
    }
    @Test fun recheckRecognizesAReappearingFileWithoutChangingIt() {
        mount(); val file = File(directory, original.storedName).apply { writeText("reappeared") }
        ui.onNodeWithText("Recheck").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Choose replacement file").fetchSemanticsNodes().isEmpty() }
        assertEquals("reappeared", file.readText()); assertEquals(original, current())
    }
}
