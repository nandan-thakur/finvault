package app.finman.ui.home

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupStatus
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.ui.components.passwordHealth
import app.finman.ui.components.StatStripSkeleton
import app.finman.ui.docs.DocumentPickerHost
import app.finman.ui.docs.PickTriggerRegistry
import app.finman.util.Clipboard
import app.finman.util.maskPan
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class RecentItem(
    val id: Long,
    val kind: String, // CARD, PASSWORD, ID, DOC
    val title: String,
    val subtitle: String,
    val createdAt: Long,
    val copyText: String?,
    val copyLabel: String?,
    val doc: DocumentEntry?,
)

private fun allItems(
    cards: List<CardEntry>,
    passwords: List<PasswordEntry>,
    ids: List<IdEntry>,
    notes: List<SecureNoteEntry>,
    docs: List<DocumentEntry>,
): List<RecentItem> {
    val all = mutableListOf<RecentItem>()
    cards.forEach {
        all += RecentItem(
            it.id, "CARD", it.label, "Card · ${maskPan(it.number)}", it.createdAt,
            it.number.filter(Char::isDigit), "Card number", null,
        )
    }
    passwords.forEach {
        all += RecentItem(
            it.id, "PASSWORD", it.title, "Login · ${it.username}", it.createdAt,
            it.password, "Password", null,
        )
    }
    ids.forEach {
        all += RecentItem(
            it.id, "ID", it.label, it.idType, it.createdAt,
            it.idNumber, "ID number", null,
        )
    }
    notes.forEach {
        val firstLine = it.body.lineSequence().firstOrNull { line -> line.isNotBlank() }?.trim() ?: ""
        all += RecentItem(
            it.id, "NOTE", it.title, firstLine.ifBlank { "Note" }, it.createdAt,
            it.body, "Note", null,
        )
    }
    docs.forEach {
        all += RecentItem(it.id, "DOC", it.name, it.category, it.createdAt, null, null, it)
    }
    return all
}

/** Runs [onResume] every time this composable's activity resumes. */
@Composable
private fun OnResumeEffect(onResume: () -> Unit) {
    val activity = LocalContext.current as? ComponentActivity
    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle ?: return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

/**
 * First-run checklist state: whether the password-manager import was done,
 * and whether the user dismissed the checklist. Read by [FirstRunChecklist]
 * here and marked done by ImportSection after a successful import.
 */
object FirstRunPrefs {
    private const val PREFS = "finman_first_run"
    private const val KEY_PM_IMPORT_DONE = "pm_import_done"
    private const val KEY_CHECKLIST_DISMISSED = "checklist_dismissed"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPmImportDone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PM_IMPORT_DONE, false)

    fun markPmImportDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_PM_IMPORT_DONE, true).apply()
    }

    fun isChecklistDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CHECKLIST_DISMISSED, false)

    fun dismissChecklist(context: Context) {
        prefs(context).edit().putBoolean(KEY_CHECKLIST_DISMISSED, true).apply()
    }
}

private fun formatBackupDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

private fun isBiometricEnrolled(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

private fun openBiometricEnrol(context: Context) {
    val enrol = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
        putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_STRONG)
    }
    try {
        context.startActivity(enrol)
    } catch (e: Exception) {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    }
}

private fun openAutofillSettings(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
        .setData(android.net.Uri.parse("package:${context.packageName}"))
    context.startActivity(intent)
}

/**
 * Home tab: vault overview with tappable counters, a compact 2-column
 * quick-add card grid, a Browse-vault category grid, a dismissible security
 * banner, pinned favourites and the backup line. No Money anywhere: the
 * import-statement action is gone. There is deliberately no "Recently
 * added" section — Home is an overview; the Vault tab owns the item lists.
 */
@Composable
fun HomeTab(
    onScanCard: () -> Unit,
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onAddNote: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVaultSection: (Int) -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenDoc: (DocumentEntry) -> Unit,
) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    // Same "no data emitted yet" loading trigger as VaultTab (see its
    // comment): null until the first Room emission after unlock. An empty
    // vault emits an empty list, not null.
    val cardsOrNull by db.vaultDao().observeCards().collectAsState(initial = null)
    val passwordsOrNull by db.vaultDao().observePasswords().collectAsState(initial = null)
    val idsOrNull by db.vaultDao().observeIds().collectAsState(initial = null)
    val notesOrNull by db.vaultDao().observeNotes().collectAsState(initial = null)
    val docsOrNull by db.documentDao().observeAll().collectAsState(initial = null)
    val homeLoading = cardsOrNull == null || passwordsOrNull == null ||
        idsOrNull == null || notesOrNull == null || docsOrNull == null
    val cards = cardsOrNull.orEmpty()
    val passwords = passwordsOrNull.orEmpty()
    val ids = idsOrNull.orEmpty()
    val notes = notesOrNull.orEmpty()
    val docs = docsOrNull.orEmpty()

    // Saveable scroll state: the inner NavHost restores it on tab switches.
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var favVersion by remember { mutableIntStateOf(0) }
    val favourites = remember(favVersion) { VaultUiPrefs.favouriteIds(context) }
    // Favourites are toggled in the Vault tab; re-read them on every resume
    // so the Pinned section here never shows a stale set.
    OnResumeEffect { favVersion++ }

    val pinned = remember(cards, passwords, ids, notes, docs, favourites) {
        allItems(cards, passwords, ids, notes, docs)
            .filter { VaultUiPrefs.favouriteKey(it.kind, it.id) in favourites }
            .sortedByDescending { it.createdAt }
            .take(8)
    }
    val health = remember(passwords) { passwordHealth(passwords) }
    val isEmptyVault = cards.isEmpty() && passwords.isEmpty() && ids.isEmpty() && notes.isEmpty() && docs.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        // Invisible host so the "Doc" quick-add chip can open the picker.
        DocumentPickerHost()
        Spacer(Modifier.height(8.dp))

        // Vault summary — a compact surface-toned strip, not a coloured
        // block: four tappable stat tiles (icon + count + label) separated
        // by hairline vertical dividers. Same flat Card as the Quick-add /
        // Browse-vault cards (elevation 0, hairline outlineVariant border);
        // the accent only colours the small icons. Each tile jumps to
        // Vault → that category (0 Cards, 1 Logins, 2 IDs, 3 Docs).
        // While the vault loads after unlock, the strip shows a skeleton
        // (DESIGN_LANGUAGE.md §3) instead of 0 counts.
        if (homeLoading) {
            StatStripSkeleton()
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                ),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VaultStatTile(
                    icon = Icons.Filled.CreditCard,
                    count = cards.size,
                    label = "Cards",
                    modifier = Modifier.weight(1f),
                ) { onOpenVaultSection(0) }
                VerticalDivider(
                    modifier = Modifier.height(36.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                VaultStatTile(
                    icon = Icons.Filled.Key,
                    count = passwords.size,
                    label = "Logins",
                    modifier = Modifier.weight(1f),
                ) { onOpenVaultSection(1) }
                VerticalDivider(
                    modifier = Modifier.height(36.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                VaultStatTile(
                    icon = Icons.Filled.Badge,
                    count = ids.size,
                    label = "IDs",
                    modifier = Modifier.weight(1f),
                ) { onOpenVaultSection(2) }
                VerticalDivider(
                    modifier = Modifier.height(36.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                VaultStatTile(
                    icon = Icons.Filled.Description,
                    count = docs.size,
                    label = "Docs",
                    modifier = Modifier.weight(1f),
                ) { onOpenVaultSection(3) }
            }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Browse vault", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        // Category cards with live counts — each opens the Vault tab directly
        // into that category (0 Cards, 1 Logins, 2 IDs, 3 Docs, 4 Notes).
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.CreditCard,
                    title = "Credit Cards",
                    subtitle = "${cards.size} ${if (cards.size == 1) "card" else "cards"}",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenVaultSection(0) },
                )
                HomeGridCard(
                    icon = Icons.Filled.Key,
                    title = "Logins",
                    subtitle = "${passwords.size} ${if (passwords.size == 1) "login" else "logins"}",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenVaultSection(1) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.Badge,
                    title = "IDs",
                    subtitle = "${ids.size} ${if (ids.size == 1) "ID" else "IDs"}",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenVaultSection(2) },
                )
                HomeGridCard(
                    icon = Icons.Filled.Description,
                    title = "Docs",
                    subtitle = "${docs.size} ${if (docs.size == 1) "doc" else "docs"}",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenVaultSection(3) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.NoteAlt,
                    title = "Notes",
                    subtitle = "${notes.size} ${if (notes.size == 1) "note" else "notes"}",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenVaultSection(4) },
                )
                Spacer(Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Quick add", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        // Compact 2-column grid of tappable cards — no horizontal scrolling,
        // every action visible at a glance.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.PhotoCamera,
                    title = "Scan card",
                    modifier = Modifier.weight(1f),
                    onClick = onScanCard,
                )
                HomeGridCard(
                    icon = Icons.Filled.CreditCard,
                    title = "Card",
                    modifier = Modifier.weight(1f),
                    onClick = onAddCard,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.Key,
                    title = "Login",
                    modifier = Modifier.weight(1f),
                    onClick = onAddPassword,
                )
                HomeGridCard(
                    icon = Icons.Filled.Badge,
                    title = "ID",
                    modifier = Modifier.weight(1f),
                    onClick = onAddId,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGridCard(
                    icon = Icons.Filled.Description,
                    title = "Doc",
                    modifier = Modifier.weight(1f),
                    onClick = { PickTriggerRegistry.pick() },
                )
                HomeGridCard(
                    icon = Icons.Filled.NoteAlt,
                    title = "Note",
                    modifier = Modifier.weight(1f),
                    onClick = onAddNote,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        // Password health, computed locally from the vault in memory:
        // reused / weak / short logins. No breach check, nothing sent anywhere.
        // Tap jumps to the Vault Logins list to review.
        if (passwords.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenVaultSection(1) },
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Password health", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    if (health.reused == 0 && health.weak == 0 && health.short == 0) {
                        Text(
                            "No reused, weak or short passwords.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Text(
                            "${health.reused} reused · ${health.weak} weak · ${health.short} short",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Tap to review your logins.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Checked on this phone only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        SecurityBanner(onOpenSettings = onOpenSettings)
        FirstRunChecklist(
            hasVaultItems = cards.isNotEmpty() || passwords.isNotEmpty() ||
                ids.isNotEmpty() || notes.isNotEmpty() || docs.isNotEmpty(),
            onOpenSettings = onOpenSettings,
        )
        BackupStatusLine(onOpenSettings = onOpenSettings)

        if (isEmptyVault) {
            Spacer(Modifier.height(16.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Your vault is empty", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Add your first card, login, ID, note or document with the quick-add cards above — everything stays encrypted on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        if (pinned.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Pinned", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            pinned.forEach { item ->
                HomeVaultRow(item = item, onOpen = { openRecent(item, onOpenCard, onOpenPassword, onOpenId, onOpenNote, onOpenDoc) })
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

private fun openRecent(
    item: RecentItem,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenDoc: (DocumentEntry) -> Unit,
) {
    when (item.kind) {
        "CARD" -> onOpenCard(item.id)
        "PASSWORD" -> onOpenPassword(item.id)
        "ID" -> onOpenId(item.id)
        "NOTE" -> onOpenNote(item.id)
        "DOC" -> item.doc?.let(onOpenDoc)
    }
}

/**
 * One cell of the Home quick-add / Browse-vault grids: icon + title, an
 * optional count subtitle, and a chevron when it navigates somewhere.
 */
@Composable
private fun HomeGridCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .height(64.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, maxLines = 1)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (subtitle != null) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * One tile of the Home vault-summary strip: a small primary-tinted icon
 * beside the live count, with the category label underneath. Tapping it
 * jumps to Vault → that category. Count is onSurface and the label is
 * onSurfaceVariant, so the accent appears only in the icon.
 */
@Composable
private fun VaultStatTile(
    icon: ImageVector,
    count: Int,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("$count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Compact, dismissible one-line security banner. It lists how many of
 * Autofill / Backup are still unconfigured and disappears entirely once both
 * are done (or once the user dismisses it). Status is re-read on every
 * resume, so returning from system settings flips it without a restart.
 */
@Composable
private fun SecurityBanner(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var lastBackup by remember { mutableLongStateOf(BackupStatus.getLastBackupAt(context)) }
    var dismissed by remember { mutableStateOf(VaultUiPrefs.isSecurityBannerDismissed(context)) }
    OnResumeEffect {
        autofillOn = isAutofillEnabled(context)
        lastBackup = BackupStatus.getLastBackupAt(context)
        dismissed = VaultUiPrefs.isSecurityBannerDismissed(context)
    }

    val pending = buildList {
        if (!autofillOn) add("Autofill")
        if (lastBackup <= 0) add("Backup")
    }
    if (pending.isEmpty() || dismissed) return

    // Name the actual gap: "Never backed up" is the warning that matters.
    val bannerText = when {
        !autofillOn && lastBackup <= 0 -> "2 security recommendations · Review"
        lastBackup <= 0 -> "Never backed up · Review"
        else -> "Autofill not enabled · Review"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSettings),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = bannerText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    VaultUiPrefs.dismissSecurityBanner(context)
                    dismissed = true
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

/**
 * First-run checklist (replaces the old Security card): enable biometric,
 * turn on autofill, import from the old password manager, make the first
 * backup. Shown in the banner area while any item is incomplete and the
 * user hasn't dismissed it; each row jumps straight to the fix. The import
 * item counts as done once the vault already has items — a populated vault
 * is past first-run import.
 */
@Composable
private fun FirstRunChecklist(hasVaultItems: Boolean, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var biometricDone by remember { mutableStateOf(isBiometricEnrolled(context)) }
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var pmImportDone by remember { mutableStateOf(FirstRunPrefs.isPmImportDone(context)) }
    var lastBackup by remember { mutableLongStateOf(BackupStatus.getLastBackupAt(context)) }
    var dismissed by remember { mutableStateOf(FirstRunPrefs.isChecklistDismissed(context)) }
    OnResumeEffect {
        biometricDone = isBiometricEnrolled(context)
        autofillOn = isAutofillEnabled(context)
        pmImportDone = FirstRunPrefs.isPmImportDone(context)
        lastBackup = BackupStatus.getLastBackupAt(context)
        dismissed = FirstRunPrefs.isChecklistDismissed(context)
    }
    if (dismissed) return

    data class Item(
        val title: String,
        val subtitle: String,
        val done: Boolean,
        val actionLabel: String,
        val onAction: () -> Unit,
    )
    val items = listOf(
        Item(
            "Enable biometric unlock",
            "Fingerprint or PIN to open the vault",
            biometricDone, "Set up",
        ) { openBiometricEnrol(context) },
        Item(
            "Turn on autofill",
            "Fill logins and cards in apps and browsers",
            autofillOn, "Enable",
        ) { openAutofillSettings(context) },
        Item(
            "Import from your old password manager",
            "Bitwarden, 1Password, Dashlane or NordPass",
            pmImportDone || hasVaultItems, "Import",
        ) { onOpenSettings() },
        Item(
            "Make your first backup",
            "An encrypted file you keep — no account needed",
            lastBackup > 0, "Back up",
        ) { onOpenSettings() },
    )
    if (items.all { it.done }) return

    Spacer(Modifier.height(12.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Get set up",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        FirstRunPrefs.dismissChecklist(context)
                        dismissed = true
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss checklist")
                }
            }
            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (item.done) Icons.Filled.CheckCircle
                        else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (item.done) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.Medium)
                        Text(
                            item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!item.done) {
                        TextButton(onClick = item.onAction) { Text(item.actionLabel) }
                    }
                }
            }
        }
    }
}

/**
 * Persistent backup state on Home: last-backup date + method once a backup
 * exists (tappable → Settings). When there is no backup at all this shows
 * nothing — the banner above already warns "Never backed up".
 */
@Composable
private fun BackupStatusLine(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var lastBackup by remember { mutableLongStateOf(BackupStatus.getLastBackupAt(context)) }
    var lastMethod by remember { mutableStateOf(BackupStatus.getLastBackupMethod(context)) }
    OnResumeEffect {
        lastBackup = BackupStatus.getLastBackupAt(context)
        lastMethod = BackupStatus.getLastBackupMethod(context)
    }
    if (lastBackup <= 0) return
    Text(
        text = "✓ Last backup: ${formatBackupDate(lastBackup)} · ${lastMethod ?: "File"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSettings)
            .padding(vertical = 8.dp),
    )
}

@Composable
private fun HomeVaultRow(item: RecentItem, onOpen: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (item.kind) {
                "CARD" -> Icons.Filled.CreditCard
                "PASSWORD" -> Icons.Filled.Key
                "ID" -> Icons.Filled.Badge
                "NOTE" -> Icons.Filled.NoteAlt
                else -> Icons.Filled.Description
            },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, fontWeight = FontWeight.Medium)
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.copyText != null) {
            IconButton(
                onClick = {
                    Clipboard.copy(context, item.copyLabel ?: "Value", item.copyText)
                },
            ) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copy ${item.copyLabel ?: "value"}",
                )
            }
        } else {
            // Docs have nothing to copy — the row opens the document instead.
            IconButton(onClick = onOpen) {
                Icon(Icons.Filled.OpenInNew, contentDescription = "Open document")
            }
        }
    }
}
