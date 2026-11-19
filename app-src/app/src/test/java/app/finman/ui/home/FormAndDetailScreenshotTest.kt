package app.finman.ui.home

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.finman.data.DocumentEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.SectionHeader
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultSecretField
import app.finman.ui.components.VaultTextField
import app.finman.ui.docs.DocumentRow
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM screenshot tests for the redesigned form scaffold, record-detail
 * field pattern and documents list, all with fictional content on a
 * narrow (360dp) viewport to catch wrapping/truncation regressions.
 * Long values are deliberate. Record with:
 *   ./gradlew :app:recordRoborazziDebug
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class FormAndDetailScreenshotTest {

    init {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    // ---- Add/edit form (shared scaffold + rounded fields) ---------------

    @Test
    fun formCard_light() = formCard(dark = false)

    @Test
    fun formCard_dark() = formCard(dark = true)

    private fun formCard(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp)) {
                    EditFormScaffold(
                        title = "Add card",
                        dirty = false,
                        onBackRequest = {},
                        onSave = {},
                        saveLabel = "Save",
                    ) {
                        VaultTextField(
                            label = "Card nickname",
                            value = "HDFC Regalia Family Long Nickname",
                            onValueChange = {},
                        )
                        FieldSpacer()
                        VaultTextField(
                            label = "Name on card",
                            value = "Priya Sharma Venkataraman",
                            onValueChange = {},
                        )
                        FieldSpacer()
                        VaultSecretField(
                            label = "Card number",
                            value = "4111111111111111",
                            onValueChange = {},
                        )
                    }
                }
            }
        }
        composeTestRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/form_card_narrow_${if (dark) "dark" else "light"}.png",
        )
    }

    // ---- Record detail field pattern (one copy pattern, reveal guard) ---

    @Test
    fun detailCard_light() = detailCard(dark = false)

    @Test
    fun detailCard_dark() = detailCard(dark = true)

    private fun detailCard(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp)) {
                    Column {
                        Text(
                            "HDFC Regalia",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(12.dp))
                        SecretField("Card number", "4111111111111111", "•••• •••• •••• 1111")
                        Spacer(Modifier.height(8.dp))
                        SecretField("CVV", "123", "•••")
                        Spacer(Modifier.height(8.dp))
                        SecretField("PIN", "4321", "••••")
                        Spacer(Modifier.height(8.dp))
                        CopyableField("Name on card", "Priya Sharma Venkataraman")
                        Spacer(Modifier.height(8.dp))
                        CopyableField("Notes", "Family card shared with Amma; lounge access 12/year, international markup 2% + GST on foreign spends")
                    }
                }
            }
        }
        composeTestRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/detail_card_narrow_${if (dark) "dark" else "light"}.png",
        )
    }

    // ---- Documents: populated rows + empty state -------------------------

    @Test
    fun documentsPopulated_light() = documentsPopulated(dark = false)

    @Test
    fun documentsPopulated_dark() = documentsPopulated(dark = true)

    private fun documentsPopulated(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp)) {
                    Column {
                        SectionHeader(title = "Docs")
                        Spacer(Modifier.height(8.dp))
                        DocumentRow(
                            doc = DocumentEntry(
                                id = 1, name = "Lease agreement renewed final signed copy",
                                category = "Housing", mimeType = "application/pdf",
                                sizeBytes = 2_516_582, storedName = "fictional-lease.enc",
                                ownerType = null, ownerId = null, createdAt = 1L,
                            ),
                            onOpen = {},
                            isFavourite = true,
                            onToggleFavourite = {},
                            onShare = {}, onSaveToFile = {}, onRename = {}, onDelete = {},
                        )
                        DocumentRow(
                            doc = DocumentEntry(
                                id = 2, name = "Vaccination record Aarav",
                                category = "Medical", mimeType = "image/jpeg",
                                sizeBytes = 812_043, storedName = "fictional-vax.enc",
                                ownerType = null, ownerId = null, createdAt = 2L,
                            ),
                            onOpen = {},
                        )
                    }
                }
            }
        }
        composeTestRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/documents_narrow_${if (dark) "dark" else "light"}.png",
        )
    }

    @Test
    fun documentsEmpty_light() {
        composeTestRule.setContent {
            FinManTheme(darkTheme = false) {
                Box(Modifier.width(360.dp)) {
                    Column {
                        SectionHeader(title = "Docs")
                        EmptyListHint(
                            "No documents yet. Scan or add one from Home.",
                            Icons.Filled.Description,
                        )
                    }
                }
            }
        }
        composeTestRule.onRoot().captureRoboImage("build/outputs/roborazzi/documents_empty_light.png")
    }
}
