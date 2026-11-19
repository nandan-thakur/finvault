package app.finman.ui.home

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.PasswordEntry
import app.finman.ui.components.GroupedCard
import app.finman.ui.components.GroupedDivider
import app.finman.ui.components.SectionHeader
import app.finman.ui.docs.DocumentRow
import app.finman.ui.theme.FinManTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM screenshot tests for the redesigned Home and Vault surfaces: the
 * Home categories card + recently-added rows, the Vault categories
 * landing rows, and the calmed card/login/doc list rows. All content is
 * fictional; no database, no device, no vault data. Record with:
 *   ./gradlew :app:recordRoborazziDebug
 * PNGs land in app/build/outputs/roborazzi/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HomeAndVaultScreenshotTest {

    init {
        // Same release-variant host-activity registration as
        // SettingsScreenshotTest: never via the shipped manifest.
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context.packageManager).addActivityIfNotPresent(
            ComponentName(context.packageName, ComponentActivity::class.java.name),
        )
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    // ---- Home -----------------------------------------------------------

    @Test
    fun homeOverview_light() = homeOverview(dark = false)

    @Test
    fun homeOverview_dark() = homeOverview(dark = true)

    private fun homeOverview(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                // Paint the theme background like the app's root Surface;
                // without it the test root is transparent (white PNG) and
                // dark-theme text outside cards renders light-on-white.
                Surface(color = MaterialTheme.colorScheme.background) {
                Column {
                    SectionHeader(title = "Recently added")
                    Spacer(Modifier.height(8.dp))
                    HomeVaultRow(
                        item = RecentItem(1, "CARD", "HDFC Regalia", "Credit card •••• 1111", 1L, "4111111111111111", "Card number", null),
                        onOpen = {},
                    )
                    HomeVaultRow(
                        item = RecentItem(2, "PASSWORD", "Example Mail", "priya.sharma@example.in", 2L, "example-pass-123", "Password", null),
                        onOpen = {},
                    )
                    HomeVaultRow(
                        item = RecentItem(3, "DOC", "Lease agreement", "PDF • 2.4 MB", 3L, null, null, null),
                        onOpen = {},
                    )
                    Spacer(Modifier.height(24.dp))
                    SectionHeader(title = "Categories")
                    Spacer(Modifier.height(8.dp))
                    GroupedCard {
                        CategoryRow(Icons.Filled.CreditCard, "Credit Cards", 4, "card") {}
                        GroupedDivider(indent = 52.dp)
                        CategoryRow(Icons.Filled.Key, "Logins", 12, "login") {}
                        GroupedDivider(indent = 52.dp)
                        CategoryRow(Icons.Filled.Badge, "IDs", 3, "ID") {}
                        GroupedDivider(indent = 52.dp)
                        CategoryRow(Icons.Filled.Description, "Docs", 7, "doc") {}
                        GroupedDivider(indent = 52.dp)
                        CategoryRow(Icons.Filled.NoteAlt, "Notes", 5, "note") {}
                    }
                }
            }
        }
            }
        composeTestRule.captureVerified("home_overview_${if (dark) "dark" else "light"}")
    }

    // ---- Vault categories landing ---------------------------------------

    @Test
    fun vaultCategories_light() = vaultCategories(dark = false)

    @Test
    fun vaultCategories_dark() = vaultCategories(dark = true)

    private fun vaultCategories(dark: Boolean) {
        val cats = listOf(
            VaultCategory("Credit Cards", Icons.Filled.CreditCard, 4),
            VaultCategory("Logins", Icons.Filled.Key, 12),
            VaultCategory("IDs", Icons.Filled.Badge, 3),
            VaultCategory("Docs", Icons.Filled.Description, 7),
            VaultCategory("Notes", Icons.Filled.NoteAlt, 5),
        )
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                // Paint the theme background like the app's root Surface;
                // without it the test root is transparent (white PNG) and
                // dark-theme text outside cards renders light-on-white.
                Surface(color = MaterialTheme.colorScheme.background) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    SectionHeader(title = "Categories")
                    Spacer(Modifier.height(8.dp))
                    GroupedCard {
                        cats.forEachIndexed { index, cat ->
                            if (index > 0) GroupedDivider(indent = 56.dp)
                            VaultCategoryRowContent(category = cat)
                        }
                    }
                }
            }
        }
            }
        composeTestRule.captureVerified("vault_categories_${if (dark) "dark" else "light"}")
    }

    // ---- Calmed list rows ------------------------------------------------

    @Test
    fun vaultListRows_light() = vaultListRows(dark = false)

    @Test
    fun vaultListRows_dark() = vaultListRows(dark = true)

    private fun vaultListRows(dark: Boolean) {
        composeTestRule.setContent {
            FinManTheme(darkTheme = dark) {
                // Paint the theme background like the app's root Surface;
                // without it the test root is transparent (white PNG) and
                // dark-theme text outside cards renders light-on-white.
                Surface(color = MaterialTheme.colorScheme.background) {
                Column {
                    CardRow(
                        card = CardEntry(
                            id = 1, label = "HDFC Regalia",
                            holderName = "Priya Sharma",
                            number = "4111111111111111",
                            expiryMonth = 8, expiryYear = 2029,
                            cvv = "123",
                        ),
                        isFavourite = true,
                        onToggleFavourite = {},
                        onOpen = {},
                    )
                    LoginRow(
                        pw = PasswordEntry(
                            id = 2, title = "Example Mail",
                            username = "priya.sharma@example.in",
                            password = "example-pass-123",
                        ),
                        isFavourite = false,
                        onToggleFavourite = {},
                        onOpen = {},
                    )
                    DocumentRow(
                        doc = DocumentEntry(
                            id = 3, name = "Lease agreement",
                            category = "Housing", mimeType = "application/pdf",
                            sizeBytes = 2_516_582, storedName = "fictional-lease.enc",
                            ownerType = null, ownerId = null, createdAt = 3L,
                        ),
                        onOpen = {},
                        isFavourite = false,
                        onToggleFavourite = {},
                        onShare = {},
                        onSaveToFile = {},
                        onRename = {},
                        onDelete = {},
                    )
                }
            }
        }
            }
        composeTestRule.captureVerified("vault_list_rows_${if (dark) "dark" else "light"}")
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
        check(System.getProperty("roborazzi.test.record") == "true") {
            "Roborazzi record mode is OFF for this test JVM; run with " +
                "-Pfinvault.recordScreenshots=true or the recordRoborazzi task"
        }
        val path = "build/outputs/roborazzi/$name.png"
        onRoot().captureRoboImage(path)
        assertTrue(
            "screenshot was not recorded: ${File(path).absolutePath} (cwd=${System.getProperty("user.dir")})",
            File(path).isFile,
        )
    }
}
