package app.finman.ui.fresh

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.finman.ui.theme.FinManTheme
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Import-backup flow on the Vault & data screen: picking a backup file shows
 * the overwrite warning, and Continue MUST open the passphrase sheet.
 *
 * Regression for the shipped v0.3.2 (versionCode 5) defect where the
 * passphrase sheet was nested inside the importWarnUri?.let block: Continue
 * nulled importWarnUri, which collapsed the sheet before it could compose,
 * so the restore flow silently died after the warning (reported on a
 * vivo X300 Pro with the signed candidate).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class VaultDataImportFlowTest {

    init {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(
            ComponentName(ctx.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun mount() {
        ui.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    VaultDataScreenFresh(onBack = {})
                }
            }
        }
        ui.waitForIdle()
    }

    /** Simulates the user picking finvault-backup.fvbak in the system picker. */
    private fun deliverPickedFile() {
        val shadow = shadowOf(ui.activity)
        val started = shadow.nextStartedActivityForResult
        assertNotNull("Import backup row must launch the system picker", started)
        shadow.receiveResult(
            started.intent,
            Activity.RESULT_OK,
            Intent().setData(Uri.parse("content://test.picker/finvault-backup.fvbak")),
        )
        ui.waitForIdle()
    }

    @Test
    fun continueAfterWarningOpensPassphraseSheet() {
        mount()
        ui.onNodeWithText("Import backup").performScrollTo().performClick()
        ui.waitForIdle()
        deliverPickedFile()

        ui.onNodeWithText("Restore will overwrite").assertIsDisplayed()
        ui.onNodeWithText("Continue").performClick()
        ui.waitForIdle()

        // The sheet must survive the warning dialog closing. On the broken
        // build nothing composed here, so the restore flow was unreachable.
        ui.onNodeWithText("Backup passphrase").assertIsDisplayed()
        ui.onNodeWithText("Restore").assertIsDisplayed()
    }

    @Test
    fun cancelAfterWarningShowsNoSheet() {
        mount()
        ui.onNodeWithText("Import backup").performScrollTo().performClick()
        ui.waitForIdle()
        deliverPickedFile()

        ui.onNodeWithText("Restore will overwrite").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        ui.waitForIdle()

        ui.onAllNodesWithText("Backup passphrase").assertCountEquals(0)
        ui.onAllNodesWithText("Restore will overwrite").assertCountEquals(0)
    }
}
