package app.finman.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.finman.ui.theme.FinManTheme
import app.finman.util.JankTracker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
            "settings_diagnostics_empty.png",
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
            "settings_diagnostics_${if (dark) "dark" else "light"}.png",
        )
    }
}
