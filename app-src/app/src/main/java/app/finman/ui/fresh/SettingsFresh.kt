package app.finman.ui.fresh

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.finman.autofill.AutofillSession
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.AutoBackupConfig
import app.finman.backup.AutoBackupWorker
import app.finman.backup.BackupFiles
import app.finman.backup.BackupStatus
import app.finman.data.FinManDatabase
import app.finman.security.AutoBackupKey
import app.finman.security.PinManager
import app.finman.ui.backup.BackupSection
import app.finman.ui.settings.CsvExportSection
import app.finman.ui.settings.ImportSection
import app.finman.ui.theme.FinMonoFamily
import app.finman.ui.theme.FinSpacing
import app.finman.ui.theme.ThemeAccent
import app.finman.ui.theme.ThemeMode
import app.finman.ui.theme.ThemePrefs
import app.finman.ui.theme.isEffectivelyDark
import app.finman.ui.theme.nudgeText
import app.finman.ui.theme.themeAccentColor
import app.finman.util.ClipboardClearPrefs
import app.finman.util.JankTracker
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Drill-in route keys, shared with the Home shell's nested NavHost. */
object SettingsDestinations {
    const val SECURITY = "settings/security"
    const val AUTOFILL = "settings/autofill"
    const val APPEARANCE = "settings/appearance"
    const val VAULT_DATA = "settings/backup"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val ABOUT = "settings/about"
}

@Composable
private fun OnResumeEffect(onResume: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

private fun formatBackupDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

private fun isFingerprintEnrolled(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

private fun openBiometricEnrol(context: Context) {
    val enrol = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
        putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_STRONG)
    }
    try {
        context.startActivity(enrol)
    } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    }
}

@Composable
private fun SettingsScrollPage(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().screenBg()) {
        BackTopBar(onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FinSpacing.lg),
        ) {
            ScreenHeader(title = title, subtitle = subtitle)
            Spacer(Modifier.height(FinSpacing.lg))
            content()
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun DestinationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    subtitleAmber: Boolean = false,
    onClick: () -> Unit,
) {
    ItemRow(
        onClick = onClick,
        leading = { IconTile(icon) },
        title = { RowTitle(title) },
        subtitle = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (subtitleAmber) nudgeText() else ink2(),
            )
        },
        trailing = {
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2())
        },
    )
}

@Composable
private fun InfoNote(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(fill())
            .padding(FinSpacing.lg),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.Shield,
            contentDescription = null,
            tint = ink2(),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(FinSpacing.md))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = ink2())
    }
}

@Composable
private fun LockNowButton(onLock: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(cardBg())
            .border(1.dp, emerald(), RoundedCornerShape(28.dp))
            .clickable(onClick = onLock),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = emerald())
        Spacer(Modifier.width(FinSpacing.md))
        Text(
            "Lock now",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = emerald(),
        )
    }
}

/** Bottom sheet radio list for a Long-valued setting. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LongOptionsSheet(
    title: String,
    options: List<Pair<Long, String>>,
    current: Long,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = ink())
            Spacer(Modifier.height(12.dp))
            options.forEach { (value, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPick(value); onDismiss() }
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = ink(),
                    )
                    if (value == current) {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Selected",
                            tint = emerald(),
                        )
                    }
                }
            }
        }
    }
}

/* ================= Landing ================= */

@Composable
fun SettingsLandingFresh(
    onOpenSection: (String) -> Unit,
    onLock: () -> Unit,
) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    val cards by db.vaultDao().observeCards().collectAsState(initial = emptyList())
    val passwords by db.vaultDao().observePasswords().collectAsState(initial = emptyList())
    val ids by db.vaultDao().observeIds().collectAsState(initial = emptyList())
    val docs by db.documentDao().observeAll().collectAsState(initial = emptyList())
    val notes by db.vaultDao().observeNotes().collectAsState(initial = emptyList())

    var fingerprintEnrolled by remember { mutableStateOf(isFingerprintEnrolled(context)) }
    var pinSet by remember { mutableStateOf(PinManager.isPinSet(context)) }
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var lastBackup by remember { mutableStateOf(BackupStatus.getLastBackupAt(context)) }
    val themeSettings by ThemePrefs.flow(context).collectAsState()
    OnResumeEffect {
        fingerprintEnrolled = isFingerprintEnrolled(context)
        pinSet = PinManager.isPinSet(context)
        autofillOn = isAutofillEnabled(context)
        lastBackup = BackupStatus.getLastBackupAt(context)
    }

    val totalItems = cards.size + passwords.size + ids.size + notes.size + docs.size
    val modeLabel = when (themeSettings.mode) {
        ThemeMode.SYSTEM -> "System"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
        ThemeMode.DEEP_BLACK -> "Deep black"
    }
    val accentLabel = themeSettings.accent.name.lowercase()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FinSpacing.lg),
    ) {
        ScreenHeader(title = "Settings")
        Spacer(Modifier.height(FinSpacing.lg))

        ListCard {
            DestinationRow(
                icon = Icons.Filled.Shield,
                title = "$totalItems items in your vault",
                subtitle = if (lastBackup > 0) "Last backup ${formatBackupDate(lastBackup)}" else "Never backed up",
                subtitleAmber = lastBackup <= 0L,
                onClick = { onOpenSection(SettingsDestinations.VAULT_DATA) },
            )
        }

        SectionTitle("Preferences", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            DestinationRow(
                icon = Icons.Filled.Fingerprint,
                title = "Security",
                subtitle = (if (fingerprintEnrolled) "Fingerprint on" else "Fingerprint off") +
                    (if (pinSet) " · PIN set" else " · no PIN set"),
                onClick = { onOpenSection(SettingsDestinations.SECURITY) },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Filled.Key,
                title = "Autofill",
                subtitle = if (autofillOn) "On" else "Off",
                onClick = { onOpenSection(SettingsDestinations.AUTOFILL) },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Filled.Palette,
                title = "Appearance",
                subtitle = "$modeLabel · $accentLabel accent",
                onClick = { onOpenSection(SettingsDestinations.APPEARANCE) },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Outlined.Home,
                title = "Home",
                subtitle = "Choose and order sections",
                onClick = { onOpenSection("customize_home") },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Outlined.Home,
                title = "Home-screen widgets",
                subtitle = "Customize each shortcut strip",
                onClick = { onOpenSection("settings/widgets") },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Filled.Save,
                title = "Vault & data",
                subtitle = if (lastBackup > 0) "Backed up ${formatBackupDate(lastBackup)}" else "Backup & restore",
                subtitleAmber = lastBackup <= 0L,
                onClick = { onOpenSection(SettingsDestinations.VAULT_DATA) },
            )
        }

        SectionTitle("App", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            DestinationRow(
                icon = Icons.Filled.Timer,
                title = "Diagnostics",
                subtitle = "Smoothness counters",
                onClick = { onOpenSection(SettingsDestinations.DIAGNOSTICS) },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Filled.Info,
                title = "About",
                subtitle = "FinVault ${appVersionName(context)}",
                onClick = { onOpenSection(SettingsDestinations.ABOUT) },
            )
        }
        Spacer(Modifier.height(96.dp))
    }
}

private fun appVersionName(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

private fun appVersionCode(context: Context): Long =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrDefault(0L)

/* ================= Security ================= */

@Composable
fun SecurityScreenFresh(onBack: () -> Unit, onLock: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    var fingerprintEnrolled by remember { mutableStateOf(isFingerprintEnrolled(context)) }
    var pinSet by remember { mutableStateOf(PinManager.isPinSet(context)) }
    var pinFlow by remember { mutableStateOf<PinFlow?>(null) }
    var pinManageOpen by remember { mutableStateOf(false) }
    var lockTimeout by remember { mutableStateOf(LockPolicy.getTimeoutMs(context)) }
    var lockSheetOpen by remember { mutableStateOf(false) }
    var clearDelay by remember { mutableStateOf(ClipboardClearPrefs.clearDelayMs(context)) }
    var clearSheetOpen by remember { mutableStateOf(false) }
    var screenshotsAllowed by remember { mutableStateOf(ScreenshotPolicy.isAllowed(context)) }
    var screenshotConfirm by remember { mutableStateOf(false) }
    OnResumeEffect {
        fingerprintEnrolled = isFingerprintEnrolled(context)
        pinSet = PinManager.isPinSet(context)
        lockTimeout = LockPolicy.getTimeoutMs(context)
        clearDelay = ClipboardClearPrefs.clearDelayMs(context)
    }

    SettingsScrollPage(title = "Security", onBack = onBack) {
        ListCard {
            ItemRow(
                onClick = null,
                title = { RowTitle("Fingerprint unlock") },
                subtitle = {
                    RowSubtitle(if (fingerprintEnrolled) "Unlock without a PIN" else "Not set up on this phone")
                },
                trailing = {
                    FreshSwitch(checked = fingerprintEnrolled, onCheckedChange = { openBiometricEnrol(context) })
                },
            )
            RowDivider()
            ItemRow(
                onClick = { if (pinSet) pinManageOpen = true else pinFlow = PinFlow.SETUP },
                title = { RowTitle("Backup PIN") },
                subtitle = {
                    Text(
                        if (pinSet) "PIN is set" else "Not set. Recommended.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (pinSet) ink2() else nudgeText(),
                    )
                },
                trailing = {
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2())
                },
            )
            RowDivider()
            ItemRow(
                onClick = { lockSheetOpen = true },
                title = { RowTitle("Auto-lock") },
                subtitle = { RowSubtitle("Lock when you leave the app") },
                trailing = {
                    Text(
                        LockPolicy.labelFor(lockTimeout),
                        style = MaterialTheme.typography.titleMedium,
                        color = ink2(),
                    )
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2())
                },
            )
            RowDivider()
            ItemRow(
                onClick = { clearSheetOpen = true },
                title = { RowTitle("Clipboard clearing") },
                subtitle = {
                    RowSubtitle(
                        if (clearDelay == -1L) "Copied secrets stay until you clear them"
                        else "Copied secrets clear after ${ClipboardClearPrefs.labelFor(clearDelay).lowercase()}",
                    )
                },
                trailing = {
                    FreshSwitch(
                        checked = clearDelay != -1L,
                        onCheckedChange = { on ->
                            ClipboardClearPrefs.setClearDelayMs(context, if (on) 30_000L else -1L)
                            clearDelay = ClipboardClearPrefs.clearDelayMs(context)
                        },
                    )
                },
            )
            RowDivider()
            ItemRow(
                onClick = null,
                title = { RowTitle("Allow screenshots") },
                subtitle = {
                    RowSubtitle(
                        "Off by default. When on, screenshots, screen recordings and the recent-apps preview can capture vault content.",
                    )
                },
                trailing = {
                    FreshSwitch(
                        checked = screenshotsAllowed,
                        onCheckedChange = { on ->
                            if (on) {
                                screenshotConfirm = true
                            } else {
                                ScreenshotPolicy.setAllowed(context, false)
                                activity?.let { ScreenshotPolicy.applyTo(it) }
                                screenshotsAllowed = ScreenshotPolicy.isAllowed(context)
                            }
                        },
                    )
                },
            )
        }

        SectionTitle("Automatic backup", modifier = Modifier.padding(top = FinSpacing.xl))
        AutoBackupSecuritySection()

        SectionTitle("Session", modifier = Modifier.padding(top = FinSpacing.xl))
        LockNowButton(onLock = onLock)
        Spacer(Modifier.height(FinSpacing.lg))
        InfoNote("Locking returns you to the unlock screen. Your vault never leaves this phone.")
    }

    if (screenshotConfirm) {
        AlertDialog(
            onDismissRequest = { screenshotConfirm = false },
            title = { Text("Allow screenshots?") },
            text = {
                Text(
                    "While on, screenshots, screen recordings and the recent-apps preview can capture card numbers, documents and other vault content. Turn it off again when you are done.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ScreenshotPolicy.setAllowed(context, true)
                    activity?.let { ScreenshotPolicy.applyTo(it) }
                    screenshotsAllowed = ScreenshotPolicy.isAllowed(context)
                    screenshotConfirm = false
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { screenshotConfirm = false }) { Text("Keep blocked") }
            },
        )
    }

    pinFlow?.let { flow ->
        PinSheet(
            flow = flow,
            onDismiss = { pinFlow = null },
            onChanged = { pinSet = PinManager.isPinSet(context) },
        )
    }
    if (pinManageOpen) {
        AlertDialog(
            onDismissRequest = { pinManageOpen = false },
            title = { Text("Backup PIN") },
            text = { Text("A PIN is set for this vault.") },
            confirmButton = {
                TextButton(onClick = { pinManageOpen = false; pinFlow = PinFlow.CHANGE }) { Text("Change") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pinManageOpen = false; pinFlow = PinFlow.REMOVE }) { Text("Remove") }
                    TextButton(onClick = { pinManageOpen = false }) { Text("Cancel") }
                }
            },
        )
    }
    if (lockSheetOpen) {
        LongOptionsSheet(
            title = "Auto-lock",
            options = LockPolicy.OPTIONS,
            current = lockTimeout,
            onPick = { LockPolicy.setTimeoutMs(context, it); lockTimeout = it },
            onDismiss = { lockSheetOpen = false },
        )
    }
    if (clearSheetOpen) {
        LongOptionsSheet(
            title = "Clear clipboard after",
            options = ClipboardClearPrefs.OPTIONS,
            current = clearDelay,
            onPick = { ClipboardClearPrefs.setClearDelayMs(context, it); clearDelay = it },
            onDismiss = { clearSheetOpen = false },
        )
    }
}

/* ================= Autofill ================= */

@Composable
fun AutofillScreenFresh(onBack: () -> Unit) {
    val context = LocalContext.current
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var savePromptEnabled by remember { mutableStateOf(AutofillSession.isSavePromptEnabled(context)) }
    var autofillWindow by remember { mutableStateOf(AutofillSession.windowMs(context)) }
    var windowSheetOpen by remember { mutableStateOf(false) }
    var forgetApprovals by remember { mutableStateOf(false) }
    var approvalMessage by remember { mutableStateOf<String?>(null) }
    OnResumeEffect {
        autofillOn = isAutofillEnabled(context)
        savePromptEnabled = AutofillSession.isSavePromptEnabled(context)
        autofillWindow = AutofillSession.windowMs(context)
    }

    SettingsScrollPage(
        title = "Autofill",
        onBack = onBack,
        subtitle = "Fill logins and cards into other apps",
    ) {
        ListCard {
            ItemRow(
                onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                        .setData(Uri.parse("package:${context.packageName}"))
                    context.startActivity(intent)
                },
                title = { RowTitle("Autofill service") },
                subtitle = {
                    RowSubtitle(if (autofillOn) "On. Fills logins and cards." else "Off. Enable in Android settings.")
                },
                trailing = {
                    EmeraldTextAction(if (autofillOn) "Change" else "Enable") {
                        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                            .setData(Uri.parse("package:${context.packageName}"))
                        context.startActivity(intent)
                    }
                },
            )
            RowDivider()
            ItemRow(
                onClick = null,
                title = { RowTitle("Ask to save new logins") },
                subtitle = { RowSubtitle("Offer to store credentials you use") },
                trailing = {
                    FreshSwitch(
                        checked = savePromptEnabled,
                        onCheckedChange = {
                            AutofillSession.setSavePromptEnabled(context, it)
                            savePromptEnabled = it
                        },
                    )
                },
            )
            RowDivider()
            ItemRow(
                onClick = { windowSheetOpen = true },
                title = { RowTitle("Trusted session") },
                subtitle = { RowSubtitle("Fill without unlocking again") },
                trailing = {
                    Text(
                        AutofillSession.labelFor(autofillWindow),
                        style = MaterialTheme.typography.titleMedium,
                        color = ink2(),
                    )
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2())
                },
            )
            RowDivider()
            ItemRow(onClick = { forgetApprovals = true },
                title = { RowTitle("Forget autofill approvals") },
                subtitle = { RowSubtitle(approvalMessage ?: "Ask again before filling a saved app or website pairing") },
                trailing = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2()) })
        }
    }

    if (forgetApprovals) {
        AlertDialog(onDismissRequest = { forgetApprovals = false },
            title = { Text("Forget autofill approvals?") },
            text = { Text("Saved logins and cards are kept. You will confirm their app and website pairing the next time you fill.") },
            confirmButton = { TextButton(onClick = {
                approvalMessage = runCatching { app.finman.autofill.AutofillTrust.clear(context); "Autofill approvals cleared." }
                    .getOrElse { "Could not clear approvals. Try again." }
                forgetApprovals = false
            }) { Text("Forget approvals") } },
            dismissButton = { TextButton(onClick = { forgetApprovals = false }) { Text("Cancel") } })
    }

    if (windowSheetOpen) {
        LongOptionsSheet(
            title = "Trusted session",
            options = AutofillSession.WINDOW_OPTIONS,
            current = autofillWindow,
            onPick = { AutofillSession.setWindowMs(context, it); autofillWindow = it },
            onDismiss = { windowSheetOpen = false },
        )
    }
}

/* ================= Appearance ================= */

@Composable
fun AppearanceScreenFresh(onBack: () -> Unit) {
    val context = LocalContext.current
    val themeSettings by ThemePrefs.flow(context).collectAsState()
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = themeSettings.mode.isEffectivelyDark(systemDark)
    val followSystem = themeSettings.mode == ThemeMode.SYSTEM

    SettingsScrollPage(title = "Appearance", onBack = onBack) {
        SectionTitle("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(FinSpacing.md)) {
            listOf(
                ThemeMode.LIGHT to "Light",
                ThemeMode.DARK to "Dark",
                ThemeMode.DEEP_BLACK to "Deep black",
            ).forEach { (mode, label) ->
                val selected = themeSettings.mode == mode
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg())
                        .border(
                            2.dp,
                            if (selected) emerald() else hairline(),
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { ThemePrefs.setMode(context, mode) }
                        .padding(FinSpacing.md),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when (mode) {
                                    ThemeMode.LIGHT -> Color(0xFFFBFBF8)
                                    ThemeMode.DARK -> Color(0xFF23261E)
                                    ThemeMode.DEEP_BLACK -> Color(0xFF000000)
                                    ThemeMode.SYSTEM -> Color(0xFFFBFBF8)
                                },
                            )
                            .border(1.dp, hairline(), RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.height(FinSpacing.sm))
                    Text(
                        (if (selected) "✓ " else "") + label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ink(),
                    )
                }
            }
        }

        SectionTitle("Accent", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FinSpacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ThemeAccent.entries.forEach { accent ->
                    val selected = themeSettings.accent == accent
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(themeAccentColor(accent, effectiveDark))
                            .border(
                                width = if (selected) 3.dp else 0.dp,
                                color = if (selected) ink() else Color.Transparent,
                                shape = CircleShape,
                            )
                            .clickable { ThemePrefs.setAccent(context, accent) },
                    )
                }
            }
        }

        SectionTitle("Follow system", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            ItemRow(
                onClick = null,
                title = { RowTitle("Match Android light / dark") },
                subtitle = { RowSubtitle("While on, the theme picks itself") },
                trailing = {
                    FreshSwitch(
                        checked = followSystem,
                        onCheckedChange = { on ->
                            ThemePrefs.setMode(context, if (on) ThemeMode.SYSTEM else ThemeMode.LIGHT)
                        },
                    )
                },
            )
        }
    }
}

/* ================= Vault & data ================= */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultDataScreenFresh(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lastBackup by remember { mutableStateOf(BackupStatus.getLastBackupAt(context)) }
    var showExportSheet by remember { mutableStateOf(false) }
    var importWarnUri by remember { mutableStateOf<Uri?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var nudgeDismissed by remember { mutableStateOf(false) }
    OnResumeEffect { lastBackup = BackupStatus.getLastBackupAt(context) }

    var exportPass by remember { mutableStateOf("") }
    var exportConfirm by remember { mutableStateOf("") }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pass = exportPass
        exportPass = ""
        exportConfirm = ""
        if (uri == null || pass.isEmpty()) return@rememberLauncherForActivityResult
        working = true
        scope.launch(Dispatchers.IO) {
            val result = try {
                BackupFiles.exportTo(context, uri, pass)
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
            withContext(Dispatchers.Main) {
                working = false
                status = result
                lastBackup = BackupStatus.getLastBackupAt(context)
            }
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) importWarnUri = uri }

    SettingsScrollPage(title = "Vault & data", onBack = onBack) {
        if (lastBackup <= 0L && !nudgeDismissed) {
            NudgeCard(
                icon = Icons.Filled.Save,
                title = "Never backed up",
                body = "Your vault lives only on this phone. Export an encrypted backup so a lost phone doesn't mean lost data.",
                actionLabel = "Export now",
                onAction = { showExportSheet = true },
                onDismiss = { nudgeDismissed = true },
            )
            Spacer(Modifier.height(FinSpacing.lg))
        }

        SectionTitle("Backup")
        ListCard {
            DestinationRow(
                icon = Icons.Filled.Save,
                title = "Export encrypted backup",
                subtitle = "Protected by a passphrase you choose",
                onClick = { showExportSheet = true },
            )
            RowDivider()
            DestinationRow(
                icon = Icons.Filled.Key,
                title = "Import backup",
                subtitle = "Restore from a FinVault backup file",
                onClick = { importPicker.launch("*/*") },
            )
        }
        if (working) {
            Spacer(Modifier.height(FinSpacing.md))
            CircularProgressIndicator(color = emerald())
        }
        status?.let {
            Spacer(Modifier.height(FinSpacing.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = ink2())
        }

        SectionTitle("Document checks", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            Column(Modifier.padding(FinSpacing.lg)) { DocumentChecksSection() }
        }

        SectionTitle("Drive backup (optional)", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            Column(Modifier.padding(FinSpacing.lg)) { BackupSection(showStatus = false) }
        }

        SectionTitle("From another app", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            Column(Modifier.padding(FinSpacing.lg)) { ImportSection() }
        }

        SectionTitle("To another app", modifier = Modifier.padding(top = FinSpacing.xl))
        ListCard {
            Column(Modifier.padding(FinSpacing.lg)) { CsvExportSection() }
        }
    }

    if (showExportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                Text("Export encrypted backup", style = MaterialTheme.typography.titleLarge, color = ink())
                Spacer(Modifier.height(4.dp))
                Text(
                    "Choose a passphrase. You will need it to restore. FinVault cannot recover it for you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ink2(),
                )
                Spacer(Modifier.height(FinSpacing.lg))
                FieldLabel("Passphrase")
                FreshField(
                    value = exportPass,
                    onValueChange = { exportPass = it },
                    placeholder = "At least 8 characters",
                    secret = true,
                )
                Spacer(Modifier.height(FinSpacing.md))
                FieldLabel("Confirm passphrase")
                FreshField(
                    value = exportConfirm,
                    onValueChange = { exportConfirm = it },
                    placeholder = "Repeat the passphrase",
                    secret = true,
                )
                if (exportConfirm.isNotEmpty() && exportPass != exportConfirm) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Passphrases don't match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(FinSpacing.xl))
                PrimaryButton(
                    text = "Export file",
                    enabled = exportPass.length >= 8 && exportPass == exportConfirm,
                    onClick = {
                        showExportSheet = false
                        exportPicker.launch("finvault-backup.fvbak")
                    },
                )
            }
        }
    }

    importWarnUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { importWarnUri = null },
            title = { Text("Restore will overwrite") },
            text = {
                Text(
                    "The current vault on this phone will be replaced by the backup. " +
                        "A safety copy is kept as finman.db.pre-restore.",
                )
            },
            confirmButton = {
                // Hand the uri to importUri BEFORE clearing importWarnUri: the
                // sheet lives outside this let block now, so nulling the warn
                // state here must not destroy it (regression: Continue used to
                // collapse both together and the restore flow silently died).
                TextButton(onClick = { importUri = uri; importWarnUri = null }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { importWarnUri = null }) { Text("Cancel") }
            },
        )
    }

    // Kept outside importWarnUri?.let: the passphrase sheet must survive the
    // warning dialog closing, otherwise Continue can never reach Restore.
    importUri?.let { uri ->
        ImportPassphraseSheet(
            uri = uri,
            onDone = { result, restart ->
                importUri = null
                status = result
                lastBackup = BackupStatus.getLastBackupAt(context)
                if (restart) {
                    // The Room instance still points at the replaced DB file;
                    // a cold restart reopens the restored vault cleanly.
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        relaunchApp(context)
                    }, 1200)
                }
            },
            onDismiss = { importUri = null },
        )
    }
}

/** Cold restart after a restore so every screen re-reads the swapped vault. */
private fun relaunchApp(context: android.content.Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
    intent?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    if (intent != null) context.startActivity(intent)
    Runtime.getRuntime().exit(0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportPassphraseSheet(
    uri: Uri,
    onDone: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("Import backup", style = MaterialTheme.typography.titleLarge, color = ink())
            Spacer(Modifier.height(4.dp))
            Text(
                "Enter the passphrase you chose when exporting.",
                style = MaterialTheme.typography.bodyMedium,
                color = ink2(),
            )
            Spacer(Modifier.height(FinSpacing.lg))
            FieldLabel("Passphrase")
            FreshField(
                value = pass,
                onValueChange = { pass = it },
                placeholder = "Backup passphrase",
                secret = true,
            )
            Spacer(Modifier.height(FinSpacing.xl))
            PrimaryButton(
                text = if (working) "Restoring…" else "Restore",
                enabled = pass.isNotEmpty() && !working,
                onClick = {
                    working = true
                    scope.launch(Dispatchers.IO) {
                        var restart = false
                        val result = try {
                            val outcome = BackupFiles.importFromUri(context, uri, pass)
                            restart = outcome.restartRequired
                            outcome.message
                        } catch (e: Exception) {
                            e.message ?: "Restore failed."
                        }
                        withContext(Dispatchers.Main) { onDone(result, restart) }
                    }
                },
            )
        }
    }
}

/* ================= Diagnostics ================= */

@Composable
fun DiagnosticsScreenFresh(onBack: () -> Unit) {
    var total by remember { mutableStateOf(JankTracker.totalFrames) }
    var janky by remember { mutableStateOf(JankTracker.jankyFrames) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            total = JankTracker.totalFrames
            janky = JankTracker.jankyFrames
        }
    }
    val pct = if (total > 0) "%.1f%%".format(100.0 * janky / total) else "0.0%"

    SettingsScrollPage(
        title = "Diagnostics",
        onBack = onBack,
        subtitle = "Smoothness on this phone. Nothing here ever leaves it.",
    ) {
        SectionTitle("Since app start or last reset")
        ListCard {
            ItemRow(
                onClick = null,
                title = { RowTitle("Frames rendered") },
                trailing = { Text("%,d".format(total), style = MaterialTheme.typography.titleMedium, color = ink2()) },
            )
            RowDivider()
            ItemRow(
                onClick = null,
                title = { RowTitle("Janky frames") },
                trailing = { Text("$janky · $pct", style = MaterialTheme.typography.titleMedium, color = ink2()) },
            )
        }
        Spacer(Modifier.height(FinSpacing.lg))
        LockNowStyleAction(text = "Reset counters", onClick = { JankTracker.reset(); total = 0L; janky = 0L })
        Spacer(Modifier.height(FinSpacing.lg))
        InfoNote("Diagnostics count frames only. They never record what is in your vault.")
    }
}

@Composable
private fun LockNowStyleAction(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(cardBg())
            .border(1.dp, emerald(), RoundedCornerShape(28.dp))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = emerald(),
        )
    }
}

/* ================= About ================= */

@Composable
fun AboutScreenFresh(onBack: () -> Unit, onLock: () -> Unit) {
    val context = LocalContext.current
    var showWhatsNew by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }

    SettingsScrollPage(title = "About", onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(FinSpacing.xl))
            BrandMark(size = 72.dp)
            Spacer(Modifier.height(FinSpacing.md))
            Text(
                "FinVault",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = ink(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${appVersionName(context)} (${appVersionCode(context)})",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FinMonoFamily,
                color = ink2(),
            )
            Spacer(Modifier.height(FinSpacing.xl))
        }

        SectionTitle("App")
        ListCard {
            ItemRow(
                onClick = { showWhatsNew = true },
                title = { RowTitle("What's new") },
                trailing = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2()) },
            )
            RowDivider()
            ItemRow(
                onClick = { showLicences = true },
                title = { RowTitle("Open source licences") },
                trailing = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2()) },
            )
        }
        Spacer(Modifier.height(FinSpacing.lg))
        LockNowButton(onLock = onLock)
    }

    if (showWhatsNew) {
        AlertDialog(
            onDismissRequest = { showWhatsNew = false },
            title = { Text("What's new") },
            text = {
                Text(
                    "A fresh design throughout: warm paper theme, a Home you can " +
                        "customise, a local Profile page, faster vault browsing with " +
                        "card filters, and clearer detail screens. Security is unchanged: " +
                        "your vault stays encrypted on this phone.",
                )
            },
            confirmButton = { TextButton(onClick = { showWhatsNew = false }) { Text("Close") } },
        )
    }
    if (showLicences) {
        AlertDialog(
            onDismissRequest = { showLicences = false },
            title = { Text("Open source licences") },
            text = {
                Text(
                    "FinVault builds on open source software, including: " +
                        "Android Jetpack (Compose, Room, Biometric, Security), SQLCipher for Android, " +
                        "BouncyCastle (Argon2id), Kotlin coroutines, and Material icons. " +
                        "Instrument Sans and IBM Plex Mono are used under the SIL Open Font License.",
                )
            },
            confirmButton = { TextButton(onClick = { showLicences = false }) { Text("Close") } },
        )
    }
}


/* ================= Automatic backup ================= */

private enum class KeyStep { NONE, SHOW }

@Composable
internal fun AutoBackupSecuritySection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(AutoBackupConfig.get(context)) }
    var keyReady by remember { mutableStateOf(AutoBackupKey.exists(context)) }
    var lastSuccess by remember { mutableStateOf(AutoBackupConfig.lastSuccess(context)) }
    var lastFailure by remember { mutableStateOf(AutoBackupConfig.lastFailure(context)) }
    var keyStep by remember { mutableStateOf(KeyStep.NONE) }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var savedConfirmed by remember { mutableStateOf(false) }
    var enableAfterKey by remember { mutableStateOf(false) }
    var freqDialog by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        config = AutoBackupConfig.get(context)
        keyReady = AutoBackupKey.exists(context)
        lastSuccess = AutoBackupConfig.lastSuccess(context)
        lastFailure = AutoBackupConfig.lastFailure(context)
    }
    OnResumeEffect { refresh() }

    fun startKeyStep(thenEnable: Boolean) {
        pendingKey = AutoBackupKey.generate()
        savedConfirmed = false
        enableAfterKey = thenEnable
        keyStep = KeyStep.SHOW
    }

    fun enableNow() {
        AutoBackupConfig.setEnabled(context, true)
        AutoBackupWorker.schedule(context)
        refresh()
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            AutoBackupConfig.setFolder(context, uri.toString())
            message = null
            refresh()
            if (!AutoBackupKey.exists(context)) startKeyStep(thenEnable = true)
            else if (!config.enabled) enableNow()
        } catch (e: Exception) {
            message = "Couldn't keep access to that folder. Pick a different one."
        }
    }

    ListCard {
        ItemRow(
            onClick = null,
            title = { RowTitle("Back up automatically") },
            subtitle = {
                RowSubtitle(
                    if (config.enabled) "On. Saving to your folder."
                    else "Off. Encrypted backups to a folder.",
                )
            },
            trailing = {
                FreshSwitch(
                    checked = config.enabled,
                    onCheckedChange = { on ->
                        if (!on) {
                            AutoBackupConfig.setEnabled(context, false)
                            AutoBackupWorker.cancel(context)
                            refresh()
                        } else if (config.folderUri == null) {
                            folderPicker.launch(null)
                        } else if (!keyReady) {
                            startKeyStep(thenEnable = true)
                        } else {
                            enableNow()
                        }
                    },
                )
            },
        )
        if (config.folderUri != null) {
            RowDivider()
            ItemRow(
                onClick = { folderPicker.launch(null) },
                title = { RowTitle("Backup folder") },
                subtitle = {
                    RowSubtitle(
                        Uri.parse(config.folderUri).lastPathSegment?.substringAfterLast(':')
                            ?.ifBlank { null } ?: "Selected folder",
                    )
                },
                trailing = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2()) },
            )
            RowDivider()
            ItemRow(
                onClick = { freqDialog = true },
                title = { RowTitle("How often") },
                subtitle = { RowSubtitle("Runs around the time you pick") },
                trailing = {
                    Text(
                        if (config.frequency == AutoBackupConfig.Frequency.DAILY) "Daily" else "Weekly",
                        style = MaterialTheme.typography.titleMedium,
                        color = ink2(),
                    )
                },
            )
            RowDivider()
            ItemRow(
                onClick = {
                    android.app.TimePickerDialog(
                        context,
                        { _, h, m ->
                            AutoBackupConfig.setTime(context, h, m)
                            if (config.enabled) AutoBackupWorker.schedule(context)
                            refresh()
                        },
                        config.hour, config.minute, true,
                    ).show()
                },
                title = { RowTitle("Around what time") },
                subtitle = { RowSubtitle("Not exact. Your phone may run it later.") },
                trailing = {
                    Text(
                        "%02d:%02d".format(config.hour, config.minute),
                        style = MaterialTheme.typography.titleMedium,
                        color = ink2(),
                    )
                },
            )
            RowDivider()
            ItemRow(
                onClick = {
                    if (!working) {
                        if (!keyReady) {
                            startKeyStep(thenEnable = false)
                        } else {
                            working = true
                            message = "Backing up..."
                            scope.launch {
                                message = try {
                                    AutoBackupWorker.runNow(context)
                                } catch (e: Exception) {
                                    AutoBackupConfig.recordFailure(context, e.message ?: "Backup failed.")
                                    "Backup failed: ${e.message ?: "unknown error"}"
                                }
                                working = false
                                refresh()
                            }
                        }
                    }
                },
                title = { RowTitle("Back up now") },
                subtitle = { RowSubtitle("Runs the same backup right away") },
                trailing = {
                    if (working) CircularProgressIndicator(color = emerald(), modifier = Modifier.size(20.dp))
                    else Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2())
                },
            )
            RowDivider()
            ItemRow(
                onClick = { startKeyStep(thenEnable = false) },
                title = { RowTitle("Create a new recovery key") },
                subtitle = { RowSubtitle("Used for backups made after this") },
                trailing = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ink2()) },
            )
        }
        RowDivider()
        ItemRow(
            onClick = null,
            title = { RowTitle("Last successful backup") },
            subtitle = {
                RowSubtitle(lastSuccess?.let { formatBackupDate(it.at) } ?: "None yet")
            },
        )
        RowDivider()
        ItemRow(
            onClick = null,
            title = { RowTitle("Last failed attempt") },
            subtitle = {
                Text(
                    lastFailure?.let { "${formatBackupDate(it.at)}: ${it.message ?: "Backup failed."}" } ?: "None",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (lastFailure != null) nudgeText() else ink2(),
                )
            },
        )
    }
    message?.let {
        Spacer(Modifier.height(FinSpacing.md))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = ink2())
    }
    Spacer(Modifier.height(FinSpacing.lg))
    InfoNote(
        "Backups are encrypted with a recovery key shown once in this app. Keep that key somewhere safe: " +
            "you need it to restore on a new phone. Old backups are never deleted by the app.",
    )

    if (freqDialog) {
        AlertDialog(
            onDismissRequest = { freqDialog = false },
            title = { Text("How often") },
            text = { Text("Pick how often to save a backup.") },
            confirmButton = {
                TextButton(onClick = {
                    AutoBackupConfig.setFrequency(context, AutoBackupConfig.Frequency.DAILY)
                    if (config.enabled) AutoBackupWorker.schedule(context)
                    refresh(); freqDialog = false
                }) { Text("Daily") }
            },
            dismissButton = {
                TextButton(onClick = {
                    AutoBackupConfig.setFrequency(context, AutoBackupConfig.Frequency.WEEKLY)
                    if (config.enabled) AutoBackupWorker.schedule(context)
                    refresh(); freqDialog = false
                }) { Text("Weekly") }
            },
        )
    }

    val shownKey = pendingKey
    if (keyStep == KeyStep.SHOW && shownKey != null) {
        RecoveryKeyDialog(
            shownKey = shownKey,
            savedConfirmed = savedConfirmed,
            onConfirmedChange = { savedConfirmed = it },
            onContinue = {
                try {
                    AutoBackupKey.store(context, shownKey)
                    pendingKey = null
                    keyStep = KeyStep.NONE
                    message = null
                    if (enableAfterKey && config.folderUri != null) enableNow() else refresh()
                } catch (e: Exception) {
                    message = "Couldn't save the key on this phone. Automatic backup stays off."
                    pendingKey = null
                    keyStep = KeyStep.NONE
                    refresh()
                }
            },
            onCancel = {
                pendingKey = null
                keyStep = KeyStep.NONE
                refresh()
            },
        )
    }
}


@Composable
internal fun RecoveryKeyDialog(
    shownKey: String,
    savedConfirmed: Boolean,
    onConfirmedChange: (Boolean) -> Unit,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Your recovery key") },
        text = {
            Column {
                Text(
                    "This key restores your automatic backups on any phone. It is shown only now. " +
                        "Write it down or store it in a safe place.",
                )
                Spacer(Modifier.height(FinSpacing.md))
                Text(
                    shownKey,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FinMonoFamily,
                    color = ink(),
                )
                Spacer(Modifier.height(FinSpacing.md))
                Row(
                    Modifier.clickable { onConfirmedChange(!savedConfirmed) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = savedConfirmed, onCheckedChange = onConfirmedChange)
                    Text("I have saved this key")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = savedConfirmed, onClick = onContinue) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
