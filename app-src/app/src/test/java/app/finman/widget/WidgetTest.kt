package app.finman.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.finman.MainActivity
import app.finman.R
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class WidgetTest {
    init {
        // Release deliberately excludes ui-test-manifest. Register only in
        // Robolectric's shadow package manager, before the Compose rule starts.
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name),
        )
    }
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @get:Rule val compose = createComposeRule()

    @Test fun defaultsAndPerWidgetCustomization() {
        WidgetActions.save(context, 21, listOf(QuickAction.LOGINS, QuickAction.NOTES, QuickAction.BANKS))
        assertEquals(listOf(QuickAction.LOGINS, QuickAction.NOTES, QuickAction.BANKS), WidgetActions.load(context, 21))
        assertEquals(QuickAction.defaults, WidgetActions.load(context, 22))
        WidgetActions.delete(context, 21)
        assertEquals(QuickAction.defaults, WidgetActions.load(context, 21))
        assertNull(QuickAction.parse("not-a-route"))
        assertEquals(3, QuickAction.DOCUMENTS.section)
        assertEquals(4, QuickAction.NOTES.section)
        assertEquals(5, QuickAction.BANKS.section)
    }

    private fun widgetShot(name: String, width: Int, night: Boolean = false, height: Int = 72) {
        org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        if (night) org.robolectric.RuntimeEnvironment.setQualifiers("w360dp-h800dp-night")
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val view = QuickActionWidget.views(activity, 500).apply(activity, parent)
        val density = context.resources.displayMetrics.density
        val w = (width * density).toInt(); val h = (height * density).toInt()
        parent.addView(view, FrameLayout.LayoutParams(w, h))
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        assertEquals("Cards, opens FinVault", view.findViewById<View>(R.id.widget_slot_0).contentDescription)
        assertEquals("Add note, opens FinVault", view.findViewById<View>(R.id.widget_slot_1).contentDescription)
        assertEquals("Documents, opens FinVault", view.findViewById<View>(R.id.widget_slot_2).contentDescription)
        val strip = view.findViewById<View>(android.R.id.background)
        assertEquals((196 * density).toInt(), strip.width)
        assertEquals((72 * density).toInt(), strip.height)
        assertEquals(strip.findViewById<View>(R.id.widget_slot_0).width,
            strip.findViewById<View>(R.id.widget_slot_0).height)
        assertEquals((h - strip.height) / 2, strip.top)
        val file = File("build/outputs/roborazzi/$name.png"); file.parentFile!!.mkdirs()
        view.captureRoboImage(file.path)
        assertTrue(file.exists())
    }
    @Test fun widgetLightPixels() = widgetShot("widget_light", 216)
    @Test fun widgetDarkPixels() = widgetShot("widget_dark", 216, true)
    @Test fun widgetCompactPixels() = widgetShot("widget_compact", 196)

    @Test fun legacyTallHostKeepsStripCompact() = widgetShot("widget_legacy_host", 280, true, 180)

    @Test fun placedWidgetSettingsSelectsCorrectInstance() {
        var selected = -1
        val placed = androidx.compose.runtime.mutableStateOf(emptyList<Pair<Int, List<QuickAction>>>())
        compose.setContent { FinManTheme {
            WidgetSettingsScreen(placed.value, {}, { selected = it })
        } }
        compose.onNodeWithText("No widgets added yet").assertIsDisplayed()
        compose.runOnIdle { placed.value = listOf(21 to QuickAction.defaults,
            22 to listOf(QuickAction.LOGINS, QuickAction.NOTES, QuickAction.BANKS)) }
        compose.onNodeWithText("Home-screen widgets").assertIsDisplayed()
        compose.onNodeWithText("Shortcut strip 2").performClick()
        assertEquals(22, selected)
        compose.onNodeWithText("Logins · Notes · Banks").assertIsDisplayed()
        if (System.getProperty("roborazzi.test.record") == "true") {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/widget_settings.png")
        }
    }

    @Test fun widgetClickStartsLockedVaultNotASecretScreen() {
        val view = QuickActionWidget.views(context, 500).apply(context, FrameLayout(context))
        view.findViewById<View>(R.id.widget_slot_0).performClick()
        val intent = shadowOf(context).nextStartedActivity
        assertEquals(MainActivity::class.java.name, intent.component!!.className)
        assertEquals("CARDS", intent.getStringExtra(WidgetActions.EXTRA_ACTION))
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup().get()
        val field = MainActivity::class.java.getDeclaredField("lockedState").apply { isAccessible = true }
        assertTrue((field.get(activity) as androidx.compose.runtime.State<*>).value == true)
        activity.finish()
    }

    @Test fun customizationPreviewAndSave() {
        shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context.packageName, ComponentActivity::class.java.name))
        var saved: List<QuickAction>? = null
        compose.setContent { FinManTheme { WidgetConfigureScreen(QuickAction.defaults, {}, { saved = it }) } }
        compose.onNodeWithText("Your shortcuts").assertIsDisplayed()
        compose.onNodeWithText("Logins").performClick()
        compose.onNodeWithText("Save shortcuts").performClick()
        assertEquals(listOf(QuickAction.LOGINS, QuickAction.ADD_NOTE, QuickAction.DOCUMENTS), saved)
        if (System.getProperty("roborazzi.test.record") == "true") {
            val file = File("build/outputs/roborazzi/widget_configure.png"); file.parentFile!!.mkdirs()
            compose.onRoot().captureRoboImage(file.path)
            assertTrue(file.exists())
        }
    }
}
