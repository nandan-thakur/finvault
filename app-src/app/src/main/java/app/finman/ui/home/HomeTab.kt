package app.finman.ui.home

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.finman.ui.components.GroupedCard
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import app.finman.ui.components.GroupedDivider
import app.finman.ui.components.PasswordHealth
import app.finman.ui.components.SectionHeader
import app.finman.ui.components.passwordHealth
import app.finman.ui.components.StatStripSkeleton
import app.finman.ui.theme.FinSpacing
import app.finman.util.maskPan
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class RecentItem(
    val id: Long,
    val kind: String, // VaultUiPrefs kinds: CARD, LOGIN, ID, NOTE, DOC
    val title: String,
    val subtitle: String,
    val createdAt: Long,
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
            it.id, "CARD", it.label, "Card · ${maskPan(it.number)}", it.createdAt, null,
        )
    }
    passwords.forEach {
        // Kind must match VaultUiPrefs ("LOGIN") or pinned logins never
        // appear here - the mismatch silently broke Home Pinned.
        all += RecentItem(
            it.id, "LOGIN", it.title, "Login · ${it.username}", it.createdAt, null,
        )
    }
    ids.forEach {
        all += RecentItem(
            it.id, "ID", it.label, it.idType, it.createdAt, null,
        )
    }
    notes.forEach {
        val firstLine = it.body.lineSequence().firstOrNull { line -> line.isNotBlank() }?.trim() ?: ""
        all += RecentItem(
            it.id, "NOTE", it.title, firstLine.ifBlank { "Note" }, it.createdAt, null,
        )
    }
    docs.forEach {
        all += RecentItem(it.id, "DOC", it.name, it.category, it.createdAt, it)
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
 * Home tab (redesigned, approved plan): ONE primary action ("Add to vault"
 * opening the chooser sheet), recently added items first, then a single
 * grouped Categories card with live counts and real hierarchy. Below:
 * password health, the dismissible security banner, the first-run
 * checklist, the backup line and pinned favourites. The old stat strip,
 * Browse-vault grid and Quick-add grid (three duplicated presentations of
 * the same destinations) are gone. No Money anywhere.
 */
@Composable
fun HomeTab(
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onAddDoc: () -> Unit,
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
    HomeTabContent(
        cardsOrNull = cardsOrNull,
        passwordsOrNull = passwordsOrNull,
        idsOrNull = idsOrNull,
        notesOrNull = notesOrNull,
        docsOrNull = docsOrNull,
        onAddCard = onAddCard,
        onAddPassword = onAddPassword,
        onAddId = onAddId,
        onAddDoc = onAddDoc,
        onAddNote = onAddNote,
        onOpenSettings = onOpenSettings,
        onOpenVaultSection = onOpenVaultSection,
        onOpenCard = onOpenCard,
        onOpenPassword = onOpenPassword,
        onOpenId = onOpenId,
        onOpenNote = onOpenNote,
        onOpenDoc = onOpenDoc,
    )
}

/**
 * Stateless production layout of the Home tab: everything below the Room
 * collection, hoisted so JVM screenshot tests render this exact code path
 * with synthetic data (no database). Null list = not loaded yet (skeleton);
 * an empty list is a genuinely empty vault.
 */
@Composable
internal fun HomeTabContent(
    cardsOrNull: List<CardEntry>?,
    passwordsOrNull: List<PasswordEntry>?,
    idsOrNull: List<IdEntry>?,
    notesOrNull: List<SecureNoteEntry>?,
    docsOrNull: List<DocumentEntry>?,
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onAddDoc: () -> Unit,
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
        Spacer(Modifier.height(8.dp))

        // Home is the personal hub: add fast, reach pinned favourites, see
        // security status only when it needs action. Browsing lives in the
        // Vault tab (user feedback, 19 Nov: the Categories card here
        // duplicated the Vault landing and dominated the screen).
        SectionHeader(title = "Quick add")
        Spacer(Modifier.height(FinSpacing.sm))
        QuickAddStrip(
            onAddCard = onAddCard,
            onAddPassword = onAddPassword,
            onAddId = onAddId,
            onAddDoc = onAddDoc,
            onAddNote = onAddNote,
        )

        // Pinned favourites are the personal quick-access list (Recents was
        // removed at the user's request: it leaked note/ID snippets onto
        // Home and duplicated what Pinned does by choice).
        if (!homeLoading && pinned.isNotEmpty()) {
            Spacer(Modifier.height(FinSpacing.xl))
            SectionHeader(title = "Pinned")
            Spacer(Modifier.height(FinSpacing.sm))
            pinned.forEach { item ->
                HomeVaultRow(item = item, onOpen = { openRecent(item, onOpenCard, onOpenPassword, onOpenId, onOpenNote, onOpenDoc) })
            }
        } else if (!homeLoading && !isEmptyVault) {
            // Teach pinning once, quietly, when there is nothing pinned.
            Spacer(Modifier.height(FinSpacing.xl))
            SectionHeader(title = "Pinned")
            Spacer(Modifier.height(FinSpacing.sm))
            Text(
                "Star a card or login in the Vault tab and it shows up here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(FinSpacing.xl))
        // ONE quiet security block (replaces the loud red banner, the
        // separate health card, the first-run checklist and the backup
        // line): a row appears only when something needs action and routes
        // to the right place. Explanatory text lives in Settings.
        HomeSecurityCard(
            health = health,
            hasLogins = passwords.isNotEmpty(),
            onOpenSettings = onOpenSettings,
            onOpenLogins = { onOpenVaultSection(1) },
        )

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
                        "Use the quick-add row above to store your first card, login, ID, note or document — everything stays encrypted on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** Compact quick-add strip: the five vault kinds in one low card, each
 * opening its add flow directly. Replaces the full-width Add button that
 * dominated Home. */
@Composable
private fun QuickAddStrip(
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onAddDoc: () -> Unit,
    onAddNote: () -> Unit,
) {
    GroupedCard {
        Row(modifier = Modifier.fillMaxWidth()) {
            QuickAddItem(Icons.Filled.CreditCard, "Card", onAddCard, Modifier.weight(1f))
            QuickAddItem(Icons.Filled.Key, "Login", onAddPassword, Modifier.weight(1f))
            QuickAddItem(Icons.Filled.Badge, "ID", onAddId, Modifier.weight(1f))
            QuickAddItem(Icons.Filled.Description, "Doc", onAddDoc, Modifier.weight(1f))
            QuickAddItem(Icons.Filled.NoteAlt, "Note", onAddNote, Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuickAddItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Filled tonal circle + section caption make these read as actions,
        // not navigation rows (user feedback: noun-label icons alone were
        // ambiguous).
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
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
        "LOGIN" -> onOpenPassword(item.id)
        "ID" -> onOpenId(item.id)
        "NOTE" -> onOpenNote(item.id)
        "DOC" -> item.doc?.let(onOpenDoc)
    }
}




/**
 * The single quiet security block on Home (replaces the loud red banner,
 * the separate health card, the first-run checklist and the backup status
 * line). A row appears only when something needs action: pending setup
 * (autofill / backup) routes to Settings and keeps its dismiss; reused /
 * weak / short passwords route to the Logins list. Renders nothing when
 * everything is done or dismissed. Status re-read on every resume.
 */
@Composable
private fun HomeSecurityCard(
    health: PasswordHealth,
    hasLogins: Boolean,
    onOpenSettings: () -> Unit,
    onOpenLogins: () -> Unit,
) {
    val context = LocalContext.current
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var lastBackup by remember { mutableLongStateOf(BackupStatus.getLastBackupAt(context)) }
    var dismissed by remember { mutableStateOf(VaultUiPrefs.isSecurityBannerDismissed(context)) }
    OnResumeEffect {
        autofillOn = isAutofillEnabled(context)
        lastBackup = BackupStatus.getLastBackupAt(context)
        dismissed = VaultUiPrefs.isSecurityBannerDismissed(context)
    }

    val setupText = when {
        dismissed -> null
        !autofillOn && lastBackup <= 0 -> "2 recommendations to finish securing the vault"
        lastBackup <= 0 -> "Never backed up"
        !autofillOn -> "Autofill not enabled"
        else -> null
    }
    val healthText = if (hasLogins && (health.reused > 0 || health.weak > 0 || health.short > 0)) {
        "${health.reused} reused · ${health.weak} weak · ${health.short} short passwords"
    } else {
        null
    }
    if (setupText == null && healthText == null) return

    GroupedCard {
        if (setupText != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = setupText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (setupText != null && healthText != null) GroupedDivider(indent = 38.dp)
        if (healthText != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLogins)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = healthText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun HomeVaultRow(item: RecentItem, onOpen: () -> Unit) {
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
    }
}
