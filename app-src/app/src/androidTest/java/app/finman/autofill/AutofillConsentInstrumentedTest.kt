package app.finman.autofill

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.service.autofill.Dataset
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.finman.MainActivity
import app.finman.data.FinManDatabase
import app.finman.security.PinManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Native consent-result and save-handoff tests. These do not pretend to be a
 * Chrome/IME end-to-end test; synthetic forms still require device acceptance. */
@RunWith(AndroidJUnit4::class)
class AutofillConsentInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private var scenario: ActivityScenario<*>? = null
    @Before fun setup() {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        AutofillTrust.clear(context)
        PinManager.setPin(context, "1234")
        AutofillSession.refresh(context)
    }
    @After fun cleanup() {
        scenario?.close()
        AutofillTrust.clear(context)
        PinManager.clearPin(context)
        AutofillSession.invalidate(context)
    }
    private fun find(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
        for (i in 0 until node.childCount) find(node.getChild(i), text)?.let { return it }
        return null
    }
    private fun waitFor(text: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            find(instrumentation.uiAutomation.rootInActiveWindow, text)?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("Missing consent/save UI: $text")
    }
    private fun click(text: String) {
        var node: AccessibilityNodeInfo? = waitFor(text)
        while (node != null && !node.isClickable) node = node.parent
        assertTrue(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
        instrumentation.waitForIdleSync()
    }
    private fun approval(remember: Boolean) {
        val origin = AutofillTrust.origin(context, context.packageName, "synthetic.example")!!
        lateinit var view: View
        instrumentation.runOnMainSync { view = View(context) }
        val presentation = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
        val dataset = Dataset.Builder(presentation).setValue(view.autofillId, AutofillValue.forText("synthetic-only")).build()
        val token = AutofillApprovals.put(AutofillApprovals.Request(origin, "native-test-item", "Synthetic consent item",
            "username and password", dataset, SystemClock.elapsedRealtime() + 120_000))
        val intent = Intent(context, AutofillApprovalActivity::class.java).setData(Uri.parse("finvault://autofill-approval/$token"))
        val consent = ActivityScenario.launchActivityForResult<AutofillApprovalActivity>(intent)
        scenario = consent
        waitFor("Check before filling")
        waitFor(context.packageName)
        click(if (remember) "Remember this pairing and fill" else "Fill once")
        assertEquals(Activity.RESULT_OK, consent.result.resultCode)
        val result = consent.result.resultData?.getParcelableExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, Dataset::class.java)
        assertNotNull("Framework-compatible native Dataset result", result)
        assertEquals(remember, AutofillTrust.approved(context, origin, "native-test-item"))
        assertFalse(AutofillTrust.approved(context, origin.copy(host = "other.example"), "native-test-item"))
        assertNull("Completed approval cannot be replayed", AutofillApprovals.get(token))
    }
    @Test fun fillOnceReturnsNativeDatasetWithoutRemembering() { approval(false) }
    @Test fun rememberingPinsOneExactOriginAndItem() { approval(true) }
    @Test fun validSaveHandoffRequiresPinAndExplicitConfirmation() {
        val origin = AutofillTrust.origin(context, context.packageName, null)!!
        val username = "synthetic-native-save"
        val dao = FinManDatabase.get(context).vaultDao()
        runBlocking { dao.getAllPasswords().filter { it.username == username }.forEach { dao.deletePassword(it.id) } }
        val token = AutofillSaveRequests.put(AutofillSaveRequests.Request("Native save fixture", username, "synthetic-only",
            context.packageName, -1L, origin))
        scenario = ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).putExtra(EXTRA_SAVE_TOKEN, token))
        waitFor("Enter your PIN")
        assertTrue(runBlocking { dao.getAllPasswords().none { it.username == username } })
        listOf("1", "2", "3", "4").forEach(::click)
        waitFor("Save this login?")
        assertTrue(runBlocking { dao.getAllPasswords().none { it.username == username } })
        click("Save")
        val deadline = SystemClock.uptimeMillis() + 15_000
        var saved = false
        while (!saved && SystemClock.uptimeMillis() < deadline) {
            saved = runBlocking { FinManDatabase.get(context).vaultDao().getAllPasswords().any { it.username == username && it.password == "synthetic-only" } }
            if (!saved) SystemClock.sleep(100)
        }
        assertTrue("Native save must finish only after confirmation", saved)
        assertNull("Save handle is one-use", AutofillSaveRequests.take(context, token))
    }
}
