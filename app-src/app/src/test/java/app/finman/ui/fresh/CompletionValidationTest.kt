package app.finman.ui.fresh

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finman.data.*
import app.finman.ui.theme.*
import app.finman.util.JankTracker
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Production UI and synthetic data, no device encryption claim. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class CompletionValidationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    init {
        shadowOf(ctx.packageManager).addActivityIfNotPresent(
            ComponentName(ctx.packageName, ComponentActivity::class.java.name))
    }
    @get:Rule val ui = createComposeRule()
    private var mounted by mutableStateOf(true)
    private lateinit var db: FinManDatabase
    private var first = 0L
    private var second = 0L
    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ctx, FinManDatabase::class.java).allowMainThreadQueries().build()
        FinManDatabase.overrideForTesting(db)
        first = db.vaultDao().insertCard(CardEntry(label="Test card", holderName="TEST USER", number="4111111111111111", expiryMonth=7, expiryYear=2030, cvv="123", pin="4821"))
        second = db.vaultDao().insertCard(CardEntry(label="Other test", holderName="TEST USER", number="5555555555554444", expiryMonth=8, expiryYear=2030, cvv="456"))
        Unit
    }
    @After fun cleanup() { ui.runOnIdle { mounted=false }; ui.waitForIdle(); FinManDatabase.overrideForTesting(null); db.close() }
    private fun render(dark: Boolean = false, black: Boolean = false, accent: ThemeAccent = ThemeAccent.BLUE, content: @Composable () -> Unit) {
        ui.setContent { FinManTheme(darkTheme=dark, deepBlack=black, accent=accent) {
            Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) { if (mounted) content() }
        } }
        ui.waitForIdle()
    }
    private fun capture(name: String) {
        if (System.getProperty("roborazzi.test.record") != "true") return
        val path="build/outputs/roborazzi/completion_$name.png"
        ui.onRoot().captureRoboImage(path)
        assertTrue(File(path).length()>1000)
    }
    @Test fun revealIsCombinedAndPageScoped() {
        var id by mutableStateOf(first)
        var present by mutableStateOf(true)
        render {
            if (present) CardDetailScreenFresh(id, {}, {}, FreshTab.VAULT, {}) else Text("Away")
        }
        // The detail screen loads cards via dao.observeCards() with initial=null;
        // until the Flow emits only the top bar composes (CI run 44852174655
        // flaked here on slower runners). Wait for the async load, then keep
        // the exact security assertions.
        waitForRevealButton()
        ui.onNodeWithContentDescription("Reveal card details").assertExists()
        ui.onNodeWithText("Reveal card details").assertDoesNotExist()
        ui.onNodeWithText("4111 1111 1111 1111").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reveal Card number").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reveal CVV").assertDoesNotExist()
        capture("card_hidden")
        ui.onNodeWithContentDescription("Reveal card details").performClick()
        ui.onNodeWithText("4111 1111 1111 1111").assertExists()
        ui.onNodeWithText("123").assertExists()
        // One Show covers PIN too (user change 21 Nov 19:44); no per-row reveal button.
        ui.onNodeWithText("4821").assertExists()
        ui.onNodeWithContentDescription("Reveal Card PIN").assertDoesNotExist()
        capture("card_revealed")
        ui.onNodeWithContentDescription("Hide card details").performClick()
        ui.onNodeWithText("123").assertDoesNotExist()
        ui.onNodeWithText("4821").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reveal card details").performClick()
        ui.runOnIdle { id=second }
        waitForRevealButton()
        ui.onNodeWithText("5555 5555 5555 4444").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reveal card details").assertExists()
        ui.onNodeWithContentDescription("Reveal card details").performClick()
        ui.runOnIdle { present=false }
        ui.onNodeWithText("Away").assertExists()
        ui.runOnIdle { present=true }
        waitForRevealButton()
        ui.onNodeWithText("5555 5555 5555 4444").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reveal card details").assertExists()
    }
    private fun waitForRevealButton() =
        ui.waitUntil(5000) {
            ui.onAllNodesWithContentDescription("Reveal card details").fetchSemanticsNodes().isNotEmpty()
        }
    @Test fun menuAndCategories() {
        var selected: VaultKind? = null
        shell(onAddLogin = { selected=VaultKind.LOGIN })
        ui.onNodeWithText("Browse vault").assertExists()
        ui.onNodeWithContentDescription("Add item").performClick()
        ui.onNodeWithText("Add document").assertExists()
        capture("home_menu")
        ui.onNodeWithText("Add login").performClick()
        assertEquals(VaultKind.LOGIN,selected)
        ui.onNodeWithText("Add document").assertDoesNotExist()
    }
    @Test fun pinFieldAndStorage() = runBlocking {
        assertEquals("4821",db.vaultDao().getCard(first)!!.pin)
        assertEquals("",db.vaultDao().getCard(second)!!.pin)
        render { CardEditScreenFresh(first, {}, {}, {}, null, {}) }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Card PIN (optional)").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Card PIN (optional)").performScrollTo().assertExists()
        capture("edit_pin")
        ui.onAllNodes(hasSetTextAction())[5].performTextReplacement("6284")
        ui.onNodeWithText("Save changes").performClick()
        ui.waitUntil(5000) { runBlocking { db.vaultDao().getCard(first)!!.pin == "6284" } }
        Unit
    }
    @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    private fun shell(onAddLogin: () -> Unit = {}) {
        render {
            androidx.compose.animation.SharedTransitionLayout {
                val shared = this
                androidx.compose.animation.AnimatedContent(targetState = true, label="test") {
                    if (it) app.finman.ui.home.HomeScreen(
                        sharedTransitionScope=shared, animatedVisibilityScope=this,
                        onOpenCard={}, onAddCard={}, onOpenPassword={}, onAddPassword=onAddLogin,
                        onOpenId={}, onAddId={}, onOpenNote={}, onAddNote={},
                        onOpenBank={}, onAddBank={}, onScanCard={}, onLock={},
                    )
                }
            }
        }
    }
    @Test fun tabReselectReturnsRoot() {
        shell()
        ui.onNodeWithText("Settings", useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("Add item").assertDoesNotExist()
        ui.onNodeWithText("Security").performClick()
        ui.onNodeWithText("Settings", useUnmergedTree=true).performClick()
        ui.onNodeWithText("Diagnostics").assertExists()
        ui.onAllNodesWithText("Home", useUnmergedTree=true).onLast().performClick()
        ui.onNodeWithText("Browse vault").assertExists()
        ui.onNodeWithContentDescription("Add item").assertExists()
        ui.onNodeWithText("Vault", useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("Add item").assertExists()
        capture("vault_shell")
        ui.onNodeWithText("Cards").performClick()
        ui.onAllNodesWithContentDescription("Add item").assertCountEquals(1)
        ui.onNodeWithContentDescription("Add").assertDoesNotExist()
        capture("vault_cards")
        ui.onAllNodesWithText("Vault",useUnmergedTree=true).onLast().performClick()
        ui.onNodeWithText("Cards").assertExists()
    }
    @Test fun timeoutAndBackgroundHide() {
        val owner=object: androidx.lifecycle.LifecycleOwner {
            val registry=androidx.lifecycle.LifecycleRegistry(this)
            override val lifecycle: androidx.lifecycle.Lifecycle get()=registry
        }
        ui.runOnIdle { owner.registry.handleLifecycleEvent(androidx.lifecycle.Lifecycle.Event.ON_CREATE); owner.registry.handleLifecycleEvent(androidx.lifecycle.Lifecycle.Event.ON_START); owner.registry.handleLifecycleEvent(androidx.lifecycle.Lifecycle.Event.ON_RESUME) }
        render { CompositionLocalProvider(androidx.compose.ui.platform.LocalLifecycleOwner provides owner) {
            CardDetailScreenFresh(first, {}, {}, FreshTab.VAULT, {})
        } }
        ui.waitUntil(5000) { ui.onAllNodesWithContentDescription("Reveal card details", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithContentDescription("Reveal card details", useUnmergedTree = true).onFirst().performClick()
        ui.onNodeWithText("123").assertExists()
        ui.mainClock.advanceTimeBy(30_100)
        ui.onNodeWithText("123").assertDoesNotExist()
        ui.waitUntil(5000) { ui.onAllNodesWithContentDescription("Reveal card details", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithContentDescription("Reveal card details", useUnmergedTree = true).onFirst().performClick()
        ui.runOnIdle { owner.registry.handleLifecycleEvent(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) }
        ui.onNodeWithText("123").assertDoesNotExist()
    }
    @Test fun deepBlackCard() {
        render(dark=true, black=true) { CardDetailScreenFresh(first, {}, {}, FreshTab.VAULT, {}) }
        capture("black_card")
    }
    @Test fun darkCard() {
        render(dark=true) { CardDetailScreenFresh(first, {}, {}, FreshTab.VAULT, {}) }
        capture("dark_card")
    }
    @Test fun defaultAndExplicitAccent() {
        val prefs=ctx.getSharedPreferences("finman_theme",0)
        prefs.edit().clear().commit()
        assertEquals(ThemeAccent.BLUE,ThemePrefs.snapshot(ctx).accent)
        ThemePrefs.setAccent(ctx,ThemeAccent.GREEN)
        assertEquals(ThemeAccent.GREEN,ThemePrefs.snapshot(ctx).accent)
        prefs.edit().clear().commit()
    }
    @Test fun packagedAdaptiveIcon() {
        assertTrue(ctx.getDrawable(app.finman.R.mipmap.ic_launcher) is android.graphics.drawable.AdaptiveIconDrawable)
        render {
            Column {
                Text("Packaged adaptive icon")
                androidx.compose.ui.viewinterop.AndroidView(factory={ context ->
                    android.widget.ImageView(context).apply {
                        setImageDrawable(context.getDrawable(app.finman.R.mipmap.ic_launcher))
                        scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
                    }
                }, modifier=Modifier.size(androidx.compose.ui.unit.Dp(180f)))
            }
        }
        capture("adaptive_icon")
    }
    @Test fun largerTextCard() {
        render {
            val d=androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density,1.3f)) {
                CardDetailScreenFresh(first, {}, {}, FreshTab.VAULT, {})
            }
        }
        capture("large_text")
    }
    @Test fun brandHeader() {
        render { Column { TabTopBar(profileInitial="T", onProfile={}, onLock={}, lockIcon=androidx.compose.material.icons.Icons.Default.Lock); BrandMark(size=androidx.compose.ui.unit.Dp(80f)) } }
        capture("brand_header")
    }
    @Test fun pinUnlockBrand() {
        app.finman.security.PinManager.setPin(ctx, "4821")
        try {
            render { app.finman.ui.LockScreen(error=null, onBiometricUnlock={}, onPinUnlock={}) }
            capture("pin_unlock_brand")
        } finally { app.finman.security.PinManager.clearPin(ctx) }
    }

    @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    @Test fun backFromDetailReturnsToVaultSection() {
        // Regression: returning from a pushed detail destination must
        // restore the Vault tab's category list, not reset to the landing.
        var lastTab by mutableStateOf(app.finman.ui.home.HomeRoutes.HOME)
        render {
            androidx.compose.animation.SharedTransitionLayout {
                val shared = this
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        app.finman.ui.home.HomeScreen(
                            sharedTransitionScope = shared, animatedVisibilityScope = this,
                            initialTab = lastTab,
                            onTabChanged = { lastTab = it },
                            onOpenCard = { nav.navigate("cardDetail/$it") },
                            onAddCard = {}, onOpenPassword = {}, onAddPassword = {},
                            onOpenId = {}, onAddId = {}, onOpenNote = {}, onAddNote = {},
                            onOpenBank = {}, onAddBank = {},
                            onScanCard = {}, onLock = {},
                        )
                    }
                    composable(
                        "cardDetail/{id}",
                        arguments = listOf(androidx.navigation.navArgument("id") {
                            type = androidx.navigation.NavType.LongType
                        }),
                    ) { entry ->
                        CardDetailScreenFresh(
                            entry.arguments!!.getLong("id"),
                            onBack = { nav.popBackStack() },
                            onEdit = {},
                            currentTab = FreshTab.VAULT,
                            onSelectTab = {},
                        )
                    }
                }
            }
        }
        ui.onAllNodesWithText("Vault", useUnmergedTree = true).onLast().performClick()
        ui.onNodeWithText("Cards").performClick()
        ui.onNodeWithText("Test card").assertExists()
        ui.onNodeWithText("Test card").performClick()
        ui.onNodeWithText("CARD HOLDER").assertExists()
        capture("detail_before_back")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Test card").assertExists()
        ui.onNodeWithText("Search everything\u2026").assertDoesNotExist()
        capture("back_to_card_list")
    }
    @Test fun cardArtFollowsAccent() {
        // Regression: the card banner takes the selected accent's
        // saturated tone in both light and dark themes, never the old
        // fixed per-label palette colour. setContent runs once; accent and
        // mode are driven by state. Pixel evidence comes from the recorded
        // captures (captureToImage cannot force a redraw under Robolectric
        // here), so the composable colour is asserted in composition.
        var dark by mutableStateOf(false)
        var accent by mutableStateOf(ThemeAccent.BLUE)
        var seen: Color? = null
        ui.setContent {
            FinManTheme(darkTheme = dark, accent = accent) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (mounted) {
                        seen = cardArtColor()
                        CardDetailScreenFresh(first, {}, {}, FreshTab.VAULT, {})
                    }
                }
            }
        }
        fun assertTone(a: ThemeAccent, d: Boolean) {
            ui.runOnIdle { dark = d; accent = a }
            ui.waitForIdle()
            ui.runOnIdle { assertEquals("accent=$a dark=$d", themeAccentColor(a, false), seen) }
        }
        assertTone(ThemeAccent.BLUE, false)
        assertTone(ThemeAccent.GREEN, false)
        assertTone(ThemeAccent.PLUM, false)
        assertTone(ThemeAccent.TEAL, true)
        assertTone(ThemeAccent.VIOLET, true)
        assertTone(ThemeAccent.BLUE, false); capture("card_accent_blue")
        assertTone(ThemeAccent.PLUM, false); capture("card_accent_plum")
        assertTone(ThemeAccent.TEAL, true); capture("card_accent_teal_dark")
    }
    @Test fun counters() {
        JankTracker.reset();repeat(100) { JankTracker.onFrame(it%20==0) }
        assertEquals(100L,JankTracker.totalFrames); assertEquals(5L,JankTracker.jankyFrames)
        JankTracker.reset();assertEquals(0L,JankTracker.totalFrames)
    }
}
