@file:OptIn(ExperimentalFoundationApi::class)

package app.finman.ui.home

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.ui.components.EmptyListHint
import app.finman.ui.docs.DocumentRow
import app.finman.ui.docs.DocumentsTab
import app.finman.util.CardNetwork
import app.finman.util.Clipboard
import app.finman.util.detectNetwork
import app.finman.util.maskPan

/**
 * Bottom clearance for every list under the Scaffold FAB, so the last row
 * always scrolls clear of the + button: 56dp (FAB height) + 16dp (Scaffold
 * gap between FAB and content edge) + 16dp breathing room = 88dp.
 */
val VaultFabClearance = 88.dp

/** Vault type filter. Ordinals are persisted via rememberSaveable. */
enum class VaultFilter(val label: String) {
    ALL("All"),
    CARDS("Cards"),
    LOGINS("Logins"),
    IDS("IDs"),
    DOCS("Docs"),
}

private enum class CardSort(val label: String) {
    AZ("A–Z"),
    RECENT("Recently added"),
    EXPIRING("Expiring soon"),
}

/**
 * UI-only vault state kept in SharedPreferences — no Room schema change.
 * Favourites are stored as a set of "KIND:id" keys (CARD / LOGIN / ID / DOC);
 * recent searches as a single separator-joined string, newest first.
 */
object VaultUiPrefs {
    private const val PREFS = "finman_vault_ui"
    private const val KEY_FAVOURITES = "favourites"
    private const val KEY_RECENT_SEARCHES = "recent_searches"
    private const val KEY_SECURITY_BANNER_DISMISSED = "security_banner_dismissed"
    private const val MAX_RECENT_SEARCHES = 8
    private const val SEARCH_SEPARATOR = "\u001f"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun favouriteKey(kind: String, id: Long) = "$kind:$id"

    fun favouriteIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVOURITES, emptySet())?.toSet() ?: emptySet()

    /** Toggles the favourite and returns the new state. */
    fun toggleFavourite(context: Context, kind: String, id: Long): Boolean {
        val key = favouriteKey(kind, id)
        val next = favouriteIds(context).toMutableSet()
        val nowFav = if (key in next) {
            next.remove(key); false
        } else {
            next.add(key); true
        }
        prefs(context).edit().putStringSet(KEY_FAVOURITES, next).apply()
        return nowFav
    }

    fun recentSearches(context: Context): List<String> =
        prefs(context).getString(KEY_RECENT_SEARCHES, "")
            ?.split(SEARCH_SEPARATOR)?.filter { it.isNotEmpty() } ?: emptyList()

    fun addRecentSearch(context: Context, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + recentSearches(context).filter { !it.equals(q, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)
        prefs(context).edit().putString(KEY_RECENT_SEARCHES, next.joinToString(SEARCH_SEPARATOR))
            .apply()
    }

    fun isSecurityBannerDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SECURITY_BANNER_DISMISSED, false)

    fun dismissSecurityBanner(context: Context) {
        prefs(context).edit().putBoolean(KEY_SECURITY_BANNER_DISMISSED, true).apply()
    }
}

// ---------------------------------------------------------------------------
// Card network detection lives in util/CardNetwork.kt (detectNetwork /
// luhnValid / formatCardNumber) — this file uses the shared ones. The local
// fallback enum/detector that used to live here is deleted; the shared
// detector is also stricter (Discover 6011/644–649 checked before RuPay,
// Diners 300–305/39, RuPay 353/356).
// ---------------------------------------------------------------------------

/** Short badge text for a network ("MC", "AMEX", …). Shared CardNetwork has no short label. */
private fun networkShort(network: CardNetwork): String = when (network) {
    CardNetwork.VISA -> "VISA"
    CardNetwork.MASTERCARD -> "MC"
    CardNetwork.AMEX -> "AMEX"
    CardNetwork.RUPAY -> "RuPay"
    CardNetwork.DINERS -> "DINERS"
    CardNetwork.DISCOVER -> "DISC"
    CardNetwork.UNKNOWN -> "CARD"
}

// ---------------------------------------------------------------------------
// Derived card attributes.
//
// CardEntry has NO owner / bank / card-type column, and adding one would be
// a Room schema change (owned by another worker). Until then these are
// heuristics over the label and holder name — the same place the owner is
// encoded today ("BOB Eterna Anshika", "Amex Gold Add-on"):
//  - owner: "Anshika" when the label or holder name says so, else "Nandan".
//  - bank: longest known-bank token found in the label (word-boundary match
//    for short tokens like "AU", so "Aurum" does not match AU).
//  - type: explicit "debit"/"credit" in the label wins; Amex is credit;
//    anything else defaults to Credit (most vault cards are credit).
// ---------------------------------------------------------------------------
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

private fun deriveBank(card: CardEntry): String {
    val hay = "${card.label} ${card.holderName}"
    return KNOWN_BANKS.filter { (token, _) -> tokenMatches(hay, token) }
        .maxByOrNull { it.first.length }?.second ?: "Other"
}

private fun deriveOwner(card: CardEntry): String =
    if (card.label.contains("Anshika", ignoreCase = true) ||
        card.holderName.contains("Anshika", ignoreCase = true)
    ) {
        "Anshika"
    } else {
        "Nandan"
    }

private fun deriveCardType(card: CardEntry): String = when {
    card.label.contains("debit", ignoreCase = true) -> "Debit"
    card.label.contains("credit", ignoreCase = true) -> "Credit"
    detectNetwork(card.number) == CardNetwork.AMEX -> "Credit"
    else -> "Credit"
}

// ---------------------------------------------------------------------------
// In-memory matching. The live search path is in-memory because it must match
// derived fields (network, bank, last-4) that are not Room columns; the DAO
// LIKE queries in VaultDao/DocumentDao cover the stored columns for direct
// callers. Search is case-insensitive; a digits-only query matches the raw
// card/ID number ("1008" finds ••1008).
// ---------------------------------------------------------------------------
fun matchesCard(card: CardEntry, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    val digits = q.filter(Char::isDigit)
    return card.label.lowercase().contains(q) ||
        card.holderName.lowercase().contains(q) ||
        deriveBank(card).lowercase().contains(q) ||
        detectNetwork(card.number).displayName.lowercase().contains(q) ||
        (digits.isNotEmpty() && card.number.filter(Char::isDigit).contains(digits))
}

fun matchesPassword(pw: PasswordEntry, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    return pw.title.lowercase().contains(q) ||
        pw.username.lowercase().contains(q) ||
        pw.url.lowercase().contains(q)
}

fun matchesId(id: IdEntry, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    val digits = q.filter(Char::isDigit)
    return id.label.lowercase().contains(q) ||
        id.idType.lowercase().contains(q) ||
        id.nameOnId.lowercase().contains(q) ||
        (digits.isNotEmpty() && id.idNumber.filter(Char::isDigit).contains(digits))
}

fun matchesDoc(doc: DocumentEntry, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    return doc.name.lowercase().contains(q) ||
        doc.category.lowercase().contains(q)
}

private fun expirySortKey(card: CardEntry) = card.expiryYear * 12 + card.expiryMonth

private fun expiryText(card: CardEntry): String =
    "Exp %02d/%02d".format(card.expiryMonth, card.expiryYear % 100)

/** Sticky list-group header. Background is opaque so rows don't show through. */
@Composable
fun VaultSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 12.dp, bottom = 4.dp),
    )
}

/**
 * Vault: persistent search, filter pills with live counts, card sub-filters,
 * favourites pinned on top, sort, and sticky headers. Docs live here as the
 * 4th segment (see [DocumentsTab]) instead of a separate bottom tab.
 *
 * `filter` is hoisted in HomeScreen (the Home counters and the FAB target
 * both set it); `section` is the last-selected concrete type and drives the
 * FAB action — selecting "All" leaves it untouched.
 */
@Composable
fun VaultTab(
    filter: Int,
    onFilterChange: (Int) -> Unit,
    onSectionChange: (Int) -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
    onOpenDoc: (DocumentEntry) -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val docDao = remember { FinManDatabase.get(context).documentDao() }
    val cards by dao.observeCards().collectAsState(initial = emptyList())
    val passwords by dao.observePasswords().collectAsState(initial = emptyList())
    val ids by dao.observeIds().collectAsState(initial = emptyList())
    val docs by docDao.observeAll().collectAsState(initial = emptyList())

    var query by rememberSaveable { mutableStateOf("") }
    var ownerFilter by rememberSaveable { mutableIntStateOf(0) } // 0 All, 1 Nandan, 2 Anshika
    var typeFilter by rememberSaveable { mutableIntStateOf(0) } // 0 All, 1 Credit, 2 Debit
    var bankFilter by rememberSaveable { mutableStateOf("All") }
    var networkFilter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableIntStateOf(CardSort.AZ.ordinal) }
    var favVersion by remember { mutableIntStateOf(0) }
    var searchVersion by remember { mutableIntStateOf(0) }
    // List states are saveable so the inner NavHost's saveState/restoreState
    // brings the scroll position back when switching tabs.
    val allListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val cardsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val loginsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val idsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    val favourites = remember(favVersion) { VaultUiPrefs.favouriteIds(context) }
    val recentSearches = remember(searchVersion) { VaultUiPrefs.recentSearches(context) }

    val activeFilter = VaultFilter.entries.getOrElse(filter) { VaultFilter.ALL }
    val activeSort = CardSort.entries.getOrElse(sort) { CardSort.AZ }
    val searching = query.isNotBlank()

    val visibleCards = cards
        .filter { card ->
            matchesCard(card, query) &&
                (ownerFilter == 0 || deriveOwner(card) == if (ownerFilter == 1) "Nandan" else "Anshika") &&
                (typeFilter == 0 || deriveCardType(card) == if (typeFilter == 1) "Credit" else "Debit") &&
                (bankFilter == "All" || deriveBank(card) == bankFilter) &&
                (networkFilter == "All" || detectNetwork(card.number).displayName == networkFilter)
        }
        .let { list ->
            when (activeSort) {
                CardSort.AZ -> list.sortedBy { it.label.lowercase() }
                CardSort.RECENT -> list.sortedByDescending { it.createdAt }
                CardSort.EXPIRING -> list.sortedBy { expirySortKey(it) }
            }
        }
    val visiblePasswords = passwords
        .filter { matchesPassword(it, query) }
        .let { list ->
            when (activeSort) {
                CardSort.AZ -> list.sortedBy { it.title.lowercase() }
                // Logins have no expiry; expiring-soon falls back to recent.
                else -> list.sortedByDescending { it.createdAt }
            }
        }
    val visibleIds = ids
        .filter { matchesId(it, query) }
        .let { list ->
            when (activeSort) {
                CardSort.AZ -> list.sortedBy { it.label.lowercase() }
                else -> list.sortedByDescending { it.createdAt }
            }
        }
    val visibleDocs = docs.filter { matchesDoc(it, query) }
    val totalVisible = visibleCards.size + visiblePasswords.size + visibleIds.size + visibleDocs.size

    val banksPresent = remember(cards) {
        listOf("All") + cards.map { deriveBank(it) }.distinct().sorted()
    }
    val networksPresent = remember(cards) {
        listOf("All") + cards.map { detectNetwork(it.number).displayName }.distinct().sorted()
    }

    fun submitSearch() {
        if (query.isNotBlank()) {
            VaultUiPrefs.addRecentSearch(context, query)
            searchVersion++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        if (activeFilter != VaultFilter.DOCS) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search cards, logins, IDs, or docs…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
            if (query.isBlank() && recentSearches.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    item {
                        Text(
                            "Recent:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(recentSearches) { past ->
                        SuggestionChip(
                            onClick = { query = past },
                            label = { Text(past, maxLines = 1) },
                        )
                    }
                }
            }
        }

        // Filter pills with live counts — never hardcoded.
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            items(VaultFilter.entries) { f ->
                val count = when (f) {
                    VaultFilter.ALL -> cards.size + passwords.size + ids.size + docs.size
                    VaultFilter.CARDS -> cards.size
                    VaultFilter.LOGINS -> passwords.size
                    VaultFilter.IDS -> ids.size
                    VaultFilter.DOCS -> docs.size
                }
                FilterChip(
                    selected = activeFilter == f,
                    onClick = {
                        onFilterChange(f.ordinal)
                        if (f != VaultFilter.ALL) {
                            onSectionChange(
                                when (f) {
                                    VaultFilter.CARDS -> 0
                                    VaultFilter.LOGINS -> 1
                                    VaultFilter.IDS -> 2
                                    VaultFilter.DOCS -> 3
                                    else -> 0
                                },
                            )
                        }
                    },
                    label = { Text("${f.label} · $count") },
                )
            }
        }

        if (activeFilter == VaultFilter.CARDS) {
            // Card sub-filters: owner, Credit/Debit, bank, network.
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                item {
                    Text(
                        "Owner",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                listOf("All" to 0, "Nandan" to 1, "Anshika" to 2).forEach { (label, value) ->
                    item {
                        FilterChip(
                            selected = ownerFilter == value,
                            onClick = { ownerFilter = value },
                            label = { Text(label) },
                        )
                    }
                }
                item {
                    Text(
                        "Type",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                listOf("All" to 0, "Credit" to 1, "Debit" to 2).forEach { (label, value) ->
                    item {
                        FilterChip(
                            selected = typeFilter == value,
                            onClick = { typeFilter = value },
                            label = { Text(label) },
                        )
                    }
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                item {
                    Text(
                        "Bank",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                banksPresent.forEach { bank ->
                    item {
                        FilterChip(
                            selected = bankFilter == bank,
                            onClick = { bankFilter = bank },
                            label = { Text(bank) },
                        )
                    }
                }
                item {
                    Text(
                        "Network",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                networksPresent.forEach { network ->
                    item {
                        FilterChip(
                            selected = networkFilter == network,
                            onClick = { networkFilter = network },
                            label = { Text(network) },
                        )
                    }
                }
            }
        }

        when (activeFilter) {
            VaultFilter.DOCS -> {
                // Docs has its own search + category chips inside DocumentsTab;
                // the Vault search field above is hidden for this segment.
                DocumentsTab(
                    modifier = Modifier.weight(1f),
                    onShowMessage = onShowMessage,
                )
            }
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (searching) {
                            "$totalVisible result${if (totalVisible == 1) "" else "s"} for “${query.trim()}”"
                        } else {
                            "$totalVisible item${if (totalVisible == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    SortMenu(sort = activeSort, onSortChange = { sort = it.ordinal })
                }
                val toggleFav: (String, Long) -> Unit = { kind, id ->
                    VaultUiPrefs.toggleFavourite(context, kind, id)
                    favVersion++
                }
                when (activeFilter) {
                    VaultFilter.ALL -> {
                        if (totalVisible == 0) {
                            EmptyListHint(
                                if (searching) "No results for “${query.trim()}”."
                                else "Vault is empty.\nTap + to add your first item.",
                                Icons.Filled.CreditCard,
                            )
                        } else {
                            LazyColumn(
                                state = allListState,
                                contentPadding = PaddingValues(bottom = VaultFabClearance),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                // Favourites pinned on top within each group.
                                val (favCards, restCards) = visibleCards.partition {
                                    VaultUiPrefs.favouriteKey("CARD", it.id) in favourites
                                }
                                val (favPasswords, restPasswords) = visiblePasswords.partition {
                                    VaultUiPrefs.favouriteKey("LOGIN", it.id) in favourites
                                }
                                val (favIds, restIds) = visibleIds.partition {
                                    VaultUiPrefs.favouriteKey("ID", it.id) in favourites
                                }
                                val (favDocs, restDocs) = visibleDocs.partition {
                                    VaultUiPrefs.favouriteKey("DOC", it.id) in favourites
                                }
                                if (visibleCards.isNotEmpty()) {
                                    stickyHeader { VaultSectionHeader("Cards · ${visibleCards.size}") }
                                    if (favCards.isNotEmpty()) {
                                        stickyHeader { VaultSectionHeader("Pinned") }
                                        items(favCards, key = { "c${it.id}" }) { card ->
                                            CardRow(
                                                card = card,
                                                isFavourite = true,
                                                onToggleFavourite = { toggleFav("CARD", card.id) },
                                                onOpen = { onOpenCard(card.id) },
                                            )
                                        }
                                    }
                                    items(restCards, key = { "c${it.id}" }) { card ->
                                        CardRow(
                                            card = card,
                                            isFavourite = false,
                                            onToggleFavourite = { toggleFav("CARD", card.id) },
                                            onOpen = { onOpenCard(card.id) },
                                        )
                                    }
                                }
                                if (visiblePasswords.isNotEmpty()) {
                                    stickyHeader { VaultSectionHeader("Logins · ${visiblePasswords.size}") }
                                    if (favPasswords.isNotEmpty()) {
                                        stickyHeader { VaultSectionHeader("Pinned") }
                                        items(favPasswords, key = { "p${it.id}" }) { pw ->
                                            LoginRow(
                                                pw = pw,
                                                isFavourite = true,
                                                onToggleFavourite = { toggleFav("LOGIN", pw.id) },
                                                onOpen = { onOpenPassword(pw.id) },
                                            )
                                        }
                                    }
                                    items(restPasswords, key = { "p${it.id}" }) { pw ->
                                        LoginRow(
                                            pw = pw,
                                            isFavourite = false,
                                            onToggleFavourite = { toggleFav("LOGIN", pw.id) },
                                            onOpen = { onOpenPassword(pw.id) },
                                        )
                                    }
                                }
                                if (visibleIds.isNotEmpty()) {
                                    stickyHeader { VaultSectionHeader("IDs · ${visibleIds.size}") }
                                    if (favIds.isNotEmpty()) {
                                        stickyHeader { VaultSectionHeader("Pinned") }
                                        items(favIds, key = { "i${it.id}" }) { id ->
                                            IdRow(
                                                id = id,
                                                isFavourite = true,
                                                onToggleFavourite = { toggleFav("ID", id.id) },
                                                onOpen = { onOpenId(id.id) },
                                            )
                                        }
                                    }
                                    items(restIds, key = { "i${it.id}" }) { id ->
                                        IdRow(
                                            id = id,
                                            isFavourite = false,
                                            onToggleFavourite = { toggleFav("ID", id.id) },
                                            onOpen = { onOpenId(id.id) },
                                        )
                                    }
                                }
                                if (visibleDocs.isNotEmpty()) {
                                    stickyHeader { VaultSectionHeader("Docs · ${visibleDocs.size}") }
                                    if (favDocs.isNotEmpty()) {
                                        stickyHeader { VaultSectionHeader("Pinned") }
                                        items(favDocs, key = { "d${it.id}" }) { doc ->
                                            DocumentRow(
                                                doc = doc,
                                                onOpen = { onOpenDoc(doc) },
                                                onDelete = null, // delete lives in the Docs segment
                                                isFavourite = true,
                                                onToggleFavourite = { toggleFav("DOC", doc.id) },
                                            )
                                        }
                                    }
                                    items(restDocs, key = { "d${it.id}" }) { doc ->
                                        DocumentRow(
                                            doc = doc,
                                            onOpen = { onOpenDoc(doc) },
                                            onDelete = null, // delete lives in the Docs segment
                                            isFavourite = false,
                                            onToggleFavourite = { toggleFav("DOC", doc.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    VaultFilter.CARDS -> {
                        CardList(
                            cards = visibleCards,
                            listState = cardsListState,
                            sort = activeSort,
                            favourites = favourites,
                            onToggleFavourite = { toggleFav("CARD", it) },
                            onOpenCard = onOpenCard,
                            searching = searching,
                            query = query.trim(),
                        )
                    }
                    VaultFilter.LOGINS -> {
                        if (visiblePasswords.isEmpty()) {
                            EmptyListHint(
                                if (searching) "No logins match “${query.trim()}”."
                                else "No logins yet.\nTap + to add your first login.",
                                Icons.Filled.Key,
                            )
                        } else {
                            LazyColumn(
                                state = loginsListState,
                                contentPadding = PaddingValues(bottom = VaultFabClearance),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                groupedItems(
                                    items = visiblePasswords,
                                    sort = activeSort,
                                    titleOf = { it.title },
                                    idOf = { it.id },
                                    favourites = favourites,
                                    favKind = "LOGIN",
                                ) { pw ->
                                    LoginRow(
                                        pw = pw,
                                        isFavourite = VaultUiPrefs.favouriteKey("LOGIN", pw.id) in favourites,
                                        onToggleFavourite = { toggleFav("LOGIN", pw.id) },
                                        onOpen = { onOpenPassword(pw.id) },
                                    )
                                }
                            }
                        }
                    }
                    VaultFilter.IDS -> {
                        if (visibleIds.isEmpty()) {
                            EmptyListHint(
                                if (searching) "No IDs match “${query.trim()}”."
                                else "No IDs yet.\nTap + to add your first ID.",
                                Icons.Filled.Badge,
                            )
                        } else {
                            LazyColumn(
                                state = idsListState,
                                contentPadding = PaddingValues(bottom = VaultFabClearance),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                groupedItems(
                                    items = visibleIds,
                                    sort = activeSort,
                                    titleOf = { it.label },
                                    idOf = { it.id },
                                    favourites = favourites,
                                    favKind = "ID",
                                ) { id ->
                                    IdRow(
                                        id = id,
                                        isFavourite = VaultUiPrefs.favouriteKey("ID", id.id) in favourites,
                                        onToggleFavourite = { toggleFav("ID", id.id) },
                                        onOpen = { onOpenId(id.id) },
                                    )
                                }
                            }
                        }
                    }
                    VaultFilter.DOCS -> Unit // handled above
                }
            }
        }
    }
}

@Composable
private fun SortMenu(sort: CardSort, onSortChange: (CardSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text("Sort: ${sort.label}")
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CardSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = { onSortChange(option); open = false },
                )
            }
        }
    }
}

/**
 * Groups a flat list for a LazyColumn: favourites under a sticky "Pinned"
 * header first, then — for A–Z — sticky letter headers over the rest; for
 * other sorts the rest follows with no header.
 */
private fun <T> androidx.compose.foundation.lazy.LazyListScope.groupedItems(
    items: List<T>,
    sort: CardSort,
    titleOf: (T) -> String,
    idOf: (T) -> Long,
    favourites: Set<String>,
    favKind: String,
    row: @Composable (T) -> Unit,
) {
    val (fav, rest) = items.partition { VaultUiPrefs.favouriteKey(favKind, idOf(it)) in favourites }
    if (fav.isNotEmpty()) {
        stickyHeader { VaultSectionHeader("Pinned") }
        items(fav, key = { idOf(it) }) { row(it) }
    }
    if (sort == CardSort.AZ) {
        rest.groupBy { titleOf(it).firstOrNull()?.uppercaseChar()?.toString() ?: "#" }
            .toSortedMap()
            .forEach { (letter, group) ->
                stickyHeader { VaultSectionHeader(letter) }
                items(group, key = { idOf(it) }) { row(it) }
            }
    } else {
        items(rest, key = { idOf(it) }) { row(it) }
    }
}

@Composable
private fun CardList(
    cards: List<CardEntry>,
    listState: LazyListState,
    sort: CardSort,
    favourites: Set<String>,
    onToggleFavourite: (Long) -> Unit,
    onOpenCard: (Long) -> Unit,
    searching: Boolean,
    query: String,
) {
    if (cards.isEmpty()) {
        EmptyListHint(
            if (searching) "No cards match “$query”."
            else "No cards yet.\nTap + to add your first card.",
            Icons.Filled.CreditCard,
        )
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = VaultFabClearance),
            modifier = Modifier.fillMaxSize(),
        ) {
            groupedItems(
                items = cards,
                sort = sort,
                titleOf = { it.label },
                idOf = { it.id },
                favourites = favourites,
                favKind = "CARD",
            ) { card ->
                CardRow(
                    card = card,
                    isFavourite = VaultUiPrefs.favouriteKey("CARD", card.id) in favourites,
                    onToggleFavourite = { onToggleFavourite(card.id) },
                    onOpen = { onOpenCard(card.id) },
                )
            }
        }
    }
}

@Composable
private fun NetworkBadge(network: CardNetwork) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(6.dp),
        tonalElevation = 0.dp,
    ) {
        Text(
            networkShort(network),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun HolderPill(card: CardEntry) {
    val text = if (card.label.contains("add-on", ignoreCase = true)) {
        "Add-on"
    } else {
        card.holderName.trim().split(" ").firstOrNull()?.takeIf { it.isNotBlank() } ?: return
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(6.dp),
        tonalElevation = 0.dp,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun FavouriteStar(
    isFavourite: Boolean,
    onToggle: () -> Unit,
    description: String,
) {
    IconButton(onClick = onToggle, modifier = Modifier.size(36.dp)) {
        Icon(
            if (isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = if (isFavourite) "Unpin $description" else "Pin $description",
            tint = if (isFavourite) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Compact card row: network badge, name + holder/add-on pill, masked number + expiry, 1-tap copies. */
@Composable
private fun CardRow(
    card: CardEntry,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onOpen() },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkBadge(detectNetwork(card.number))
                Spacer(Modifier.width(8.dp))
                Text(
                    card.label,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                HolderPill(card)
                FavouriteStar(
                    isFavourite = isFavourite,
                    onToggle = onToggleFavourite,
                    description = card.label,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${maskPan(card.number)} · ${expiryText(card)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        Clipboard.copy(context, "Card number", card.number.filter(Char::isDigit))
                    },
                    enabled = card.number.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Number", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = { Clipboard.copy(context, "CVV", card.cvv) },
                    enabled = card.cvv.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CVV", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Compact login row: monogram, title + username, copy username / password. */
@Composable
private fun LoginRow(
    pw: PasswordEntry,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onOpen() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    pw.title.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(pw.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pw.username.ifBlank { pw.url },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FavouriteStar(
                isFavourite = isFavourite,
                onToggle = onToggleFavourite,
                description = pw.title,
            )
            IconButton(
                onClick = { Clipboard.copy(context, "Username", pw.username) },
                enabled = pw.username.isNotBlank(),
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Filled.Person, contentDescription = "Copy username")
            }
            IconButton(
                onClick = { Clipboard.copy(context, "Password", pw.password) },
                enabled = pw.password.isNotBlank(),
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Filled.Key, contentDescription = "Copy password")
            }
        }
    }
}

/** Compact ID row: type badge, label, masked number, copy. */
@Composable
private fun IdRow(
    id: IdEntry,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onOpen() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Badge,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(id.label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${id.idType} · ${maskPan(id.idNumber)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FavouriteStar(
                isFavourite = isFavourite,
                onToggle = onToggleFavourite,
                description = id.label,
            )
            IconButton(
                onClick = { Clipboard.copy(context, "ID number", id.idNumber) },
                enabled = id.idNumber.isNotBlank(),
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy ID number")
            }
        }
    }
}
