package app.finman.autofill

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.finman.export.parseGenericCsv
import app.finman.security.FileVault
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class AutofillTrustTest {
    init {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun reset() { AutofillTrust.clear(context) }
    @Test fun approvalsAreBoundToPackageSignerOriginAndOneItem() {
        val origin = AutofillOrigin("com.example.browser", "signer-one", "shop.example")
        AutofillTrust.approve(context, origin, "card:1:123")
        assertTrue(AutofillTrust.approved(context, origin, "card:1:123"))
        assertFalse(AutofillTrust.approved(context, origin.copy(packageName = "com.example.impostor"), "card:1:123"))
        assertFalse(AutofillTrust.approved(context, origin.copy(signers = "signer-two"), "card:1:123"))
        assertFalse(AutofillTrust.approved(context, origin.copy(host = "evil.example"), "card:1:123"))
        assertFalse(AutofillTrust.approved(context, origin, "card:2:123"))
        AutofillTrust.clear(context)
        assertFalse(AutofillTrust.approved(context, origin, "card:1:123"))
    }
    @Test fun unresolvableRequesterFailsClosed() {
        assertNull(AutofillTrust.origin(context, "missing.app", "shop.example"))
        assertNull(AutofillTrust.origin(context, "", null))
    }
    @Test fun focusedFrameDoesNotMixWithOtherWebOrNativeFields() {
        fun field(host: String?, focus: Boolean = false) = DetectedField(View(context).autofillId,
            listOf(View.AUTOFILL_HINT_PASSWORD), 1, webDomain = host, focused = focus)
        val other = field("other.example"); val target = field("login.example", true)
        val same = field("LOGIN.EXAMPLE."); val native = field(null)
        assertEquals(listOf(target, same), fieldsForRequest(listOf(other, target, same, native)))
    }
    @Test fun invalidFrameDomainCannotFallBackToNativeOrigin() {
        val native = DetectedField(View(context).autofillId, listOf(View.AUTOFILL_HINT_PASSWORD), 1)
        val bad = native.copy(webDomain = "file:///tmp/not-a-website", focused = true)
        assertEquals(listOf(bad), fieldsForRequest(listOf(native, bad)))
    }
    @Test fun genericCsvAcceptsUtf8BomBeforeHeader() {
        val rows = parseGenericCsv("\uFEFFtype,title\r\nnote,Synthetic\r\n")
        assertEquals(1, rows.size)
    }
    @Test fun failedDocumentOpenLeavesNoPlaintextCacheDirectory() {
        val before = context.cacheDir.listFiles()?.map { it.name }?.toSet().orEmpty()
        try { FileVault.decryptToCache(context, "missing.enc", "synthetic.txt"); fail("must fail") }
        catch (_: java.io.FileNotFoundException) { }
        assertEquals(before, context.cacheDir.listFiles()?.map { it.name }?.toSet().orEmpty())
    }

    private fun installRequester(): AutofillOrigin {
        val info = android.content.pm.PackageInfo().apply {
            packageName = "com.example.browser"
            signingInfo = android.content.pm.SigningInfo().also {
                shadowOf(it).setSignatures(arrayOf(android.content.pm.Signature("01234567")))
            }
        }
        shadowOf(context.packageManager).installPackage(info)
        return AutofillTrust.origin(context, info.packageName, "shop.example")!!
    }
    @Test fun installedSigningIdentityIsReadAndPayloadTokenIsOneUse() {
        val origin = installRequester()
        val payload = AutofillSaveRequests.Request("Synthetic", "synthetic", "test-only", "shop.example", -1, origin)
        val token = AutofillSaveRequests.put(payload)
        assertNull(AutofillSaveRequests.take(context, "forged-token"))
        assertEquals(payload, AutofillSaveRequests.take(context, token))
        assertNull(AutofillSaveRequests.take(context, token))
        assertFalse(AutofillSaveRequests.valid(context, payload.copy(expires = 0)))
        assertFalse(AutofillSaveRequests.valid(context, payload.copy(epoch = -1)))
    }
    @Test fun updateNeedsOriginalItemScopeAndStillPresentApproval() {
        val origin = installRequester()
        val entry = app.finman.data.PasswordEntry(id = 7, title = "Synthetic", username = "synthetic", password = "old-test-only", url = "shop.example", createdAt = 123)
        val scope = "login:7:123:shop.example"
        val request = AutofillSaveRequests.Request("Synthetic", "synthetic", "new-test-only", "shop.example", 7, origin, updateScope = scope)
        assertFalse(AutofillSaveRequests.canUpdate(context, request, entry))
        AutofillTrust.approve(context, origin, scope)
        assertTrue(AutofillSaveRequests.canUpdate(context, request, entry))
        assertFalse(AutofillSaveRequests.canUpdate(context, request, entry.copy(createdAt = 124)))
        assertFalse(AutofillSaveRequests.canUpdate(context, request, entry.copy(url = "changed.example")))
        AutofillTrust.clear(context)
        assertFalse(AutofillSaveRequests.canUpdate(context, request, entry))
    }
    @Test fun unapprovedDatasetContainsNoValuesButApprovedPairCanFill() {
        val origin = installRequester()
        val id = View(context).autofillId
        val values = mapOf(id to android.view.autofill.AutofillValue.forText("synthetic-test-only"))
        val service = FinManAutofillService()
        fun data() = service.buildCredentialDataset(context, "Synthetic", values, null, origin, "login:1", "username and password")!!
        val valueField = android.service.autofill.Dataset::class.java.getDeclaredField("mFieldValues").apply { isAccessible = true }
        val authField = android.service.autofill.Dataset::class.java.getDeclaredField("mAuthentication").apply { isAccessible = true }
        val gated = data()
        assertTrue((valueField.get(gated) as List<*>).all { it == null })
        assertNotNull(authField.get(gated))
        AutofillTrust.approve(context, origin, "login:1")
        val approved = data()
        assertNotNull((valueField.get(approved) as List<*>).single())
        assertNull(authField.get(approved))
        val otherItem = service.buildCredentialDataset(context, "Synthetic", values, null, origin, "login:2", "password")!!
        assertTrue((valueField.get(otherItem) as List<*>).all { it == null })
    }
    @Test fun approvalPayloadIsConsumedBeforeActivityDestruction() {
        val origin = installRequester()
        val presentation = android.widget.RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
        val dataset = android.service.autofill.Dataset.Builder(presentation)
            .setValue(View(context).autofillId, android.view.autofill.AutofillValue.forText("synthetic-only")).build()
        val request = AutofillApprovals.Request(origin, "synthetic-item", "Synthetic", "password", dataset, android.os.SystemClock.elapsedRealtime() + 120_000)
        val token = AutofillApprovals.put(request)
        assertSame(request, AutofillApprovals.get(token))
        assertTrue(AutofillApprovals.consume(token, request))
        assertNull(AutofillApprovals.get(token))
        assertFalse(AutofillApprovals.consume(token, request))
    }
    @Test fun maintenancePixels() {
        org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        compose.setContent { FinManTheme { app.finman.backup.RestoreMaintenanceScreen(app.finman.backup.VaultRestoreGate.State.Working, {}) } }
        compose.waitForIdle()
        val file = File("build/outputs/roborazzi/restore_maintenance.png").apply { parentFile!!.mkdirs() }
        compose.onRoot().captureRoboImage(file.path)
        assertTrue(file.isFile)
    }
    @Test fun approvalLargeFontPixels() {
        org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 1.3f)) {
                FinManTheme { AutofillApprovalScreen("Synthetic card ••1234", "com.example.browser", "shop.example",
                    "card number, name, expiry and security code", null, {}, {}) }
            }
        }
        compose.waitForIdle()
        val file = File("build/outputs/roborazzi/autofill_approval_fontscale.png").apply { parentFile!!.mkdirs() }
        compose.onRoot().captureRoboImage(file.path)
        assertTrue(file.isFile)
    }
    @Test fun approvalPixels() {
        org.junit.Assume.assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        compose.setContent { FinManTheme { AutofillApprovalScreen("Synthetic card ••1234", "com.example.browser", "shop.example",
            "card number, name, expiry and security code", null, {}, {}) } }
        compose.waitForIdle()
        val file = File("build/outputs/roborazzi/autofill_approval.png").apply { parentFile!!.mkdirs() }
        compose.onRoot().captureRoboImage(file.path)
        assertTrue(file.isFile)
    }
}
