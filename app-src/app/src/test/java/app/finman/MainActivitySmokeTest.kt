package app.finman

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.finman.ui.theme.finFontOverrideMono
import app.finman.ui.theme.finFontOverrideSans
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Startup smoke test: launches the real MainActivity end to end and expects
 * the lock screen to render on a fresh install. Catches code-level startup
 * crashes (theme, prefs, composition) that static composable shots miss.
 * Fonts use the test overrides because Robolectric cannot load the bundled
 * variable TTFs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class MainActivitySmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    companion object {
        @JvmStatic
        @org.junit.BeforeClass
        fun overrideFonts() {
            finFontOverrideSans = androidx.compose.ui.text.font.FontFamily.Default
            finFontOverrideMono = androidx.compose.ui.text.font.FontFamily.Monospace
        }
    }

    @Test
    fun launchShowsLockScreen() {
        composeRule.onNodeWithText("Welcome back", substring = true).assertIsDisplayed()
    }
}
