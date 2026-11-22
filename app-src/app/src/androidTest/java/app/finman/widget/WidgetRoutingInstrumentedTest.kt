package app.finman.widget

import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.finman.MainActivity
import app.finman.data.FinManDatabase
import app.finman.security.PinManager
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Uses platform accessibility, not Compose test internals stripped by release R8.
 * Runs only on a throwaway test installation and exercises the real PIN path. */
@RunWith(AndroidJUnit4::class)
class WidgetRoutingInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    @Before fun setup() {
        // Register the platform accessibility bridge before Compose attaches.
        // Late first access can miss the initial virtual semantics tree.
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        // These UI cases share one instrumentation process. Do not close or
        // unlink SQLCipher while canceled queries from the previous activity
        // are still draining. Clear synthetic rows through the live Room DB.
        val database = FinManDatabase.get(context).openHelper.writableDatabase
        listOf("cards", "passwords", "ids", "notes", "bank_accounts", "documents").forEach {
            database.execSQL("DELETE FROM `$it`")
        }
        PinManager.setPin(context, "1234")
        assertTrue("Synthetic test PIN must be set before Activity launch", PinManager.isPinSet(context))
    }
    @After fun clear() { scenario?.close(); PinManager.clearPin(context) }
    private fun intent(action: QuickAction) = Intent(context, MainActivity::class.java).apply {
        putExtra(WidgetActions.EXTRA_ACTION, action.name)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    private fun find(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
        for (index in 0 until node.childCount) find(node.getChild(index), text)?.let { return it }
        return null
    }
    private fun waitFor(text: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            find(instrumentation.uiAutomation.rootInActiveWindow, text)?.let { return it }
            SystemClock.sleep(100)
        }
        val root = instrumentation.uiAutomation.rootInActiveWindow
        fun describe(node: AccessibilityNodeInfo?, depth: Int = 0) {
            if (node == null || depth > 20) return
            android.util.Log.e("WidgetTestTree", "depth=$depth pkg=${node.packageName} class=${node.className} text=${node.text} desc=${node.contentDescription} visible=${node.isVisibleToUser}")
            for (index in 0 until node.childCount) describe(node.getChild(index), depth + 1)
        }
        describe(root)
        scenario?.onActivity { it.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        instrumentation.waitForIdleSync()
        val directory = java.io.File(context.getExternalFilesDir(null), "widget-diagnostics").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            java.io.FileOutputStream(java.io.File(directory, "failure-${SystemClock.uptimeMillis()}.png")).use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        throw AssertionError("Expected visible accessibility text: $text; hierarchy logged as WidgetTestTree")
    }
    private fun absent(text: String) {
        assertNull("Must not expose $text before unlock", find(instrumentation.uiAutomation.rootInActiveWindow, text))
    }
    private fun click(text: String) {
        var node: AccessibilityNodeInfo? = waitFor(text)
        while (node != null && !node.isClickable) node = node.parent
        assertNotNull("Clickable ancestor for $text", node)
        assertTrue("Click $text", node!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
    }
    private fun unlock() { listOf("1", "2", "3", "4").forEach(::click) }
    private fun scrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (index in 0 until node.childCount) scrollable(node.getChild(index))?.let { return it }
        return null
    }
    @Test fun resizeCallbackBuildsArtworkForExactAndRangeOptions() {
        // Calls the real manifest receiver API against the minified app.
        // No host is bound: this proves rendering/parceling does not crash,
        // while actual launcher placement remains a device acceptance check.
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val receiver = QuickActionWidget()
        val options = android.os.Bundle().apply {
            putParcelableArrayList(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(android.util.SizeF(216f, 81f), android.util.SizeF(374f, 188f)))
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 216)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 374)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 81)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 188)
        }
        receiver.onAppWidgetOptionsChanged(context, manager, 0, options)
        options.remove(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_SIZES)
        receiver.onAppWidgetOptionsChanged(context, manager, 0, options)
    }
    @Test fun widgetCustomizationIsReachableFromUnlockedSettings() {
        scenario = ActivityScenario.launch(intent(QuickAction.CARDS))
        waitFor("Enter your PIN")
        unlock()
        waitFor("No cards yet")
        click("Settings")
        repeat(5) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            if (find(root, "Home-screen widgets") == null) {
                scrollable(root)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                SystemClock.sleep(250)
            }
        }
        click("Home-screen widgets")
        waitFor("No widgets added yet")
    }
    @Test fun coldLockedCardsUnlockThenWarmDocuments() {
        scenario = ActivityScenario.launch(intent(QuickAction.CARDS))
        waitFor("Enter your PIN")
        absent("No cards yet")
        unlock()
        waitFor("No cards yet")
        scenario!!.onActivity { it.startActivity(intent(QuickAction.DOCUMENTS)) }
        waitFor("No documents yet")
    }
    @Test fun coldLockedAddNoteOpensCreationAfterPinUnlock() {
        scenario = ActivityScenario.launch(intent(QuickAction.ADD_NOTE))
        waitFor("Enter your PIN")
        absent("Add note")
        unlock()
        waitFor("Add note")
    }
    @Test fun restoreQuiescesVisibleRoomUiAndReturnsToPinGate() {
        scenario = ActivityScenario.launch(intent(QuickAction.CARDS))
        waitFor("Enter your PIN"); unlock(); waitFor("No cards yet")
        val done = java.util.concurrent.CountDownLatch(1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val original = app.finman.data.FinManDatabase.get(context)
        Thread {
            try {
                val bytes = app.finman.backup.BackupFiles.exportBytes(context, "synthetic-backup-passphrase")
                assertTrue("Snapshot export must not close active Room", original.isOpen)
                app.finman.backup.BackupFiles.importFrom(context, bytes, "synthetic-backup-passphrase")
            } catch (error: Throwable) { failure.set(error) }
            finally { done.countDown() }
        }.start()
        assertTrue("Restore completes without UI/query deadlock", done.await(45, java.util.concurrent.TimeUnit.SECONDS))
        failure.get()?.let { throw AssertionError("Visible-UI restore failed", it) }
        waitFor("Enter your PIN")
        absent("No cards yet")
    }

}
