package app.finman.ui.fresh

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.finman.backup.BackupStatus
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.security.PinManager
import app.finman.util.LockPolicy
import app.finman.util.detectNetwork
import app.finman.util.maskPan
import java.util.Calendar
import kotlin.math.roundToInt

/** The five vault kinds, used by quick add, pinned rows and vault counts. */
enum class VaultKind(val label: String) {
    CARD("Card"), LOGIN("Login"), ID("ID"), DOC("Doc"), NOTE("Note"), BANK("Bank"),
}

fun kindIcon(kind: VaultKind) = when (kind) {
    VaultKind.CARD -> Icons.Filled.CreditCard
    VaultKind.LOGIN -> Icons.Filled.Key
    VaultKind.ID -> Icons.Filled.Badge
    VaultKind.DOC -> Icons.Filled.Description
    VaultKind.NOTE -> Icons.Filled.NoteAlt
    VaultKind.BANK -> Icons.Filled.AccountBalance
}

/** Greeting prefix for the local time of day. */
fun greetingPrefix(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

/**
 * Home tab: greeting + global search, then the sections the user chose in
 * Customise Home, in their order: security nudge, quick add, pinned,
 * vault health. Empty vaults get the first-run state.
 */
@Composable
fun HomeTabFresh(
    onOpenSearch: () -> Unit,
    onAdd: (VaultKind) -> Unit,
    onOpenItem: (VaultKind, Long) -> Unit,
    onOpenVaultSection: (Int) -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    val cards by db.vaultDao().observeCards().collectAsState(initial = null)
    val passwords by db.vaultDao().observePasswords().collectAsState(initial = null)
    val ids by db.vaultDao().observeIds().collectAsState(initial = null)
    val notes by db.vaultDao().observeNotes().collectAsState(initial = null)
    val banks by db.vaultDao().observeBankAccounts().collectAsState(initial = null)
    val docs by db.documentDao().observeAll().collectAsState(initial = null)

    // Local UI state refreshed on each composition; section changes come
    // back from Customise Home as a fresh composition of this tab.
    var favourites by remember { mutableStateOf(VaultUiPrefs.favouriteIds(context)) }
    var nudgeDismissed by remember { mutableStateOf(VaultUiPrefs.isSecurityBannerDismissed(context)) }
    val sectionOrder = HomePrefs.sectionOrder(context)
    val hidden = HomePrefs.hiddenSections(context)

    val loaded = cards != null && passwords != null && ids != null && notes != null && banks != null && docs != null
    val vaultEmpty = loaded &&
        cards.orEmpty().isEmpty() && passwords.orEmpty().isEmpty() &&
        ids.orEmpty().isEmpty() && notes.orEmpty().isEmpty() && banks.orEmpty().isEmpty() && docs.orEmpty().isEmpty()

    // Per-kind totals for the Browse vault tiles (shown only when > 0).
    val kindCounts = mapOf(
        VaultKind.CARD to cards.orEmpty().size,
        VaultKind.LOGIN to passwords.orEmpty().size,
        VaultKind.ID to ids.orEmpty().size,
        VaultKind.DOC to docs.orEmpty().size,
        VaultKind.NOTE to notes.orEmpty().size,
        VaultKind.BANK to banks.orEmpty().size,
    )

    // Security recommendations behind the nudge.
    val recommendations = buildList {
        if (!PinManager.isPinSet(context)) add("set a backup PIN")
        if (BackupStatus.getLastBackupAt(context) == 0L) add("export an encrypted backup")
    }

    val firstName = ProfilePrefs.firstName(context)
    val greeting = if (firstName.isNotEmpty()) "${greetingPrefix()}, $firstName" else greetingPrefix()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            greeting,
            style = MaterialTheme.typography.displayMedium,
            color = ink(),
        )
        Spacer(Modifier.height(16.dp))
        SearchPill("Search your vault…", onClick = onOpenSearch)

        if (vaultEmpty) {
            Spacer(Modifier.height(32.dp))
            EmptyState(
                icon = Icons.Outlined.VerifiedUser,
                title = "Your vault is empty",
                body = "Add your first card, login, ID, document or note. Everything stays encrypted on this phone.",
            )
            Spacer(Modifier.height(16.dp))
            SectionTitle("Browse vault")
            Spacer(Modifier.height(12.dp))
            QuickAddRow { kind -> onOpenVaultSection(when (kind) { VaultKind.CARD -> 0; VaultKind.LOGIN -> 1; VaultKind.ID -> 2; VaultKind.DOC -> 3; VaultKind.NOTE -> 4; VaultKind.BANK -> 5 }) }
            Spacer(Modifier.height(100.dp))
            return@Column
        }

        for (section in sectionOrder) {
            if (section in hidden) continue
            when (section) {
                HomePrefs.SECTION_NUDGE -> {
                    if (recommendations.isNotEmpty() && !nudgeDismissed) {
                        Spacer(Modifier.height(16.dp))
                        NudgeCard(
                            icon = Icons.Outlined.VerifiedUser,
                            title = "Finish securing your vault",
                            body = "${recommendations.size} recommendation" +
                                (if (recommendations.size == 1) "" else "s") +
                                ": " + recommendations.joinToString(" and ") + ".",
                            actionLabel = "Review",
                            onAction = onOpenSecurity,
                            onDismiss = {
                                VaultUiPrefs.dismissSecurityBanner(context)
                                nudgeDismissed = true
                            },
                        )
                    }
                }
                HomePrefs.SECTION_QUICK_ADD -> {
                    Spacer(Modifier.height(24.dp))
                    SectionTitle("Browse vault")
                    Spacer(Modifier.height(12.dp))
                    QuickAddRow(counts = kindCounts) { kind -> onOpenVaultSection(when (kind) { VaultKind.CARD -> 0; VaultKind.LOGIN -> 1; VaultKind.ID -> 2; VaultKind.DOC -> 3; VaultKind.NOTE -> 4; VaultKind.BANK -> 5 }) }
                }
                HomePrefs.SECTION_PINNED -> {
                    val pinned = pinnedItems(
                        favourites,
                        cards.orEmpty(), passwords.orEmpty(), ids.orEmpty(),
                        notes.orEmpty(), banks.orEmpty(), docs.orEmpty(),
                    )
                    if (pinned.isNotEmpty()) {
                        Spacer(Modifier.height(24.dp))
                        SectionTitle("Pinned")
                        Spacer(Modifier.height(12.dp))
                        ListCard {
                            pinned.forEachIndexed { index, item ->
                                if (index > 0) RowDivider()
                                PinnedRow(item) { onOpenItem(item.kind, item.id) }
                            }
                        }
                    }
                }
                HomePrefs.SECTION_HEALTH -> {
                    val sharedCount = sharedPasswordCount(passwords.orEmpty())
                    if (sharedCount > 0) {
                        Spacer(Modifier.height(24.dp))
                        SectionTitle(
                            "Vault health",
                            action = { SectionAction("View all") { onOpenVaultSection(1) } },
                        )
                        Spacer(Modifier.height(12.dp))
                        ListCard {
                            ItemRow(
                                onClick = { onOpenVaultSection(1) },
                                title = { RowTitle("$sharedCount logins share the same password") },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun QuickAddRow(counts: Map<VaultKind, Int> = emptyMap(), onAdd: (VaultKind) -> Unit) {
    // Two roomy columns keep all six kinds equally easy to reach.
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VaultKind.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { kind ->
                    QuickAddTile(
                        icon = kindIcon(kind),
                        label = when (kind) {
                            VaultKind.CARD -> "Cards"
                            VaultKind.LOGIN -> "Logins"
                            VaultKind.ID -> "IDs"
                            VaultKind.DOC -> "Documents"
                            VaultKind.NOTE -> "Notes"
                            VaultKind.BANK -> "Banks"
                        },
                        onClick = { onAdd(kind) },
                        highlighted = kind == VaultKind.CARD,
                        count = counts[kind] ?: 0,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private data class PinnedItem(
    val kind: VaultKind,
    val id: Long,
    val title: String,
    val subtitle: String,
    val subtitleMono: Boolean,
    val cardLabel: String?,
    val network: String,
)

private fun pinnedItems(
    favourites: Set<String>,
    cards: List<CardEntry>,
    passwords: List<PasswordEntry>,
    ids: List<IdEntry>,
    notes: List<SecureNoteEntry>,
    banks: List<BankAccountEntry>,
    docs: List<DocumentEntry>,
): List<PinnedItem> {
    val out = mutableListOf<PinnedItem>()
    cards.forEach { c ->
        if (VaultUiPrefs.favouriteKey("CARD", c.id) in favourites) {
            out += PinnedItem(
                VaultKind.CARD, c.id, c.label,
                "${c.holderName} · ${maskPan(c.number).takeLast(7).trim()}",
                true, c.label, networkLabel(c),
            )
        }
    }
    passwords.forEach { p ->
        if (VaultUiPrefs.favouriteKey("LOGIN", p.id) in favourites) {
            out += PinnedItem(VaultKind.LOGIN, p.id, p.title, p.username, false, null, "")
        }
    }
    ids.forEach { i ->
        if (VaultUiPrefs.favouriteKey("ID", i.id) in favourites) {
            out += PinnedItem(VaultKind.ID, i.id, i.label, i.idType, false, null, "")
        }
    }
    notes.forEach { n ->
        if (VaultUiPrefs.favouriteKey("NOTE", n.id) in favourites) {
            out += PinnedItem(VaultKind.NOTE, n.id, n.title, "Secure note", false, null, "")
        }
    }
    banks.forEach { b ->
        if (VaultUiPrefs.favouriteKey("BANK", b.id) in favourites) {
            out += PinnedItem(VaultKind.BANK, b.id, b.label, b.bankName, false, null, "")
        }
    }
    docs.forEach { d ->
        if (VaultUiPrefs.favouriteKey("DOC", d.id) in favourites) {
            out += PinnedItem(VaultKind.DOC, d.id, d.name, d.category, false, null, "")
        }
    }
    return out.take(6)
}

/** Network display label: the stored override when present, else detected. */
fun networkLabel(card: CardEntry): String =
    card.network.ifEmpty { detectNetwork(card.number).displayName }

@Composable
private fun PinnedRow(item: PinnedItem, onClick: () -> Unit) {
    ItemRow(
        onClick = onClick,
        leading = {
            if (item.kind == VaultKind.CARD && item.cardLabel != null) {
                CardArtThumb(item.cardLabel, item.network)
            } else {
                IconTile(kindIcon(item.kind))
            }
        },
        title = { RowTitle(item.title) },
        subtitle = { RowSubtitle(item.subtitle, mono = item.subtitleMono) },
        trailing = { RowChevron() },
    )
}

/** Count of passwords whose secret is used by more than one login. */
private fun sharedPasswordCount(passwords: List<PasswordEntry>): Int {
    val groups = passwords.groupBy { it.password }.filterKeys { it.isNotEmpty() }
    return groups.filterValues { it.size > 1 }.values.sumOf { it.size }
}

/* ============================ Profile ============================ */

/**
 * Local profile page: name (drives the greeting + avatar), security
 * shortcuts, vault summary and a Lock now button. Nothing leaves the phone.
 */
@Composable
fun ProfileScreenFresh(
    onBack: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenBackup: () -> Unit,
    onLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(ProfilePrefs.name(context)) }
    var editingName by remember { mutableStateOf(false) }
    val db = remember { FinManDatabase.get(context) }
    val cards by db.vaultDao().observeCards().collectAsState(initial = emptyList())
    val passwords by db.vaultDao().observePasswords().collectAsState(initial = emptyList())
    val ids by db.vaultDao().observeIds().collectAsState(initial = emptyList())
    val notes by db.vaultDao().observeNotes().collectAsState(initial = emptyList())
    val docs by db.documentDao().observeAll().collectAsState(initial = emptyList())
    val itemCount = cards.size + passwords.size + ids.size + notes.size + docs.size

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text("Profile", style = MaterialTheme.typography.displayMedium, color = ink())
        Spacer(Modifier.height(24.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            if (name.isNotEmpty()) {
                AvatarCircle(name, size = 88.dp)
            } else {
                IconTile(Icons.Filled.Person, size = 88.dp, background = chipHi(), tint = emerald())
            }
            Spacer(Modifier.height(12.dp))
            Text(
                name.ifEmpty { "Set your name" },
                style = MaterialTheme.typography.headlineMedium,
                color = ink(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Local profile · stored on this phone only",
                style = MaterialTheme.typography.bodyMedium,
                color = ink2(),
            )
        }
        Spacer(Modifier.height(20.dp))

        ListCard {
            ItemRow(
                onClick = { editingName = true },
                leading = { IconTile(Icons.Filled.NoteAlt) },
                title = { RowTitle("Name") },
                subtitle = { RowSubtitle(name.ifEmpty { "Not set" }) },
                trailing = { RowChevron() },
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("Security")
        Spacer(Modifier.height(12.dp))
        ListCard {
            ItemRow(
                onClick = onOpenSecurity,
                leading = { IconTile(Icons.Filled.Fingerprint) },
                title = { RowTitle("Fingerprint unlock") },
                subtitle = { RowSubtitle("On") },
                trailing = { RowChevron() },
            )
            RowDivider()
            ItemRow(
                onClick = onOpenSecurity,
                leading = { IconTile(Icons.Filled.Key) },
                title = { RowTitle("Backup PIN") },
                subtitle = {
                    RowSubtitle(
                        if (PinManager.isPinSet(context)) "Set" else "Not set",
                    )
                },
                trailing = { RowChevron() },
            )
            RowDivider()
            ItemRow(
                onClick = onOpenSecurity,
                leading = { IconTile(Icons.Filled.Lock) },
                title = { RowTitle("Auto-lock") },
                subtitle = { RowSubtitle(LockPolicy.labelFor(LockPolicy.getTimeoutMs(context))) },
                trailing = { RowChevron() },
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("Your vault")
        Spacer(Modifier.height(12.dp))
        ListCard {
            ItemRow(
                onClick = onOpenBackup,
                leading = { IconTile(Icons.Filled.Storage) },
                title = { RowTitle("$itemCount items") },
                subtitle = {
                    val last = BackupStatus.getLastBackupAt(context)
                    RowSubtitle(if (last == 0L) "Never backed up" else "Backed up")
                },
                trailing = { RowChevron() },
            )
        }

        Spacer(Modifier.height(24.dp))
        TonalButton("Lock now", onClick = onLock)
        Spacer(Modifier.height(24.dp))
    }

    if (editingName) {
        var draft by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("Your name") },
            text = {
                FreshField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = "e.g. Nandan Thakur",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ProfilePrefs.setName(context, draft)
                    name = ProfilePrefs.name(context)
                    editingName = false
                }) { Text("Save", color = emerald()) }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) { Text("Cancel", color = ink2()) }
            },
        )
    }
}

/* ========================= Customise Home ========================= */

private fun sectionLabel(section: String): String = when (section) {
    HomePrefs.SECTION_NUDGE -> "Security nudge"
    HomePrefs.SECTION_QUICK_ADD -> "Browse vault"
    HomePrefs.SECTION_PINNED -> "Pinned"
    HomePrefs.SECTION_HEALTH -> "Vault health"
    else -> section
}

/**
 * Customise Home: hide sections and reorder them by dragging the handle.
 * Greeting & search is fixed and always on.
 */
@Composable
fun CustomizeHomeScreenFresh(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(HomePrefs.sectionOrder(context)) }
    var hidden by remember { mutableStateOf(HomePrefs.hiddenSections(context)) }
    var dragIndex by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        ScreenHeader(
            title = "Customise Home",
            subtitle = "Choose which sections appear on Home and drag to reorder them.",
        )
        Spacer(Modifier.height(20.dp))

        ListCard {
            ItemRow(
                onClick = null,
                leading = { DragHandleIcon() },
                title = { RowTitle("Greeting & search") },
                trailing = {
                    Text("Always on", style = MaterialTheme.typography.bodyMedium, color = ink2())
                },
            )
            order.forEachIndexed { index, section ->
                RowDivider()
                val isDragging = dragIndex == index
                Box(
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .offset { IntOffset(0, if (isDragging) dragOffset.roundToInt() else 0) },
                ) {
                    ItemRow(
                        onClick = null,
                        leading = {
                            Box(
                                modifier = Modifier
                                    .pointerInput(section) {
                                        detectDragGestures(
                                            onDragStart = {
                                                dragIndex = index
                                                dragOffset = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffset += dragAmount.y
                                                val steps = (dragOffset / rowHeightPx).roundToInt()
                                                if (steps != 0) {
                                                    val from = order.indexOf(section)
                                                    val to = (from + steps).coerceIn(0, order.size - 1)
                                                    if (from != to) {
                                                        val next = order.toMutableList()
                                                        next.removeAt(from)
                                                        next.add(to, section)
                                                        order = next
                                                        dragIndex = to
                                                        dragOffset -= steps * rowHeightPx
                                                    }
                                                }
                                            },
                                            onDragEnd = {
                                                HomePrefs.setOrder(context, order)
                                                dragIndex = -1
                                                dragOffset = 0f
                                            },
                                            onDragCancel = {
                                                order = HomePrefs.sectionOrder(context)
                                                dragIndex = -1
                                                dragOffset = 0f
                                            },
                                        )
                                    },
                            ) {
                                DragHandleIcon()
                            }
                        },
                        title = { RowTitle(sectionLabel(section)) },
                        trailing = {
                            FreshSwitch(
                                checked = section !in hidden,
                                onCheckedChange = { visible ->
                                    HomePrefs.setSectionVisible(context, section, visible)
                                    hidden = HomePrefs.hiddenSections(context)
                                },
                            )
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            EmeraldTextAction("Reset to default") {
                HomePrefs.reset(context)
                order = HomePrefs.sectionOrder(context)
                hidden = HomePrefs.hiddenSections(context)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DragHandleIcon() {
    Icon(
        Icons.Filled.DragIndicator,
        contentDescription = "Drag to reorder",
        tint = ink2(),
    )
}
