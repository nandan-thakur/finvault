package app.finman.ui.settings

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.finman.ui.theme.FinManTheme
import app.finman.util.JankTracker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM screenshot test for the production Diagnostics section of Settings.
 * Renders the real composable with fictional JankTracker state; no device,
 * no biometric path, no vault data. Record with:
 *   ./gradlew :app:recordRoborazziDebug
 * PNGs land in app/build/outputs/roborazzi/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SettingsScreenshotTest {

    init {
        // createComposeRule() launches androidx.activity.ComponentActivity,
        // which must be resolvable. Debug builds register it via
        // ui-test-manifest; these unit tests target the release variant, and
        // we must NOT put test-only entries in the shipped release manifest,
        // so register the host activity in the shadow PackageManager here.
        // Instance init runs before the rule launches the activity.
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun tearDown() {
        JankTracker.reset()
    }

    @Test
    fun diagnosticsSection_light() = snapshot(dark = false)

    @Test
    fun diagnosticsSection_dark() = snapshot(dark = true)

    @Test
    fun diagnosticsSection_emptySession() {
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                DiagnosticsSection()
            }
        }
        composeTestRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/settings_diagnostics_empty.png",
        )
    }

    private fun snapshot(dark: Boolean) {
        JankTracker.totalFrames = 12_400L
        JankTracker.jankyFrames = 37L
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                DiagnosticsSection()
            }
        }
        composeTestRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/settings_diagnostics_${if (dark) "dark" else "light"}.png",
        )
    }
}
