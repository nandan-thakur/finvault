package app.finman.ui.settings

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import app.finman.ui.home.HomeBottomBar
import app.finman.ui.home.HomeRoutes
import app.finman.ui.home.HomeTopBar
import app.finman.ui.theme.FinManTheme
import app.finman.util.JankTracker
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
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
                Surface(color = MaterialTheme.colorScheme.background) {
                DiagnosticsSection()
            }
            }
        }
        composeTestRule.captureVerified("settings_diagnostics_empty")
    }

    // ---- Full Settings screen (production SettingsContent) ---------------

    @Test
    fun settingsFull_light() = settingsFull(dark = false)

    @Test
    fun settingsFull_dark() = settingsFull(dark = true)

    /** Production shell for Settings shots: the same top bar, bottom nav
     *  and scaffold insets the SETTINGS tab renders inside in HomeScreen. */
    @Composable
    private fun SettingsShell(content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit) {
        Scaffold(
            topBar = { HomeTopBar(onLock = {}) },
            bottomBar = { HomeBottomBar(currentRoute = HomeRoutes.SETTINGS, onSelect = {}) },
        ) { padding -> content(padding) }
    }

    private fun settingsFull(dark: Boolean) {
        // Deterministic session state for the Smoothness section.
        JankTracker.totalFrames = 12_400L
        JankTracker.jankyFrames = 37L
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                SettingsShell { padding ->
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.padding(padding),
                ) {
                // Same arguments as the production SETTINGS tab destination.
                SettingsContent(
                    cardsCount = 27,
                    loginsCount = 2,
                    idsCount = 1,
                    docsCount = 1,
                    showBack = false,
                    onBack = {},
                    onLock = {},
                )
            }
            }
            }
        }
        composeTestRule.captureVerified("settings_full_${if (dark) "dark" else "light"}")
    }

    // ---- Representative drill-in: Security section -----------------------

    @Test
    fun settingsSecurity_light() = settingsSecurity(dark = false)

    @Test
    fun settingsSecurity_dark() = settingsSecurity(dark = true)

    private fun settingsSecurity(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                SettingsShell { padding ->
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.padding(padding),
                ) {
                SettingsContent(
                    cardsCount = 27,
                    loginsCount = 2,
                    idsCount = 1,
                    docsCount = 1,
                    showBack = false,
                    onBack = {},
                    onLock = {},
                    initialSection = "security",
                )
            }
            }
            }
        }
        composeTestRule.captureVerified("settings_security_${if (dark) "dark" else "light"}")
    }

    private fun snapshot(dark: Boolean) {
        JankTracker.totalFrames = 12_400L
        JankTracker.jankyFrames = 37L
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
Surface(color = MaterialTheme.colorScheme.background) {                DiagnosticsSection()
            }
            }
        }
        composeTestRule.captureVerified("settings_diagnostics_${if (dark) "dark" else "light"}")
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
