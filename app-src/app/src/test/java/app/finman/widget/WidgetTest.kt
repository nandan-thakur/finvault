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
        // The capture window must contain the whole host. A fixed360dp
        // window clips374dp host captures despite the exported PNG width.
        org.robolectric.RuntimeEnvironment.setQualifiers(
            "w${maxOf(360, width + 24)}dp-h800dp" + if (night) "-night" else "")
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val view = QuickActionWidget.views(activity, 500, width = width.toFloat(), height = height.toFloat()).apply(activity, parent)
        val density = context.resources.displayMetrics.density
        val w = (width * density).toInt(); val h = (height * density).toInt()
        parent.addView(view, FrameLayout.LayoutParams(w, h))
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        assertEquals("Cards, opens FinVault", view.findViewById<View>(R.id.widget_slot_0).contentDescription)
        assertEquals("Add note, opens FinVault", view.findViewById<View>(R.id.widget_slot_1).contentDescription)
        assertEquals("Documents, opens FinVault", view.findViewById<View>(R.id.widget_slot_2).contentDescription)
        val art = view.findViewById<android.widget.ImageView>(R.id.widget_artwork)
        assertEquals(w, art.width)
        assertEquals(h, art.height)
        val file = File("build/outputs/roborazzi/$name.png"); file.parentFile!!.mkdirs()
        view.captureRoboImage(file.path)
        assertTrue(file.exists())
    }
    @Test fun widgetLightPixels() = widgetShot("widget_light", 280, height = 88)
    @Test fun widgetDarkPixels() = widgetShot("widget_dark", 280, true, 88)
    @Test fun widgetCompactPixels() = widgetShot("widget_compact", 216, height = 81)

    @Test fun legacyTallHostKeepsStripCompact() = widgetShot("widget_legacy_host", 374, true, 188)

    @Test fun wideShortHostPixels() = widgetShot("widget_wide_short", 374, true, 81)

    @Test fun proportionalArtworkAndLauncherOptions() {
        val small = WidgetGeometry.fit(216f, 81f)
        val large = WidgetGeometry.fit(374f, 188f)
        assertTrue(large.side > small.side * 1.5f)
        assertEquals(374f, large.width)
        assertTrue(large.barHeight <= large.height)
        assertTrue(large.width * 2.5f / 3 + large.side / 2 < large.width)
        assertTrue(small.barHeight <= small.height)
        val options = android.os.Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 216)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 374)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 81)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 188)
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(android.util.SizeF(216f, 81f), android.util.SizeF(374f, 188f)))
        }
        // Verify exact-size and missing-list/old-launcher fallback both build
        // working RemoteViews with the same action targets.
        val exact = QuickActionWidget.sizedViews(context, 500, options)
        val exactView = exact.apply(context, FrameLayout(context))
        assertEquals("Cards, opens FinVault", exactView.findViewById<View>(R.id.widget_slot_0).contentDescription)
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = shadowOf(manager)
        val widgetId = shadowManager.createWidget(QuickActionWidget::class.java, R.layout.widget_preview)
        fun bitmapWidth(): Int = ((shadowManager.getViewFor(widgetId)
            .findViewById<android.widget.ImageView>(R.id.widget_artwork).drawable)
            as android.graphics.drawable.BitmapDrawable).bitmap.width
        QuickActionWidget().onAppWidgetOptionsChanged(context, manager, widgetId, android.os.Bundle().apply {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(android.util.SizeF(216f, 81f)))
        })
        val narrowPixels = bitmapWidth()
        QuickActionWidget().onAppWidgetOptionsChanged(context, manager, widgetId, android.os.Bundle().apply {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(android.util.SizeF(374f, 188f)))
        })
        assertTrue(bitmapWidth() > narrowPixels)
        options.remove(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        QuickActionWidget.sizedViews(context, 500, options).apply(context, FrameLayout(context))
        val bitmap = WidgetArtwork.render(context, 1000f, 1000f, QuickAction.defaults, 60_000)
        assertTrue(bitmap.allocationByteCount <= 4 * 60_000)
    }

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
