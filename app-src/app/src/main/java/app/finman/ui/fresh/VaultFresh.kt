@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.finman.ui.fresh

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.DocumentCategories
import app.finman.data.DocumentEntry
import app.finman.data.DocumentView
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.ui.docs.PickTriggerRegistry
import app.finman.ui.docs.queryFileMeta
import app.finman.util.detectNetwork
import app.finman.util.maskPan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------------- Derived card attributes ----------------
 * Stored columns (owner / bank / cardType / network) win; rows saved
 * before those columns existed fall back to the label/holder heuristics.
 */

private val KNOWN_BANKS = listOf(
    "American Express" to "Amex",
    "Bank of Baroda" to "BOB",
    "Standard Chartered" to "StanChart",
    "HDFC" to "HDFC",
    "ICICI" to "ICICI",
    "Axis" to "Axis",
    "BOB" to "BOB",
    "SBI" to "SBI",
    "Kotak" to "Kotak",
    "IndusInd" to "IndusInd",
    "Amex" to "Amex",
    "AU" to "AU",
    "Yes Bank" to "Yes Bank",
    "PNB" to "PNB",
    "IDFC" to "IDFC",
    "RBL" to "RBL",
    "HSBC" to "HSBC",
    "Citi" to "Citi",
    "DBS" to "DBS",
)

private fun tokenMatches(haystack: String, token: String): Boolean =
    if (token.length <= 3) {
        Regex("\\b${Regex.escape(token)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(haystack)
    } else {
        haystack.contains(token, ignoreCase = true)
    }

fun cardBank(card: CardEntry): String {
    if (card.bank.isNotEmpty()) return card.bank
    val hay = "${card.label} ${card.holderName}"
    return KNOWN_BANKS.filter { (token, _) -> tokenMatches(hay, token) }
        .maxByOrNull { it.first.length }?.second ?: "Other"
}

fun cardOwner(card: CardEntry): String =
    card.owner.ifEmpty { card.holderName.ifEmpty { "Me" } }

fun cardType(card: CardEntry): String {
    if (card.cardType.isNotEmpty()) return card.cardType
    return when {
        card.label.contains("debit", ignoreCase = true) -> "Debit"
        detectNetwork(card.number) == app.finman.util.CardNetwork.AMEX -> "Credit"
        else -> "Credit"
    }
}

/* ---------------- Search matching ---------------- */

private fun matchesCard(card: CardEntry, q: String): Boolean {
    if (q.isEmpty()) return true
    val digits = q.filter(Char::isDigit)
    return card.label.lowercase().contains(q) ||
        card.holderName.lowercase().contains(q) ||
        cardBank(card).lowercase().contains(q) ||
        (digits.isNotEmpty() && card.number.filter(Char::isDigit).contains(digits))
}

private fun matchesPassword(p: PasswordEntry, q: String): Boolean =
    q.isEmpty() || p.title.lowercase().contains(q) ||
        p.username.lowercase().contains(q) || p.url.lowercase().contains(q)

private fun matchesId(id: IdEntry, q: String): Boolean {
    if (q.isEmpty()) return true
    val digits = q.filter(Char::isDigit)
    return id.label.lowercase().contains(q) ||
        id.idType.lowercase().contains(q) ||
        id.nameOnId.lowercase().contains(q) ||
        (digits.isNotEmpty() && id.idNumber.filter(Char::isDigit).contains(digits))
}

private fun matchesNote(n: SecureNoteEntry, q: String): Boolean =
    q.isEmpty() || n.title.lowercase().contains(q) || app.finman.data.NoteBlocks.plain(n.body).lowercase().contains(q)

private fun matchesBank(b: BankAccountEntry, q: String): Boolean {
    if (q.isEmpty()) return true
    val digits = q.filter(Char::isDigit)
    return b.label.lowercase().contains(q) ||
        b.bankName.lowercase().contains(q) ||
        b.holderName.lowercase().contains(q) ||
        b.ifsc.lowercase().contains(q) ||
        b.branch.lowercase().contains(q) ||
        (digits.isNotEmpty() && b.accountNumber.filter(Char::isDigit).contains(digits))
}

private fun matchesDoc(d: DocumentEntry, q: String): Boolean =
    q.isEmpty() || d.name.lowercase().contains(q) || d.category.lowercase().contains(q) ||
        d.personName.lowercase().contains(q)

/* ---------------- Sort ---------------- */

private enum class VaultSort(val label: String) {
    NAME_AZ("Name A–Z"),
    NAME_ZA("Name Z–A"),
    NEWEST("Recently added"),
    UPDATED("Recently updated"),
}

/* ---------------- Vault tab ---------------- */

private val CATEGORY_TITLES = listOf("Cards", "Logins", "IDs", "Documents", "Notes", "Banks")
private val CATEGORY_SUBS = listOf(
    "Credit, debit & more",
    "Usernames & passwords",
    "Passports, licences",
    "Files & scans",
    "Secure notes",
    "Accounts & net-banking",
)
private val CATEGORY_ICONS = listOf(
    Icons.Filled.CreditCard,
    Icons.Filled.Key,
    Icons.Filled.Badge,
    Icons.Filled.Description,
    Icons.Filled.NoteAlt,
    Icons.Filled.AccountBalance,
)

/**
 * Vault tab: categories landing, per-category lists with search / sort /
 * filters, and a global search view. Owns its internal navigation state;
 * the shell passes one-shot requests (deep link into a section, open
 * search, reset to landing).
 */
@Composable
fun VaultTabFresh(
    requestedSection: Int,
    onRequestedSectionConsumed: () -> Unit,
    resetToken: Int,
    searchToken: Int,
    onSectionChange: (Int) -> Unit,
    onSearchingChange: (Boolean) -> Unit,
    onOpenItem: (VaultKind, Long) -> Unit,
    onAdd: (VaultKind) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    val cards by db.vaultDao().observeCards().collectAsState(initial = emptyList())
    val passwords by db.vaultDao().observePasswords().collectAsState(initial = emptyList())
    val ids by db.vaultDao().observeIds().collectAsState(initial = emptyList())
    val notes by db.vaultDao().observeNotes().collectAsState(initial = emptyList())
    val banks by db.vaultDao().observeBankAccounts().collectAsState(initial = emptyList())
    val docs by db.documentDao().observeAll().collectAsState(initial = emptyList())

    // Internal state: -1 landing, 0..5 category. Search overlays either.
    var openSection by rememberSaveable { mutableIntStateOf(-1) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchScoped by rememberSaveable { mutableStateOf(false) }

    // One-shot deep link into a category.
    if (requestedSection >= 0) {
        openSection = requestedSection
        searching = false
        onRequestedSectionConsumed()
    }
    // Re-tapping the Vault tab returns to the landing.
    var lastResetToken by rememberSaveable { mutableIntStateOf(resetToken) }
    if (resetToken != lastResetToken) {
        lastResetToken = resetToken
        if (requestedSection < 0) {
            openSection = -1
            searching = false
        }
    }
    // One-shot request to open global search (from the Home search pill).
    var lastSearchToken by rememberSaveable { mutableIntStateOf(searchToken) }
    if (searchToken != lastSearchToken) {
        lastSearchToken = searchToken
        searching = true
        searchScoped = false
    }

    androidx.compose.runtime.SideEffect {
        onSectionChange(openSection)
        onSearchingChange(searching)
    }

    // System Back (button or gesture) mirrors the in-app arrows: an open
    // search closes first, then a category list returns to the vault
    // landing. Without these, the shell's tab NavHost pops the Vault tab
    // straight back to Home from any category list.
    BackHandler(enabled = searching) { searching = false }
    BackHandler(enabled = !searching && openSection >= 0) { openSection = -1 }

    val counts = listOf(cards.size, passwords.size, ids.size, docs.size, notes.size, banks.size)
    val totalItems = counts.sum()

    Box(modifier = modifier.fillMaxSize()) {
        when {
            searching -> VaultSearchView(
                scopedSection = if (searchScoped) openSection else -1,
                cards = cards, passwords = passwords, ids = ids, notes = notes, banks = banks, docs = docs,
                onClose = { searching = false },
                onOpenItem = { kind, id ->
                    searching = false
                    onOpenItem(kind, id)
                },
            )
            openSection < 0 -> VaultLanding(
                counts = counts,
                totalItems = totalItems,
                onOpenSearch = {
                    searching = true
                    searchScoped = false
                },
                onOpenSection = { openSection = it },
            )
            else -> VaultCategoryView(
                section = openSection,
                cards = cards, passwords = passwords, ids = ids, notes = notes, banks = banks, docs = docs,
                onBack = { openSection = -1 },
                onOpenSearch = {
                    searching = true
                    searchScoped = true
                },
                onOpenItem = onOpenItem,
                onAdd = { onAdd(VaultKind.entries[openSection]) },
                onShowMessage = onShowMessage,
            )
        }
    }
}

/* ---------------- Landing ---------------- */

@Composable
private fun VaultLanding(
    counts: List<Int>,
    totalItems: Int,
    onOpenSearch: () -> Unit,
    onOpenSection: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        ScreenHeader(
            title = "Vault",
            subtitle = "$totalItems items · encrypted on this phone only",
        )
        Spacer(Modifier.height(16.dp))
        SearchPill("Search everything…", onClick = onOpenSearch)
        Spacer(Modifier.height(16.dp))
        ListCard {
            CATEGORY_TITLES.forEachIndexed { index, title ->
                if (index > 0) RowDivider()
                ItemRow(
                    onClick = { onOpenSection(index) },
                    leading = { IconTile(CATEGORY_ICONS[index]) },
                    title = { RowTitle(title) },
                    subtitle = { RowSubtitle(CATEGORY_SUBS[index]) },
                    trailing = {
                        Text(
                            "${counts[index]}",
                            style = MaterialTheme.typography.titleMedium,
                            color = ink2(),
                        )
                        Spacer(Modifier.padding(start = 8.dp))
                        RowChevron()
                    },
                )
            }
        }
    }
}

/* ---------------- Category view ---------------- */

@Composable
private fun VaultCategoryView(
    section: Int,
    cards: List<CardEntry>,
    passwords: List<PasswordEntry>,
    ids: List<IdEntry>,
    notes: List<SecureNoteEntry>,
    banks: List<BankAccountEntry>,
    docs: List<DocumentEntry>,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenItem: (VaultKind, Long) -> Unit,
    onAdd: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var sort by rememberSaveable { mutableStateOf(VaultSort.NAME_AZ.name) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    val favourites = VaultUiPrefs.favouriteIds(context)

    // Documents home: grouped view (by category / by person), persisted.
    var docView by remember {
        mutableStateOf(
            runCatching { DocumentView.valueOf(VaultUiPrefs.docView(context)) }
                .getOrDefault(DocumentView.BY_CATEGORY),
        )
    }
    // Drill-down: null shows the list of categories/people, else that group's documents.
    var docGroup by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = docGroup != null) { docGroup = null }

    // Card filters.
    var ownerFilter by rememberSaveable { mutableStateOf("All") }
    var typeFilter by rememberSaveable { mutableStateOf("All") }
    var bankFilter by rememberSaveable { mutableStateOf("All") }
    var networkFilter by rememberSaveable { mutableStateOf("All") }
    val activeFilters = listOf(ownerFilter, typeFilter, bankFilter, networkFilter).count { it != "All" }

    val kind = VaultKind.entries[section]
    val title = CATEGORY_TITLES[section]

    val visibleCards = cards
        .filter {
            (ownerFilter == "All" || cardOwner(it) == ownerFilter) &&
                (typeFilter == "All" || cardType(it) == typeFilter) &&
                (bankFilter == "All" || cardBank(it) == bankFilter) &&
                (networkFilter == "All" || networkLabel(it) == networkFilter)
        }
        .sortedWith(cardComparator(VaultSort.valueOf(sort)))
    val visiblePasswords = passwords.sortedWith(
        when (VaultSort.valueOf(sort)) {
            VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }
            VaultSort.NEWEST -> compareByDescending { it.createdAt }
            VaultSort.UPDATED -> compareByDescending { it.updatedAt }
        },
    )
    val visibleIds = ids.sortedWith(
        when (VaultSort.valueOf(sort)) {
            VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.label }
            VaultSort.NEWEST -> compareByDescending { it.createdAt }
            VaultSort.UPDATED -> compareByDescending { it.updatedAt }
        },
    )
    val visibleNotes = notes.sortedWith(
        when (VaultSort.valueOf(sort)) {
            VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }
            VaultSort.NEWEST -> compareByDescending { it.createdAt }
            VaultSort.UPDATED -> compareByDescending { it.updatedAt }
        },
    )
    val visibleBanks = banks.sortedWith(
        when (VaultSort.valueOf(sort)) {
            VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.label }
            VaultSort.NEWEST -> compareByDescending { it.createdAt }
            VaultSort.UPDATED -> compareByDescending { it.updatedAt }
        },
    )
    val visibleDocs = docs.sortedWith(
        when (VaultSort.valueOf(sort)) {
            VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
            VaultSort.NEWEST -> compareByDescending { it.createdAt }
            VaultSort.UPDATED -> compareByDescending { it.createdAt }
        },
    )
    val visibleCount = when (kind) {
        VaultKind.CARD -> visibleCards.size
        VaultKind.LOGIN -> visiblePasswords.size
        VaultKind.ID -> visibleIds.size
        VaultKind.DOC -> visibleDocs.size
        VaultKind.NOTE -> visibleNotes.size
        VaultKind.BANK -> visibleBanks.size
    }
    val totalCount = when (kind) {
        VaultKind.CARD -> cards.size
        VaultKind.LOGIN -> passwords.size
        VaultKind.ID -> ids.size
        VaultKind.DOC -> docs.size
        VaultKind.NOTE -> notes.size
        VaultKind.BANK -> banks.size
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            BackTopBar(
                onBack = onBack,
                actions = {
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.Outlined.SwapVert, contentDescription = "Sort", tint = ink())
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            VaultSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (sort == option.name) {
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = emerald())
                                                Spacer(Modifier.padding(start = 6.dp))
                                            }
                                            Text(option.label)
                                        }
                                    },
                                    onClick = {
                                        sort = option.name
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                    if (kind == VaultKind.CARD) {
                        IconButton(onClick = { showFilters = true }) {
                            Icon(Icons.Outlined.FilterList, contentDescription = "Filter", tint = ink())
                        }
                    }
                },
            )
            ScreenHeader(title = title, count = visibleCount)
            Spacer(Modifier.height(16.dp))
            SearchPill("Search ${title.lowercase()}…", onClick = onOpenSearch)
            Spacer(Modifier.height(8.dp))

            // Documents only: switch between category and person grouping.
            if (kind == VaultKind.DOC && totalCount > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DocumentView.entries.forEach { view ->
                        SegmentChip(
                            view.label,
                            selected = docView == view,
                            onClick = {
                                docView = view
                                docGroup = null
                                VaultUiPrefs.setDocView(context, view.name)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            if (totalCount == 0) {
                EmptyState(
                    icon = CATEGORY_ICONS[section],
                    title = "No ${title.lowercase()} yet",
                    body = when (kind) {
                        VaultKind.CARD -> "Add your first card. The number stays encrypted on this phone."
                        VaultKind.LOGIN -> "Save a username and password."
                        VaultKind.ID -> "Add an ID: Aadhaar, PAN, passport, licence."
                        VaultKind.DOC -> "Pick a file to store encrypted in the vault."
                        VaultKind.NOTE -> "Write a secure note."
                        VaultKind.BANK -> "Save a bank account and its net-banking login."
                    },
                    action = { PrimaryButton("Add ${kind.label}", onClick = onAdd, icon = null) },
                )
            } else if (visibleCount == 0) {
                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "Nothing matches",
                    body = "Try clearing a filter.",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (kind) {
                        VaultKind.CARD -> cardListItems(
                            visibleCards, favourites,
                            onOpen = { onOpenItem(VaultKind.CARD, it) },
                        )
                        VaultKind.LOGIN -> groupedItems(
                            visiblePasswords, { it.title }, favourites, "LOGIN",
                            row = { p ->
                                ItemRow(
                                    onClick = { onOpenItem(VaultKind.LOGIN, p.id) },
                                    leading = { IconTile(Icons.Filled.Key) },
                                    title = { RowTitle(p.title) },
                                    subtitle = { RowSubtitle(p.username, mono = true) },
                                    trailing = { FavStar(favourites, "LOGIN", p.id); RowChevron() },
                                )
                            },
                        )
                        VaultKind.ID -> groupedItems(
                            visibleIds, { it.label }, favourites, "ID",
                            row = { i ->
                                ItemRow(
                                    onClick = { onOpenItem(VaultKind.ID, i.id) },
                                    leading = { IconTile(Icons.Filled.Badge) },
                                    title = { RowTitle(i.label) },
                                    subtitle = { RowSubtitle(i.idType) },
                                    trailing = { FavStar(favourites, "ID", i.id); RowChevron() },
                                )
                            },
                        )
                        VaultKind.DOC -> docGroupedItems(
                            visibleDocs, docView, favourites,
                            selected = docGroup,
                            onSelect = { docGroup = it },
                            onOpen = { onOpenItem(VaultKind.DOC, it) },
                        )
                        VaultKind.NOTE -> groupedItems(
                            visibleNotes, { it.title }, favourites, "NOTE",
                            row = { n ->
                                ItemRow(
                                    onClick = { onOpenItem(VaultKind.NOTE, n.id) },
                                    leading = { IconTile(Icons.Filled.NoteAlt) },
                                    title = { RowTitle(n.title) },
                                    subtitle = { RowSubtitle("Secure note") },
                                    trailing = { FavStar(favourites, "NOTE", n.id); RowChevron() },
                                )
                            },
                        )
                        VaultKind.BANK -> groupedItems(
                            visibleBanks, { it.label }, favourites, "BANK",
                            row = { b ->
                                ItemRow(
                                    onClick = { onOpenItem(VaultKind.BANK, b.id) },
                                    leading = { IconTile(Icons.Filled.AccountBalance) },
                                    title = { RowTitle(b.label) },
                                    subtitle = { RowSubtitle(b.bankName) },
                                    trailing = { FavStar(favourites, "BANK", b.id); RowChevron() },
                                )
                            },
                        )
                    }
                }
            }
        }


    }

    if (showFilters && kind == VaultKind.CARD) {
        CardFilterSheet(
            cards = cards,
            owner = ownerFilter, type = typeFilter, bank = bankFilter, network = networkFilter,
            matchCount = visibleCards.size,
            onChange = { o, t, b, n ->
                ownerFilter = o; typeFilter = t; bankFilter = b; networkFilter = n
            },
            onDismiss = { showFilters = false },
        )
    }

}

@Composable
private fun FavStar(favourites: Set<String>, kind: String, id: Long) {
    if (VaultUiPrefs.favouriteKey(kind, id) in favourites) {
        Icon(
            Icons.Filled.Star,
            contentDescription = "Pinned",
            tint = androidx.compose.ui.graphics.Color(0xFFB8860B),
            modifier = Modifier.padding(end = 4.dp),
        )
    }
}

private fun cardComparator(sort: VaultSort): Comparator<CardEntry> = when (sort) {
    VaultSort.NAME_AZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }
    VaultSort.NAME_ZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.label }
    VaultSort.NEWEST -> compareByDescending { it.createdAt }
    VaultSort.UPDATED -> compareByDescending { it.updatedAt }
}

/** Cards list: pinned section, then letter groups. */
private fun androidx.compose.foundation.lazy.LazyListScope.cardListItems(
    cards: List<CardEntry>,
    favourites: Set<String>,
    onOpen: (Long) -> Unit,
) {
    val (pinned, rest) = cards.partition { VaultUiPrefs.favouriteKey("CARD", it.id) in favourites }
    if (pinned.isNotEmpty()) {
        item(key = "hdr_pinned") {
            Spacer(Modifier.height(8.dp))
            SectionTitle("Pinned")
            Spacer(Modifier.height(8.dp))
        }
        item(key = "card_pinned") {
            ListCard {
                pinned.forEachIndexed { index, c ->
                    if (index > 0) RowDivider()
                    CardRow(c, favourites) { onOpen(c.id) }
                }
            }
        }
    }
    val groups = rest.groupBy { it.label.firstOrNull()?.uppercaseChar() ?: '#' }.toSortedMap()
    groups.forEach { (letter, groupCards) ->
        item(key = "hdr_$letter") {
            Spacer(Modifier.height(16.dp))
            LetterHeader(letter.toString())
            Spacer(Modifier.height(4.dp))
        }
        item(key = "card_$letter") {
            ListCard {
                groupCards.forEachIndexed { index, c ->
                    if (index > 0) RowDivider()
                    CardRow(c, favourites) { onOpen(c.id) }
                }
            }
        }
    }
}

@Composable
private fun CardRow(card: CardEntry, favourites: Set<String>, onClick: () -> Unit) {
    ItemRow(
        onClick = onClick,
        leading = { CardArtThumb(card.label, networkLabel(card)) },
        title = { RowTitle(card.label) },
        subtitle = { RowSubtitle("${card.holderName} · ${maskPan(card.number).takeLast(7).trim()}", mono = true) },
        trailing = { FavStar(favourites, "CARD", card.id); RowChevron() },
    )
}

/** Letter-grouped list for text-titled kinds (logins, IDs, notes). */
private fun <T> androidx.compose.foundation.lazy.LazyListScope.groupedItems(
    items2: List<T>,
    titleOf: (T) -> String,
    favourites: Set<String>,
    kind: String,
    row: @Composable (T) -> Unit,
) {
    val groups = items2.groupBy { titleOf(it).firstOrNull()?.uppercaseChar() ?: '#' }.toSortedMap()
    groups.forEach { (letter, groupItems) ->
        item(key = "hdr_${kind}_$letter") {
            Spacer(Modifier.height(16.dp))
            LetterHeader(letter.toString())
            Spacer(Modifier.height(4.dp))
        }
        item(key = "card_${kind}_$letter") {
            ListCard {
                groupItems.forEachIndexed { index, t ->
                    if (index > 0) RowDivider()
                    row(t)
                }
            }
        }
    }
}

/** Label for documents without a related person in the By-name view. */
private const val DOC_NO_PERSON = "No person"

/**
 * Documents home rows grouped by category or by related person (user scope
 * 21 Nov 2026): each group gets a header with its name and count, then a
 * card of document rows. Groups sort alphabetically; the unassigned-person
 * group sinks to the end of the By-name view.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.docGroupedItems(
    docs: List<DocumentEntry>,
    view: DocumentView,
    favourites: Set<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onOpen: (Long) -> Unit,
) {
    val keyOf: (DocumentEntry) -> String = when (view) {
        DocumentView.BY_CATEGORY -> { d -> DocumentCategories.groupKey(d.category) }
        DocumentView.BY_PERSON -> { d -> d.personName.ifBlank { DOC_NO_PERSON } }
    }
    val groups = docs.groupBy(keyOf).toSortedMap(String.CASE_INSENSITIVE_ORDER)
    val orderedKeys = groups.keys.sortedWith(compareBy { it == DOC_NO_PERSON })
    val open = selected?.takeIf { groups.containsKey(it) }
    if (open == null) {
        // Level 1: names with document counts. Tap opens that group's documents.
        item(key = "doclist_${view.name}") {
            Spacer(Modifier.height(16.dp))
            ListCard {
                orderedKeys.forEachIndexed { index, key ->
                    if (index > 0) RowDivider()
                    val n = groups.getValue(key).size
                    ItemRow(
                        onClick = { onSelect(key) },
                        leading = { IconTile(if (view == DocumentView.BY_PERSON) Icons.Filled.Person else Icons.Filled.Description) },
                        title = { RowTitle(key) },
                        subtitle = { RowSubtitle(if (n == 1) "1 document" else "$n documents", mono = false) },
                        trailing = { RowChevron() },
                    )
                }
            }
        }
        return
    }
    val groupDocs = groups.getValue(open)
    item(key = "dochdr_${view.name}_$open") {
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { onSelect(null) }.padding(vertical = 8.dp),
        ) {
            Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = "Back to ${view.label.lowercase()} list", tint = ink())
            Spacer(Modifier.width(4.dp))
            Text("$open · ${groupDocs.size}", style = MaterialTheme.typography.titleMedium, color = ink())
        }
        Spacer(Modifier.height(4.dp))
    }
    item(key = "doccard_${view.name}_$open") {
        ListCard {
            groupDocs.forEachIndexed { index, d ->
                if (index > 0) RowDivider()
                ItemRow(
                    onClick = { onOpen(d.id) },
                    leading = { IconTile(Icons.Filled.Description) },
                    title = { RowTitle(d.name) },
                    subtitle = {
                        val parts = buildList {
                            add(DocumentCategories.groupKey(d.category))
                            if (d.personName.isNotBlank()) add(d.personName)
                            add(formatDocSize(d.sizeBytes))
                        }
                        RowSubtitle(parts.joinToString(" · "), mono = false)
                    },
                    trailing = { FavStar(favourites, "DOC", d.id); RowChevron() },
                )
            }
        }
    }
}

/* ---------------- Document metadata form (shared add/edit) ---------------- */

/** Resolves the stored category: the custom type wins when Other is chosen. */
internal fun docFinalCategory(category: String, customType: String): String =
    if (category == DocumentCategories.OTHER && customType.isNotBlank()) customType.trim() else category

/**
 * Name / category / person form shared by the add-document sheet and the
 * document-detail edit dialog, so both paths edit the same metadata.
 */
@Composable
internal fun DocumentMetaFields(
    name: String,
    onNameChange: (String) -> Unit,
    category: String,
    onCategoryChange: (String) -> Unit,
    customType: String,
    onCustomTypeChange: (String) -> Unit,
    person: String,
    onPersonChange: (String) -> Unit,
    knownPersons: List<String>,
    ownerLabel: String? = null,
) {
    Column {
        ownerLabel?.let { Text("Linked to: $it", style = MaterialTheme.typography.bodySmall); Spacer(Modifier.height(8.dp)) }
        FieldLabel("Name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = name, onValueChange = onNameChange, placeholder = "Document name")
        Spacer(Modifier.height(12.dp))
        FieldLabel("Category")
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DocumentCategories.CHOICES.forEach { c ->
                SegmentChip(c, selected = category == c, onClick = { onCategoryChange(c) })
            }
        }
        if (category == DocumentCategories.OTHER) {
            Spacer(Modifier.height(8.dp))
            FreshField(
                value = customType,
                onValueChange = onCustomTypeChange,
                placeholder = "Type (e.g. Agreement, Warranty)",
            )
        }
        Spacer(Modifier.height(12.dp))
        FieldLabel("Person (optional)")
        Spacer(Modifier.height(6.dp))
        FreshField(
            value = person,
            onValueChange = onPersonChange,
            placeholder = "Who is this document for?",
        )
        if (knownPersons.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                knownPersons.forEach { p ->
                    SegmentChip(p, selected = person == p, onClick = { onPersonChange(p) })
                }
            }
        }
    }
}

/* ---------------- Filter sheet ---------------- */

@Composable
private fun CardFilterSheet(
    cards: List<CardEntry>,
    owner: String,
    type: String,
    bank: String,
    network: String,
    matchCount: Int,
    onChange: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var o by remember { mutableStateOf(owner) }
    var t by remember { mutableStateOf(type) }
    var b by remember { mutableStateOf(bank) }
    var n by remember { mutableStateOf(network) }

    val owners = remember(cards) { cards.map { cardOwner(it) }.distinct().sorted() }
    val banks = remember(cards) { cards.map { cardBank(it) }.distinct().sorted() }
    val networks = remember(cards) { cards.map { networkLabel(it) }.distinct().sorted() }

    val previewCount = cards.count {
        (o == "All" || cardOwner(it) == o) &&
            (t == "All" || cardType(it) == t) &&
            (b == "All" || cardBank(it) == b) &&
            (n == "All" || networkLabel(it) == n)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Filter cards",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ink(),
                    modifier = Modifier.weight(1f),
                )
                EmeraldTextAction("Reset") {
                    o = "All"; t = "All"; b = "All"; n = "All"
                }
            }
            Spacer(Modifier.height(12.dp))
            FilterGroup("Owner", owners, o) { o = it }
            FilterGroup("Type", listOf("Credit", "Debit"), t) { t = it }
            FilterGroup("Bank", banks, b) { b = it }
            FilterGroup("Network", networks, n) { n = it }
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Show $previewCount cards", onClick = {
                onChange(o, t, b, n)
                onDismiss()
            })
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FilterGroup(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    if (options.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Text(
        label,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        color = ink(),
    )
    Spacer(Modifier.height(8.dp))
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            SegmentChip(
                label = (if (selected == option) "✓ " else "") + option,
                selected = selected == option,
                onClick = { onSelect(if (selected == option) "All" else option) },
            )
        }
    }
}

/* ---------------- Global search ---------------- */

@Composable
private fun VaultSearchView(
    scopedSection: Int,
    cards: List<CardEntry>,
    passwords: List<PasswordEntry>,
    ids: List<IdEntry>,
    notes: List<SecureNoteEntry>,
    banks: List<BankAccountEntry>,
    docs: List<DocumentEntry>,
    onClose: () -> Unit,
    onOpenItem: (VaultKind, Long) -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var recent by remember { mutableStateOf(VaultUiPrefs.recentSearches(context)) }
    val favourites = VaultUiPrefs.favouriteIds(context)

    val q = query.trim().lowercase()
    val inScope: (Int) -> Boolean = { scopedSection < 0 || it == scopedSection }

    val cardHits = if (inScope(0)) cards.filter { matchesCard(it, q) } else emptyList()
    val loginHits = if (inScope(1)) passwords.filter { matchesPassword(it, q) } else emptyList()
    val idHits = if (inScope(2)) ids.filter { matchesId(it, q) } else emptyList()
    val docHits = if (inScope(3)) docs.filter { matchesDoc(it, q) } else emptyList()
    val noteHits = if (inScope(4)) notes.filter { matchesNote(it, q) } else emptyList()
    val bankHits = if (inScope(5)) banks.filter { matchesBank(it, q) } else emptyList()
    val totalHits = cardHits.size + loginHits.size + idHits.size + docHits.size + noteHits.size + bankHits.size

    fun submitAndOpen(kind: VaultKind, id: Long) {
        VaultUiPrefs.addRecentSearch(context, query)
        onOpenItem(kind, id)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        BackTopBar(onBack = onClose)
        SearchField(
            value = query,
            onValueChange = { query = it },
            hint = "Search everything…",
        )
        Spacer(Modifier.height(16.dp))

        if (q.isEmpty()) {
            if (recent.isNotEmpty()) {
                SectionTitle("Recent searches")
                Spacer(Modifier.height(12.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recent.forEach { term ->
                        FilterChip(
                            label = term,
                            selected = false,
                            onClick = { query = term },
                            icon = Icons.Filled.History,
                        )
                    }
                }
            }
            return@Column
        }

        if (totalHits == 0) {
            EmptyState(
                icon = Icons.Outlined.Search,
                title = "No results for “$query”",
                body = "Check the spelling, or search by the last digits of a card or ID.",
            )
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            if (cardHits.isNotEmpty()) {
                item { SectionTitle("Cards  ${cardHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        cardHits.forEachIndexed { index, c ->
                            if (index > 0) RowDivider()
                            CardRow(c, favourites) { submitAndOpen(VaultKind.CARD, c.id) }
                        }
                    }
                }
            }
            if (loginHits.isNotEmpty()) {
                item { Spacer(Modifier.height(16.dp)); SectionTitle("Logins  ${loginHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        loginHits.forEachIndexed { index, p ->
                            if (index > 0) RowDivider()
                            ItemRow(
                                onClick = { submitAndOpen(VaultKind.LOGIN, p.id) },
                                leading = { IconTile(Icons.Filled.Key) },
                                title = { RowTitle(p.title) },
                                subtitle = { RowSubtitle(p.username, mono = true) },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
            if (idHits.isNotEmpty()) {
                item { Spacer(Modifier.height(16.dp)); SectionTitle("IDs  ${idHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        idHits.forEachIndexed { index, i ->
                            if (index > 0) RowDivider()
                            ItemRow(
                                onClick = { submitAndOpen(VaultKind.ID, i.id) },
                                leading = { IconTile(Icons.Filled.Badge) },
                                title = { RowTitle(i.label) },
                                subtitle = { RowSubtitle(i.idType) },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
            if (docHits.isNotEmpty()) {
                item { Spacer(Modifier.height(16.dp)); SectionTitle("Documents  ${docHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        docHits.forEachIndexed { index, d ->
                            if (index > 0) RowDivider()
                            ItemRow(
                                onClick = { submitAndOpen(VaultKind.DOC, d.id) },
                                leading = { IconTile(Icons.Filled.Description) },
                                title = { RowTitle(d.name) },
                                subtitle = { RowSubtitle("${d.category} · ${formatDocSize(d.sizeBytes)}") },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
            if (noteHits.isNotEmpty()) {
                item { Spacer(Modifier.height(16.dp)); SectionTitle("Notes  ${noteHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        noteHits.forEachIndexed { index, n ->
                            if (index > 0) RowDivider()
                            ItemRow(
                                onClick = { submitAndOpen(VaultKind.NOTE, n.id) },
                                leading = { IconTile(Icons.Filled.NoteAlt) },
                                title = { RowTitle(n.title) },
                                subtitle = { RowSubtitle("Secure note") },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
            if (bankHits.isNotEmpty()) {
                item { Spacer(Modifier.height(16.dp)); SectionTitle("Banks  ${bankHits.size}"); Spacer(Modifier.height(8.dp)) }
                item {
                    ListCard {
                        bankHits.forEachIndexed { index, b ->
                            if (index > 0) RowDivider()
                            ItemRow(
                                onClick = { submitAndOpen(VaultKind.BANK, b.id) },
                                leading = { IconTile(Icons.Filled.AccountBalance) },
                                title = { RowTitle(b.label) },
                                subtitle = { RowSubtitle(b.bankName) },
                                trailing = { RowChevron() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ---------------- Document helpers ---------------- */

fun formatDocSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    return "%.1f MB".format(kb / 1024)
}

fun formatDocDate(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochMillis))

/**
 * Fresh-styled file picker host: pick a file, confirm name + category,
 * encrypt into the vault. Registers into [PickTriggerRegistry] while composed.
 */
@Composable
fun DocumentPickerHostFresh(
    ownerType: String? = null,
    ownerId: Long? = null,
    onMessage: ((String) -> Unit)? = null,
    autoPick: Boolean = false,
    onPickConsumed: () -> Unit = {},
    onSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var pendingMime by remember { mutableStateOf("*/*") }
    var showMeta by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var pendingOwner by remember { mutableStateOf<app.finman.documents.DocumentOwner?>(null) }
    val epoch = remember(ownerType, ownerId) { app.finman.backup.VaultRestoreGate.epoch }
    val report: (String) -> Unit = { message ->
        if (onMessage != null) onMessage(message)
        else android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        scope.launch(Dispatchers.IO) {
            try {
                val (name, _, mime) = queryFileMeta(context, uri)
                val owner = app.finman.documents.DocumentOperations.readOwner(context, ownerType, ownerId, epoch)
                withContext(Dispatchers.Main) {
                    pendingUri = uri; pendingName = name; pendingMime = mime.ifEmpty { "*/*" }
                    pendingOwner = owner; showMeta = true
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                withContext(Dispatchers.Main) { report("Couldn't read this document: ${failure.message ?: "try choosing it again"}") }
            } finally { withContext(Dispatchers.Main) { working = false } }
        }
    }
    DisposableEffect(launcher) {
        val unregister = PickTriggerRegistry.register {
            if (!working) launcher.launch("*/*") else report("A document is still being prepared or saved.")
        }
        onDispose { unregister() }
    }

    // A single shell-level host consumes this request before launching.
    // It is independent of outgoing/incoming animated Vault entries.
    androidx.compose.runtime.LaunchedEffect(autoPick) {
        if (autoPick) {
            onPickConsumed()
            if (!working) launcher.launch("*/*") else report("A document is still being prepared or saved.")
        }
    }

    if (showMeta && pendingUri != null) {
        var name by remember { mutableStateOf(pendingName) }
        var category by remember { mutableStateOf(DocumentCategories.OTHER) }
        var customType by remember { mutableStateOf("") }
        var person by remember { mutableStateOf("") }
        // Previously used person names, offered as one-tap chips ("select
        // previous available names or new name", user scope 21 Nov 2026).
        val existingDocs by FinManDatabase.get(context).documentDao()
            .observeAll().collectAsState(initial = emptyList())
        val knownPersons = existingDocs
            .map { it.personName.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        DocumentMetaDialog(
            title = "Add document",
            onSave = {
                    val uri = pendingUri ?: return@DocumentMetaDialog
                    val finalName = name.trim()
                    if (finalName.isEmpty()) { report("Give this document a name."); return@DocumentMetaDialog }
                    val draft = app.finman.documents.NewDocument(finalName, docFinalCategory(category, customType), person.trim(), pendingMime, pendingOwner)
                    showMeta = false
                    pendingUri = null
                    working = true
                    scope.launch(Dispatchers.IO) {
                        try {
                            app.finman.documents.DocumentOperations.add(context, draft, epoch, open = {
                                context.contentResolver.openInputStream(uri) ?: error("Couldn't read the chosen file.")
                            })
                            withContext(Dispatchers.Main) { onSaved(); report("Added $finalName.") }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            withContext(Dispatchers.Main) { report("Couldn't add this document: ${failure.message ?: "check storage and try again"}") }
                        } finally { withContext(Dispatchers.Main) { working = false } }
                    }
            },
            onCancel = { showMeta = false; pendingUri = null },
        ) {
            DocumentMetaFields(
                name = name, onNameChange = { name = it },
                category = category, onCategoryChange = { category = it },
                customType = customType, onCustomTypeChange = { customType = it },
                person = person, onPersonChange = { person = it },
                knownPersons = knownPersons,
                ownerLabel = pendingOwner?.label,
            )
        }
    }
}


/** Shared dialog shell for adding a document with its metadata fields. */
@Composable
internal fun DocumentMetaDialog(
    title: String,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    fields: @Composable () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = fields,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onSave) { Text("Save", color = emerald()) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancel", color = ink2()) }
        },
    )
}
