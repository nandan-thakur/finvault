package app.finman.export

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import app.finman.ui.settings.ImportSection
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ImportPreviewLifecycleTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    init { shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context.packageName, ComponentActivity::class.java.name)) }
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var db: FinManDatabase
    private lateinit var original: File
    private val show = mutableStateOf(true)
    private fun stagedFiles() = File(context.cacheDir, "finman_import_stage").walkTopDown().filter { it.isFile }.toList()
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db)
        val bytes = "Synthetic document payload only".toByteArray()
        val document = DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = bytes.size.toLong(), storedName = "source.enc", ownerType = null, ownerId = null, createdAt = 1)
        original = File(context.cacheDir, "synthetic-picked-export.zip")
        original.outputStream().use { PlaintextZip.writeZip(GenericExportData(documents = listOf(document)), { ByteArrayInputStream(bytes) }, it) }
        ui.setContent { FinManTheme { if (show.value) ImportSection() } }
    }
    @After fun cleanup() { FinManDatabase.close(); original.delete() }
    private fun choose() {
        ui.onNodeWithText("Import a FinVault export (.zip or .csv)").performClick()
        val picked = shadowOf(ui.activity).nextStartedActivityForResult
        assertNotNull(picked)
        shadowOf(ui.activity).receiveResult(picked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(original)))
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Import FinVault export?").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("1 new item found:").assertIsDisplayed()
        assertEquals(1, stagedFiles().size)
    }

    @Test fun cancelCleansOnlyTheEncryptedPreview() {
        choose(); ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertTrue(stagedFiles().isEmpty()); assertTrue(original.exists()); assertTrue(FileVault.listBlobs(context).isEmpty())
    }

    @Test fun leavingTheScreenDisposesThePreview() {
        choose(); ui.runOnIdle { show.value = false }; ui.waitForIdle()
        assertTrue(stagedFiles().isEmpty()); assertTrue(original.exists())
    }

    @Test fun changedStageFailsImportWithoutCommittingRows() {
        choose()
        val file = stagedFiles().single(); val bytes = file.readBytes(); bytes[30] = (bytes[30].toInt() xor 1).toByte(); file.writeBytes(bytes)
        ui.onNodeWithText("Import", substring = false).performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Import failed", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(stagedFiles().isEmpty()); assertTrue(original.exists())
        assertEquals(0, db.openHelper.writableDatabase.query("SELECT count(*) FROM documents").use { it.moveToFirst(); it.getInt(0) })
    }

    @Test fun unresolvedLinksAreVisibleBeforeConfirmation() {
        val document = DocumentEntry(name = "Synthetic.pdf", category = "Other", mimeType = "application/pdf",
            sizeBytes = 4, storedName = "source.enc", ownerType = "CARD", ownerId = 41, createdAt = 1)
        original.outputStream().use { PlaintextZip.writeZip(GenericExportData(documents = listOf(document)),
            { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }, it) }
        choose()
        ui.onNodeWithText("1 document will stay standalone because its linked item could not be matched safely.").assertIsDisplayed()
        ui.onNodeWithText("Import", substring = false).assertIsDisplayed()
        ui.onNodeWithText("Cancel").assertIsDisplayed()
        if (System.getProperty("roborazzi.test.record") == "true") {
            val file = File("build/outputs/roborazzi/generic_import_unresolved_links.png").apply { parentFile!!.mkdirs() }
            ui.onNode(isDialog()).captureRoboImage(file.path)
            assertTrue(file.isFile)
        }
        ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertTrue(stagedFiles().isEmpty()); assertTrue(original.exists())
    }

    @Test fun preparedImportPreviewPixels() {
        org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        choose()
        val file = File("build/outputs/roborazzi/generic_import_preview.png").apply { parentFile!!.mkdirs() }
        ui.onNode(isDialog()).captureRoboImage(file.path)
        assertTrue(file.isFile)
        ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
    }
}
