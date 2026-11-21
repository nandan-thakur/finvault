package app.finman.ui.fresh

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.FinManDatabase
import app.finman.ui.theme.FinManTheme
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

/** LOCAL-ONLY: tall viewport so Vault & data renders its full height incl.
 *  the "To another app" CSV export section in real settings context. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1600dp")
class ValidationShotsTallTest {

    init {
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

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, FinManDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        FinManDatabase.overrideForTesting(db)
        Unit
    }

    @After
    fun tearDown() {
        FinManDatabase.overrideForTesting(null)
        db.close()
    }

    @Test
    fun settings_vault_data_full_height() {
        assumeTrue(
            "record mode OFF",
            System.getProperty("roborazzi.test.record") == "true",
        )
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    VaultDataScreenFresh(onBack = {})
                }
            }
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Export for Bitwarden", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        val path = "build/outputs/roborazzi/validation_settings_full.png"
        composeTestRule.onRoot().captureRoboImage(path)
        assertTrue("not recorded: $path", File(path).isFile)
    }
}
