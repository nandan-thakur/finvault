@file:OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)

package app.finman.ui.home

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finman.data.CardEntry
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.VaultSkeletonList
import app.finman.ui.docs.DocumentRow
import app.finman.ui.docs.DocumentsTab
import app.finman.ui.theme.ScreenEnter
import app.finman.ui.theme.ScreenExit
import app.finman.ui.theme.pressScale
import app.finman.ui.theme.rememberPressScale
import app.finman.ui.theme.vaultSharedBounds
import app.finman.ui.theme.vaultSharedElement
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

fun matchesNote(note: SecureNoteEntry, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    return note.title.lowercase().contains(q) ||
        note.body.lowercase().contains(q)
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

/** Category metadata for the landing list and category views: 0 Cards, 1 Logins, 2 IDs, 3 Docs. */
private data class VaultCategory(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val count: Int,
)

/**
 * Vault: a 1Password-style Categories landing, a thin 44dp search bar,
 * cross-category search results grouped by category, and per-category
 * lists. Card sub-filters (owner / type / bank / network) live in a bottom
 * sheet opened from the Cards category; Logins, IDs, Notes and Docs have no
 * sub-filters, only Sort. Docs live here as the 4th category and Notes as
 * the 5th (see [DocumentsTab]) instead of separate bottom tabs. There is
 * deliberately no mixed all-items list and no category pill row.
 *
 * `requestedSection` is a one-shot request from HomeScreen (-1 = none):
 * Home counters and Browse-vault cards set it so the Vault tab opens
 * directly into that category. VaultTab consumes it via
 * [onRequestedSectionConsumed]; backing out of a category to the landing
 * leaves it consumed. [onSectionChange] reports the currently open
 * category (0–4), or -1 when the user is back on the Categories landing,
 * so HomeScreen's FAB can tell the landing apart from a category: on the
 * landing the FAB opens the add-chooser, inside a category it adds that
 * category's type. [resetToken] is bumped
 * by HomeScreen on every plain bottom-nav tap on Vault (no pending
 * deep-link request): VaultTab clears its open category and returns to
 * the Categories landing, so the tab never re-opens a stale category.
 * Each token value is handled exactly once (see lastResetToken): the
 * reset effect re-runs on every (re)composition, so re-handling an old
 * value would wipe a deep link applied by the effect above it.
 * [autoPickDoc] is a one-shot request from the landing's add-chooser to
 * open the document file picker once the Docs tab is composed; it is
 * consumed via [onDocPickConsumed].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VaultTab(
    // Shared-transition scope from MainActivity's SharedTransitionLayout
    // plus the "home" destination's AnimatedVisibilityScope: item rows
    // share bounds/titles with the detail screens through these
    // (DESIGN_LANGUAGE.md §2). The in-tab landing ↔ list switch uses
    // AnimatedContent/AnimatedVisibility scopes instead (see below).
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    requestedSection: Int,
    onRequestedSectionConsumed: () -> Unit,
    resetToken: Int = 0,
    onSectionChange: (Int) -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenDoc: (DocumentEntry) -> Unit,
    onShowMessage: (String) -> Unit = {},
    autoPickDoc: Boolean = false,
    onDocPickConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val docDao = remember { FinManDatabase.get(context).documentDao() }
    // No loading signal exists on the Room Flows, so "no data emitted yet"
    // is the trigger: collectAsState(initial = null) stays null until the
    // first query result lands after unlock, and the skeleton shows until
    // then. An empty vault emits an empty list, not null, so the skeleton
    // never replaces a genuinely empty list.
    val cardsOrNull by dao.observeCards().collectAsState(initial = null)
    val passwordsOrNull by dao.observePasswords().collectAsState(initial = null)
    val idsOrNull by dao.observeIds().collectAsState(initial = null)
    val notesOrNull by dao.observeNotes().collectAsState(initial = null)
    val docsOrNull by docDao.observeAll().collectAsState(initial = null)
    val vaultLoading = cardsOrNull == null || passwordsOrNull == null ||
        idsOrNull == null || notesOrNull == null || docsOrNull == null
    val cards = cardsOrNull.orEmpty()
    val passwords = passwordsOrNull.orEmpty()
    val ids = idsOrNull.orEmpty()
    val notes = notesOrNull.orEmpty()
    val docs = docsOrNull.orEmpty()

    var query by rememberSaveable { mutableStateOf("") }
    var ownerFilter by rememberSaveable { mutableIntStateOf(0) } // 0 All, 1 Nandan, 2 Anshika
    var typeFilter by rememberSaveable { mutableIntStateOf(0) } // 0 All, 1 Credit, 2 Debit
    var bankFilter by rememberSaveable { mutableStateOf("All") }
    var networkFilter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableIntStateOf(CardSort.AZ.ordinal) }
    var favVersion by remember { mutableIntStateOf(0) }
    var searchVersion by remember { mutableIntStateOf(0) }
    // null = Categories landing; 0–4 = that category's item list.
    var selectedSection by rememberSaveable { mutableStateOf<Int?>(null) }
    // Last reset token already handled (rememberSaveable, not remember: the
    // NavHost pops this destination on tab switches and restoreState brings
    // it back, so a plain remember would forget the handled value and the
    // reset below would re-fire on every re-entry).
    var lastResetToken by rememberSaveable { mutableIntStateOf(0) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()
    // List states are saveable so the inner NavHost's saveState/restoreState
    // brings the scroll position back when switching tabs.
    val searchListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val cardsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val loginsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val idsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    val favourites = remember(favVersion) { VaultUiPrefs.favouriteIds(context) }
    val recentSearches = remember(searchVersion) { VaultUiPrefs.recentSearches(context) }

    val activeSort = CardSort.entries.getOrElse(sort) { CardSort.AZ }
    val searching = query.isNotBlank()
    val activeFilterCount = (if (ownerFilter != 0) 1 else 0) +
        (if (typeFilter != 0) 1 else 0) +
        (if (bankFilter != "All") 1 else 0) +
        (if (networkFilter != "All") 1 else 0)

    // Back to the Categories landing from any category: clear the open
    // section AND report -1, so HomeScreen knows the FAB is on the landing
    // (add-chooser) rather than in a category (add that type). All three
    // landing paths — Back, the header back arrow, the plain-tab reset —
    // go through here so the report can never drift from the state.
    fun goToLanding() {
        selectedSection = null
        onSectionChange(-1)
    }

    // Consume a one-shot open-into-category request from Home.
    LaunchedEffect(requestedSection) {
        if (requestedSection in 0..4) {
            selectedSection = requestedSection
            onSectionChange(requestedSection)
            onRequestedSectionConsumed()
        }
    }
    // Plain bottom-nav tap on Vault (token bumped by HomeScreen, never on a
    // deep link): always return to the Categories landing. One-shot per
    // token value: the effect runs again on every (re)composition of this
    // destination, and the deep-link effect above runs first — so an
    // unguarded `resetToken > 0` check would wipe a just-applied deep link
    // on any Vault visit after the first plain tap. Handling each token
    // value only once keeps the reset while deep links win.
    LaunchedEffect(resetToken) {
        if (resetToken > lastResetToken) {
            lastResetToken = resetToken
            goToLanding()
        }
    }
    // System Back from a category returns to the Categories landing, not Home.
    BackHandler(enabled = selectedSection != null) { goToLanding() }

    val categories = listOf(
        VaultCategory("Credit Cards", Icons.Filled.CreditCard, cards.size),
        VaultCategory("Logins", Icons.Filled.Key, passwords.size),
        VaultCategory("IDs", Icons.Filled.Badge, ids.size),
        VaultCategory("Docs", Icons.Filled.Description, docs.size),
        VaultCategory("Notes", Icons.Filled.NoteAlt, notes.size),
    )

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
    val visibleNotes = notes
        .filter { matchesNote(it, query) }
        .let { list ->
            when (activeSort) {
                CardSort.AZ -> list.sortedBy { it.title.lowercase() }
                else -> list.sortedByDescending { it.createdAt }
            }
        }
    val totalVisible = visibleCards.size + visiblePasswords.size + visibleIds.size + visibleDocs.size + visibleNotes.size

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

    val toggleFav: (String, Long) -> Unit = { kind, id ->
        VaultUiPrefs.toggleFavourite(context, kind, id)
        favVersion++
    }
    fun openCategory(index: Int) {
        selectedSection = index
        onSectionChange(index)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        val section = selectedSection
        // The list header shares bounds with the landing category card
        // ("vault-card-{section}", DESIGN_LANGUAGE.md §2): it enters with
        // the screen spec while the landing card exits inside the
        // AnimatedContent below, and the shared element matches by key.
        AnimatedVisibility(
            visible = section != null,
            enter = ScreenEnter,
            exit = ScreenExit,
        ) {
            if (section != null) {
                CategoryHeader(
                    title = categories[section].title,
                    onBack = { goToLanding() },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    section = section,
                )
            }
        }
        if (section != 3) {
            ThinSearchBar(
                query = query,
                onQueryChange = { query = it },
                onSearchSubmit = { submitSearch() },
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

        if (vaultLoading) {
            VaultSkeletonList()
        } else {
            // Landing ↔ list is not a NavHost destination: AnimatedContent
            // with the same screen enter/exit specs (DESIGN_LANGUAGE.md §2).
            // sizeTransform = null: the default SizeTransform would stack a
            // third spring animation on every landing↔list switch (on top of
            // the slide+fade and the shared-element morph). The container
            // size follows the content instantly; ScreenEnter/ScreenExit
            // are untouched.
            AnimatedContent(
                targetState = section,
                transitionSpec = { ContentTransform(ScreenEnter, ScreenExit, sizeTransform = null) },
                label = "vault-section",
            ) { targetSection ->
                // AnimatedContent/AnimatedVisibility lay their DIRECT children
                // out overlapping at TopStart, sized to the largest child
                // (AnimatedVisibility KDoc; AnimatedContentMeasurePolicy).
                // Every branch below MUST therefore be a single Column:
                // with bare siblings, the last-drawn child (the Notes card)
                // painted over the other four cards and the header, so the
                // Vault landing showed only Notes. The same overlap also hid
                // the header Row in the search and list branches.
                when {
                    targetSection == 3 -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Docs has its own search + category chips inside DocumentsTab;
                            // the Vault search field above is hidden for this category.
                            DocumentsTab(
                                modifier = Modifier.weight(1f),
                                onShowMessage = onShowMessage,
                                autoPick = autoPickDoc,
                                onAutoPickConsumed = onDocPickConsumed,
                            )
                        }
                    }
                    targetSection == null && !searching -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Categories landing — no mixed all-items list.
                            Spacer(Modifier.height(16.dp))
                            Text("Categories", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            categories.forEachIndexed { index, category ->
                                VaultCategoryCard(
                                    category = category,
                                    onClick = { openCategory(index) },
                                    sharedTransitionScope = sharedTransitionScope,
                                    // This scope is the AnimatedContent's own: the
                                    // card shares bounds with the list header that
                                    // enters when this content exits.
                                    animatedVisibilityScope = this@AnimatedContent,
                                    section = index,
                                )
                            }
                        }
                    }
                    targetSection == null -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Searching from the landing: cross-category results grouped
                            // by category with VaultSectionHeader headers.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$totalVisible result${if (totalVisible == 1) "" else "s"} for “${query.trim()}”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                SortMenu(sort = activeSort, onSortChange = { sort = it.ordinal })
                            }
                            if (totalVisible == 0) {
                                EmptyListHint(
                                    "No results for “${query.trim()}”.",
                                    Icons.Filled.CreditCard,
                                )
                            } else {
                                // The list fills the remaining space under
                                // the header; without weight(1f) its
                                // fillMaxSize() would overflow the Column by
                                // the header's height.
                                Box(modifier = Modifier.weight(1f)) {
                                    SearchResultsList(
                                        visibleCards = visibleCards,
                                        visiblePasswords = visiblePasswords,
                                        visibleIds = visibleIds,
                                        visibleDocs = visibleDocs,
                                        visibleNotes = visibleNotes,
                                        listState = searchListState,
                                        favourites = favourites,
                                        onToggleFavourite = toggleFav,
                                        onOpenCard = onOpenCard,
                                        onOpenPassword = onOpenPassword,
                                        onOpenId = onOpenId,
                                        onOpenNote = onOpenNote,
                                        onOpenDoc = onOpenDoc,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // A section is open: its header row (count + sort, plus the
                            // Cards filter button) sits above the list; the count is
                            // recomputed from the filtered items so it never shows
                            // the old section's list.
                            val sectionCount = when (targetSection) {
                                0 -> visibleCards.size
                                1 -> visiblePasswords.size
                                2 -> visibleIds.size
                                4 -> visibleNotes.size
                                else -> visibleIds.size
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (searching) {
                                        "$sectionCount result${if (sectionCount == 1) "" else "s"} for “${query.trim()}”"
                                    } else {
                                        "$sectionCount item${if (sectionCount == 1) "" else "s"}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (targetSection == 0) {
                                    // Cards only: sub-filters live in a bottom sheet.
                                    OutlinedButton(
                                        onClick = { showFilterSheet = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.height(36.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (activeFilterCount > 0) "Filters · $activeFilterCount" else "Filter")
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                SortMenu(sort = activeSort, onSortChange = { sort = it.ordinal })
                            }
                            when (targetSection) {
                                0 -> {
                                    // CardList fills the remaining space under
                                    // the header (see the search branch above).
                                    Box(modifier = Modifier.weight(1f)) {
                                        CardList(
                                            cards = visibleCards,
                                            listState = cardsListState,
                                            sort = activeSort,
                                            favourites = favourites,
                                            onToggleFavourite = { toggleFav("CARD", it) },
                                            onOpenCard = onOpenCard,
                                            searching = searching,
                                            query = query.trim(),
                                            sharedTransitionScope = sharedTransitionScope,
                                            animatedVisibilityScope = animatedVisibilityScope,
                                        )
                                    }
                                }
                                1 -> {
                                    if (visiblePasswords.isEmpty()) {
                                        EmptyListHint(
                                            if (searching) "No logins match “${query.trim()}”."
                                            else "No logins yet.\nTap + to add your first login.",
                                            Icons.Filled.Key,
                                        )
                                    } else {
                                        Box(modifier = Modifier.weight(1f)) {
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
                                                        sharedTransitionScope = sharedTransitionScope,
                                                        animatedVisibilityScope = animatedVisibilityScope,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                2 -> {
                                    if (visibleIds.isEmpty()) {
                                        EmptyListHint(
                                            if (searching) "No IDs match “${query.trim()}”."
                                            else "No IDs yet.\nTap + to add your first ID.",
                                            Icons.Filled.Badge,
                                        )
                                    } else {
                                        Box(modifier = Modifier.weight(1f)) {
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
                                                        sharedTransitionScope = sharedTransitionScope,
                                                        animatedVisibilityScope = animatedVisibilityScope,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                4 -> {
                                    if (visibleNotes.isEmpty()) {
                                        EmptyListHint(
                                            if (searching) "No notes match “${query.trim()}”."
                                            else "No notes yet.\nTap + to add your first note.",
                                            Icons.Filled.NoteAlt,
                                        )
                                    } else {
                                        // Google Keep-style staggered grid (see NotesGrid):
                                        // no A–Z letter headers, no list rows.
                                        Box(modifier = Modifier.weight(1f)) {
                                            NotesGrid(
                                                notes = visibleNotes,
                                                favourites = favourites,
                                                onToggleFavourite = { toggleFav("NOTE", it) },
                                                onOpen = onOpenNote,
                                                sharedTransitionScope = sharedTransitionScope,
                                                animatedVisibilityScope = animatedVisibilityScope,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Filters",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            ownerFilter = 0
                            typeFilter = 0
                            bankFilter = "All"
                            networkFilter = "All"
                        },
                    ) { Text("Clear all") }
                }
                FilterGroup(
                    label = "Owner",
                    options = listOf("All", "Nandan", "Anshika"),
                    selectedIndex = ownerFilter,
                    onSelect = { ownerFilter = it },
                )
                FilterGroup(
                    label = "Type",
                    options = listOf("All", "Credit", "Debit"),
                    selectedIndex = typeFilter,
                    onSelect = { typeFilter = it },
                )
                FilterGroup(
                    label = "Bank",
                    options = banksPresent,
                    selectedIndex = banksPresent.indexOf(bankFilter).coerceAtLeast(0),
                    onSelect = { bankFilter = banksPresent[it] },
                )
                FilterGroup(
                    label = "Network",
                    options = networksPresent,
                    selectedIndex = networksPresent.indexOf(networkFilter).coerceAtLeast(0),
                    onSelect = { networkFilter = networksPresent[it] },
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { showFilterSheet = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Show results") }
            }
        }
    }
}

/**
 * Compact single-line search bar, ~44dp tall: a rounded Surface around a
 * BasicTextField with a search icon, placeholder and a clear button. The
 * old OutlinedTextField rendered much taller on this screen.
 */
@Composable
private fun ThinSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    decorationBox = { innerTextField ->
                        Box {
                            if (query.isEmpty()) {
                                Text(
                                    "Search cards, logins, IDs, or docs…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Clear,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** Back arrow + category title at the top of a category view. */
@Composable
private fun CategoryHeader(
    title: String,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    section: Int,
) {
    // Shared-content state for the header ↔ category-card morph
    // (DESIGN_LANGUAGE.md §2): created here in composable context
    // with the same key the category card uses.
    val cardState = sharedTransitionScope.rememberSharedContentState("vault-card-$section")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Shares bounds with the landing category card of the same
            // section ("vault-card-{section}", DESIGN_LANGUAGE.md §2).
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, cardState,
                ),
            )
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back to categories")
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
    }
}

/** One selectable category card on the landing: icon, title, live count, chevron. */
@Composable
private fun VaultCategoryCard(
    category: VaultCategory,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    section: Int,
) {
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content state for the card ↔ list-header morph
    // (DESIGN_LANGUAGE.md §2): same key the list header uses.
    val cardState = sharedTransitionScope.rememberSharedContentState("vault-card-$section")
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            // Shares bounds with the list header of the same section
            // ("vault-card-{section}", DESIGN_LANGUAGE.md §2).
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, cardState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                // Compose 1.7: no default for `indication` when an
                // interactionSource is passed — keep the default ripple.
                indication = LocalIndication.current,
                onClick = onClick
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                category.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(category.title, fontWeight = FontWeight.Bold)
                Text(
                    "${category.count} ${if (category.count == 1) "item" else "items"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One chip group inside the card-filter bottom sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, option ->
            FilterChip(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                label = { Text(option) },
            )
        }
    }
}

/**
 * Cross-category search results: one group per category with a
 * VaultSectionHeader ("Cards · n", …), favourites pinned on top of each
 * group, reusing CardRow / LoginRow / IdRow / DocumentRow.
 */
@Composable
private fun SearchResultsList(
    visibleCards: List<CardEntry>,
    visiblePasswords: List<PasswordEntry>,
    visibleIds: List<IdEntry>,
    visibleDocs: List<DocumentEntry>,
    visibleNotes: List<SecureNoteEntry>,
    listState: LazyListState,
    favourites: Set<String>,
    onToggleFavourite: (String, Long) -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenDoc: (DocumentEntry) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    LazyColumn(
        state = listState,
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
        val (favNotes, restNotes) = visibleNotes.partition {
            VaultUiPrefs.favouriteKey("NOTE", it.id) in favourites
        }
        if (visibleCards.isNotEmpty()) {
            stickyHeader { VaultSectionHeader("Cards · ${visibleCards.size}") }
            if (favCards.isNotEmpty()) {
                stickyHeader { VaultSectionHeader("Pinned") }
                items(favCards, key = { "c${it.id}" }) { card ->
                    CardRow(
                        card = card,
                        isFavourite = true,
                        onToggleFavourite = { onToggleFavourite("CARD", card.id) },
                        onOpen = { onOpenCard(card.id) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
            items(restCards, key = { "c${it.id}" }) { card ->
                CardRow(
                    card = card,
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite("CARD", card.id) },
                    onOpen = { onOpenCard(card.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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
                        onToggleFavourite = { onToggleFavourite("LOGIN", pw.id) },
                        onOpen = { onOpenPassword(pw.id) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
            items(restPasswords, key = { "p${it.id}" }) { pw ->
                LoginRow(
                    pw = pw,
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite("LOGIN", pw.id) },
                    onOpen = { onOpenPassword(pw.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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
                        onToggleFavourite = { onToggleFavourite("ID", id.id) },
                        onOpen = { onOpenId(id.id) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
            items(restIds, key = { "i${it.id}" }) { id ->
                IdRow(
                    id = id,
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite("ID", id.id) },
                    onOpen = { onOpenId(id.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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
                        onDelete = null, // delete lives in the Docs category
                        isFavourite = true,
                        onToggleFavourite = { onToggleFavourite("DOC", doc.id) },
                    )
                }
            }
            items(restDocs, key = { "d${it.id}" }) { doc ->
                DocumentRow(
                    doc = doc,
                    onOpen = { onOpenDoc(doc) },
                    onDelete = null, // delete lives in the Docs category
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite("DOC", doc.id) },
                )
            }
        }
        if (visibleNotes.isNotEmpty()) {
            stickyHeader { VaultSectionHeader("Notes · ${visibleNotes.size}") }
            if (favNotes.isNotEmpty()) {
                stickyHeader { VaultSectionHeader("Pinned") }
                items(favNotes, key = { "n${it.id}" }) { note ->
                    NoteRow(
                        note = note,
                        isFavourite = true,
                        onToggleFavourite = { onToggleFavourite("NOTE", note.id) },
                        onOpen = { onOpenNote(note.id) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
            items(restNotes, key = { "n${it.id}" }) { note ->
                NoteRow(
                    note = note,
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite("NOTE", note.id) },
                    onOpen = { onOpenNote(note.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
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
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content states (DESIGN_LANGUAGE.md §2): same keys the
    // card detail screen passes to VaultDetailScaffold.
    val itemState = sharedTransitionScope.rememberSharedContentState("vault-item-${card.id}")
    val titleState = sharedTransitionScope.rememberSharedContentState("vault-title-${card.id}")
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            // Shares bounds with the detail root ("vault-item-{id}") and
            // the title with the detail title ("vault-title-{id}",
            // DESIGN_LANGUAGE.md §2); scales 1.0 -> 0.97 while pressed.
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, itemState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current
            ) { onOpen() },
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
                    modifier = Modifier.weight(1f).then(
                        sharedTransitionScope.vaultSharedElement(
                            animatedVisibilityScope, titleState,
                        ),
                    ),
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content states (DESIGN_LANGUAGE.md §2): same keys the
    // login detail screen passes to VaultDetailScaffold.
    val itemState = sharedTransitionScope.rememberSharedContentState("vault-item-${pw.id}")
    val titleState = sharedTransitionScope.rememberSharedContentState("vault-title-${pw.id}")
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, itemState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current
            ) { onOpen() },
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
                Text(
                    pw.title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = sharedTransitionScope.vaultSharedElement(
                        animatedVisibilityScope, titleState,
                    ),
                )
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

/**
 * Notes as a Google Keep-style staggered grid: a two-column masonry of
 * cards with a title and a multi-line body snippet, rounded corners and a
 * hairline outline, no elevation. Pinned (favourite) notes come first
 * under a "Pinned" label and the rest under "Others" — the same grouping
 * Keep uses — and the A–Z letter headers and heavy list rows of the other
 * vault lists are deliberately absent here. The incoming list is already
 * filtered (search) and sorted (A–Z / recent) by the caller; partition
 * keeps each group's relative order. Search, sort, star and copy all
 * still work: search and sort act on the list above, and each card
 * carries its own star + copy actions.
 */
@Composable
private fun NotesGrid(
    notes: List<SecureNoteEntry>,
    favourites: Set<String>,
    onToggleFavourite: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val (pinned, rest) = notes.partition {
        VaultUiPrefs.favouriteKey("NOTE", it.id) in favourites
    }
    // Saveable grid state so the scroll position survives tab switches
    // (NavHost saveState/restoreState), like the other vault lists.
    val gridState = rememberSaveable(saver = LazyStaggeredGridState.Saver) {
        LazyStaggeredGridState()
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        state = gridState,
        contentPadding = PaddingValues(top = 12.dp, bottom = VaultFabClearance),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalItemSpacing = 8.dp,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (pinned.isNotEmpty()) {
            item(span = StaggeredGridItemSpan.FullLine) {
                NotesGridLabel("Pinned")
            }
            items(pinned, key = { "n${it.id}" }) { note ->
                NoteGridCard(
                    note = note,
                    isFavourite = true,
                    onToggleFavourite = { onToggleFavourite(note.id) },
                    onOpen = { onOpen(note.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        }
        if (rest.isNotEmpty()) {
            if (pinned.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    NotesGridLabel("Others")
                }
            }
            items(rest, key = { "n${it.id}" }) { note ->
                NoteGridCard(
                    note = note,
                    isFavourite = false,
                    onToggleFavourite = { onToggleFavourite(note.id) },
                    onOpen = { onOpen(note.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        }
    }
}

/** Small section label inside the notes grid ("Pinned" / "Others"), Keep-style. */
@Composable
private fun NotesGridLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
    )
}

/** One Keep-style note card: title + body snippet, star + copy actions. */
@Composable
private fun NoteGridCard(
    note: SecureNoteEntry,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpen: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content states (DESIGN_LANGUAGE.md §2): same keys the
    // note detail screen passes to VaultDetailScaffold.
    val itemState = sharedTransitionScope.rememberSharedContentState("vault-item-${note.id}")
    val titleState = sharedTransitionScope.rememberSharedContentState("vault-title-${note.id}")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        modifier = Modifier
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, itemState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current
            ) { onOpen() },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                note.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = sharedTransitionScope.vaultSharedElement(
                    animatedVisibilityScope, titleState,
                ),
            )
            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    note.body.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onToggleFavourite,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        if (isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (isFavourite) "Unpin note" else "Pin note",
                        tint = if (isFavourite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { Clipboard.copy(context, "Note", note.body) },
                    enabled = note.body.isNotBlank(),
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy note",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** Compact note row: initial tile, title, first-line body preview, copy. */
@Composable
private fun NoteRow(
    note: SecureNoteEntry,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpen: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content states (DESIGN_LANGUAGE.md §2): same keys the
    // note detail screen passes to VaultDetailScaffold.
    val itemState = sharedTransitionScope.rememberSharedContentState("vault-item-${note.id}")
    val titleState = sharedTransitionScope.rememberSharedContentState("vault-title-${note.id}")
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, itemState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current
            ) { onOpen() },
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
                    note.title.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    note.title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = sharedTransitionScope.vaultSharedElement(
                        animatedVisibilityScope, titleState,
                    ),
                )
                Text(
                    note.body.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FavouriteStar(
                isFavourite = isFavourite,
                onToggle = onToggleFavourite,
                description = note.title,
            )
            IconButton(
                onClick = { Clipboard.copy(context, "Note", note.body) },
                enabled = note.body.isNotBlank(),
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy note")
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    // Shared-content states (DESIGN_LANGUAGE.md §2): same keys the
    // ID detail screen passes to VaultDetailScaffold.
    val itemState = sharedTransitionScope.rememberSharedContentState("vault-item-${id.id}")
    val titleState = sharedTransitionScope.rememberSharedContentState("vault-title-${id.id}")
    androidx.compose.material3.Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                sharedTransitionScope.vaultSharedBounds(
                    animatedVisibilityScope, itemState,
                ),
            )
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                indication = LocalIndication.current
            ) { onOpen() },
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
                Text(
                    id.label,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = sharedTransitionScope.vaultSharedElement(
                        animatedVisibilityScope, titleState,
                    ),
                )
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
