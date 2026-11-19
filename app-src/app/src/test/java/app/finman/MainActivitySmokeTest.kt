package app.finman

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
 * No font overrides: this loads the real bundled TTFs through the same
 * ResourceFont path the device uses, so a corrupt font file fails here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class MainActivitySmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()


    @Test
    fun launchShowsLockScreen() {
        composeRule.onNodeWithText("Welcome back", substring = true).assertIsDisplayed()
    }
}
