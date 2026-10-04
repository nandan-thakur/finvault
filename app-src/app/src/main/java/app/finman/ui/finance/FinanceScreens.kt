package app.finman.ui.finance

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.ImportedStatement
import app.finman.data.StatementCard
import app.finman.data.Txn
import app.finman.finance.BankPwSpec
import app.finman.finance.Categorizer
import app.finman.finance.ParsedTxn
import app.finman.finance.BUILDER_SPECS
import app.finman.finance.CC_BANK_SPECS
import app.finman.finance.cardDisplayLabel
import app.finman.finance.extractCardLastDigits
import app.finman.finance.matchCard
import app.finman.finance.PdfLockedException
import app.finman.finance.PdfTextExtractor
import app.finman.finance.PdfWrongPasswordException
import app.finman.finance.PwField
import app.finman.finance.parseCcStatement
import app.finman.finance.StatementKind
import app.finman.finance.txnHash
import app.finman.ui.components.ConfirmDeleteDialog
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.FieldSpacer
import app.finman.ui.docs.queryFileMeta
import app.finman.ui.settings.AssignCardPersonDialog
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.UploadFile

private enum class MoneySection { DASHBOARD, TRANSACTIONS, STATEMENTS }

/** Money tab: dashboard, transactions, statement import. */
@Composable
fun MoneyTab() {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).financeDao() }
    var section by remember { mutableStateOf(MoneySection.DASHBOARD) }
    var importState by remember { mutableStateOf<ImportState>(ImportState.Idle) }
    val scope = rememberCoroutineScope()

    // Statements + compact display labels ("HDFC_10Mar26-09Apr26"), shared by
    // the dashboard and transactions filters.
    val statements by dao.observeStatements().collectAsState(initial = emptyList())
    var stmtLabels by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    LaunchedEffect(statements) {
        stmtLabels = withContext(Dispatchers.IO) {
            statements.associate { it.id to statementDisplayLabel(dao, it) }
        }
    }

    var showImportChoice by remember { mutableStateOf(false) }
    var showBankPicker by remember { mutableStateOf(false) }
    var showBankSoon by remember { mutableStateOf(false) }
    var pendingKind by remember { mutableStateOf(StatementKind.CREDIT_CARD) }
    var pendingBankId by remember { mutableStateOf<String?>(null) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            val (name, _, _) = queryFileMeta(context, uri)
            importState = ImportState.Picked(uri, name, pendingBankId)
            scope.launch(Dispatchers.IO) {
                runImport(context, dao, uri, name, pendingKind, pendingBankId, null, false) { importState = it }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            MoneySectionTabs(section) { section = it }
            Spacer(Modifier.height(8.dp))
            when (section) {
                MoneySection.DASHBOARD -> DashboardSection(dao, statements, stmtLabels)
                MoneySection.TRANSACTIONS -> TransactionsSection(dao, statements, stmtLabels)
                MoneySection.STATEMENTS -> StatementsSection(dao)
            }
        }
        FloatingActionButton(
            onClick = { showImportChoice = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Import statement PDF")
        }
    }

    if (showImportChoice) {
        AlertDialog(
            onDismissRequest = { showImportChoice = false },
            title = { Text("Import statement") },
            text = { Text("What kind of statement is this?") },
            confirmButton = {
                TextButton(onClick = {
                    showImportChoice = false
                    pendingKind = StatementKind.CREDIT_CARD
                    showBankPicker = true
                }) { Text("Credit card") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportChoice = false
                    showBankSoon = true
                }) { Text("Bank account") }
            },
        )
    }
    if (showBankPicker) {
        BankPickerDialog(
            onDismiss = { showBankPicker = false },
            onPick = { spec ->
                showBankPicker = false
                pendingBankId = spec.id
                pdfPicker.launch("application/pdf")
            },
        )
    }
    if (showBankSoon) {
        AlertDialog(
            onDismissRequest = { showBankSoon = false },
            title = { Text("Coming next") },
            text = { Text("Bank (savings/current) statements are next on the list — credit card statements first.") },
            confirmButton = {
                TextButton(onClick = { showBankSoon = false }) { Text("OK") }
            },
        )
    }

    when (val s = importState) {
        is ImportState.Working -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Reading statement…") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Spacer(Modifier.width(16.dp))
                        Text("Extracting text on-device.")
                    }
                },
                confirmButton = {},
            )
        }
        is ImportState.NeedsPassword -> {
            var password by remember { mutableStateOf("") }
            var showBuilder by remember { mutableStateOf(false) }
            var spec by remember {
                mutableStateOf(BUILDER_SPECS.find { it.id == s.bankId } ?: BUILDER_SPECS.first())
            }
            var fieldValues by remember { mutableStateOf<Map<PwField, String>>(emptyMap()) }
            var builderError by remember { mutableStateOf<String?>(null) }
            var trying by remember { mutableStateOf(false) }
            var rememberPw by remember { mutableStateOf(true) }
            var savedCards by remember { mutableStateOf<List<StatementCard>>(emptyList()) }
            val bankLabel = s.bankId?.let { id -> CC_BANK_SPECS.find { it.id == id }?.displayName }
            LaunchedEffect(s.bankId) {
                savedCards = s.bankId?.let { id ->
                    withContext(Dispatchers.IO) { dao.cardsForBank(id).filter { !it.password.isNullOrBlank() } }
                } ?: emptyList()
            }
            AlertDialog(
                onDismissRequest = { importState = ImportState.Idle },
                title = { Text("PDF is locked") },
                text = {
                    Column {
                        Text(
                            if (bankLabel != null) "$bankLabel statement is locked."
                            else "Enter the statement password, or build it from your details below.",
                        )
                        s.error?.let {
                            FieldSpacer()
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                        if (savedCards.isNotEmpty()) {
                            FieldSpacer()
                            OutlinedButton(onClick = {
                                val st = s
                                importState = ImportState.Working
                                scope.launch(Dispatchers.IO) {
                                    runImport(context, dao, st.uri, st.fileName, st.kind, st.bankId, null, false) {
                                        importState = it
                                    }
                                }
                            }) {
                                Text(
                                    if (savedCards.size == 1) "Use saved password"
                                    else "Try ${savedCards.size} saved passwords",
                                )
                            }
                        }
                        FieldSpacer()
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("PDF password") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (bankLabel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = rememberPw, onCheckedChange = { rememberPw = it })
                                Text(
                                    "Remember for $bankLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        FieldSpacer()
                        TextButton(onClick = { showBuilder = !showBuilder }) {
                            Text(if (showBuilder) "Hide password builder" else "Build password from bank details")
                        }
                        if (showBuilder) {
                            var expanded by remember { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = spec.displayName,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Bank") },
                                    trailingIcon = {
                                        IconButton(onClick = { expanded = true }) {
                                            Icon(
                                                Icons.Filled.ArrowDropDown,
                                                contentDescription = "Choose bank",
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                DropdownMenu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                ) {
                                    BUILDER_SPECS.forEach { b ->
                                        DropdownMenuItem(
                                            text = { Text(b.displayName) },
                                            onClick = {
                                                spec = b
                                                fieldValues = emptyMap()
                                                builderError = null
                                                expanded = false
                                            },
                                        )
                                    }
                                }
                            }
                            FieldSpacer()
                            Text(
                                spec.hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            spec.fields.forEach { f ->
                                FieldSpacer()
                                OutlinedTextField(
                                    value = fieldValues[f].orEmpty(),
                                    onValueChange = { v -> fieldValues = fieldValues + (f to v) },
                                    label = { Text(f.label) },
                                    placeholder = { Text(f.hint) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            builderError?.let {
                                FieldSpacer()
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            FieldSpacer()
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    trying = true
                                    builderError = null
                                    val st = s
                                    val chosen = spec
                                    val vals = fieldValues
                                    scope.launch(Dispatchers.IO) {
                                        val candidates = chosen.derive(vals).filter { it.isNotBlank() }
                                        var ok: String? = null
                                        for (cand in candidates) {
                                            try {
                                                context.contentResolver.openInputStream(st.uri)?.use { input ->
                                                    PdfTextExtractor.extract(context, input, cand)
                                                }
                                                ok = cand
                                                break
                                            } catch (_: PdfWrongPasswordException) {
                                                // try next candidate
                                            } catch (_: PdfLockedException) {
                                                // try next candidate
                                            }
                                        }
                                        withContext(Dispatchers.Main) {
                                            trying = false
                                            val good = ok
                                            val rp = rememberPw
                                            if (good != null) {
                                                importState = ImportState.Working
                                                scope.launch(Dispatchers.IO) {
                                                    runImport(context, dao, st.uri, st.fileName, st.kind, st.bankId, good, rp) {
                                                        importState = it
                                                    }
                                                }
                                            } else {
                                                builderError =
                                                    "Tried ${candidates.size} combination(s) — none worked. Check the details and try again."
                                            }
                                        }
                                    }
                                },
                                enabled = !trying,
                            ) { Text(if (trying) "Trying…" else "Try unlocking") }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val st = s
                        val rp = rememberPw
                        importState = ImportState.Working
                        scope.launch(Dispatchers.IO) {
                            runImport(context, dao, st.uri, st.fileName, st.kind, st.bankId, password.ifBlank { null }, rp) {
                                importState = it
                            }
                        }
                    }) { Text("Unlock") }
                },
                dismissButton = {
                    TextButton(onClick = { importState = ImportState.Idle }) { Text("Cancel") }
                },
            )
        }
        is ImportState.Preview -> {
            val debits = s.txns.count { it.amountPaise < 0 }
            val credits = s.txns.count { it.amountPaise > 0 }
            AlertDialog(
                onDismissRequest = { importState = ImportState.Idle },
                title = { Text("Import preview") },
                text = {
                    Column {
                        Text("${s.bankName} · ${s.fileName}", fontWeight = FontWeight.Medium)
                        if (s.cardLabel.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Card: ${s.cardLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("${s.txns.size} transactions found ($debits debits, $credits credits).")
                        Text(
                            "Parsers are beta — scan the list after import and delete if it looks wrong.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (s.needsPerson) {
                            importState = ImportState.AssignPerson(s)
                        } else {
                            importState = ImportState.Working
                            scope.launch(Dispatchers.IO) {
                                val skipped = commitImport(dao, s)
                                withContext(Dispatchers.Main) {
                                    importState = ImportState.Done(s.txns.size, skipped)
                                }
                            }
                        }
                    }) { Text("Import") }
                },
                dismissButton = {
                    TextButton(onClick = { importState = ImportState.Idle }) { Text("Cancel") }
                },
            )
        }
        is ImportState.AssignPerson -> {
            AssignCardPersonDialog(
                dao = dao,
                cardLabel = s.preview.cardLabel,
                onDone = { personId, nickname ->
                    val preview = s.preview
                    importState = ImportState.Working
                    scope.launch(Dispatchers.IO) {
                        preview.cardId?.let { cardId ->
                            dao.getCard(cardId)?.let { card ->
                                dao.updateCard(
                                    card.copy(
                                        personId = personId,
                                        nickname = nickname?.takeIf { it.isNotBlank() },
                                    ),
                                )
                            }
                        }
                        val skipped = commitImport(dao, preview)
                        withContext(Dispatchers.Main) {
                            importState = ImportState.Done(preview.txns.size, skipped)
                        }
                    }
                },
                onSkip = {
                    val preview = s.preview
                    importState = ImportState.Working
                    scope.launch(Dispatchers.IO) {
                        val skipped = commitImport(dao, preview)
                        withContext(Dispatchers.Main) {
                            importState = ImportState.Done(preview.txns.size, skipped)
                        }
                    }
                },
            )
        }
        is ImportState.Done -> {
            AlertDialog(
                onDismissRequest = { importState = ImportState.Idle },
                title = { Text("Import complete") },
                text = {
                    Text(
                        "${s.imported} transactions saved" +
                            if (s.skipped > 0) " (${s.skipped} duplicates skipped)." else ".",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { importState = ImportState.Idle }) { Text("OK") }
                },
            )
        }
        is ImportState.Error -> {
            AlertDialog(
                onDismissRequest = { importState = ImportState.Idle },
                title = { Text("Import failed") },
                text = { Text(s.message) },
                confirmButton = {
                    TextButton(onClick = { importState = ImportState.Idle }) { Text("OK") }
                },
            )
        }
        ImportState.Idle, is ImportState.Picked -> Unit
    }
}

private sealed interface ImportState {
    data object Idle : ImportState
    data class Picked(val uri: Uri, val fileName: String, val bankId: String?) : ImportState
    data object Working : ImportState
    data class NeedsPassword(
        val uri: Uri,
        val fileName: String,
        val error: String?,
        val kind: StatementKind,
        val bankId: String?,
    ) : ImportState
    data class Preview(
        val uri: Uri,
        val fileName: String,
        val bankName: String,
        val txns: List<ParsedTxn>,
        val period: Pair<Long, Long>?,
        val cardId: Long?,
        val cardLabel: String,
        /** True when the card was just created and still needs a person assigned. */
        val needsPerson: Boolean,
    ) : ImportState
    /** "Whose card is this?" — asked once for a newly detected card. */
    data class AssignPerson(val preview: Preview) : ImportState
    data class Done(val imported: Int, val skipped: Int) : ImportState
    data class Error(val message: String) : ImportState
}

/** Bank picker shown before a credit-card import. Banks without a built parser
 * are listed but disabled, with an explanatory note. */
@Composable
private fun BankPickerDialog(onDismiss: () -> Unit, onPick: (BankPwSpec) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which bank's card?") },
        text = {
            LazyColumn {
                items(CC_BANK_SPECS) { spec ->
                    val enabled = spec.parserAvailable
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (enabled) Modifier.clickable { onPick(spec) } else Modifier)
                            .alpha(if (enabled) 1f else 0.45f)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(spec.displayName, fontWeight = FontWeight.Medium)
                            if (!enabled) {
                                Text(
                                    "Statement parser not built yet",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private suspend fun runImport(
    context: android.content.Context,
    dao: app.finman.data.FinanceDao,
    uri: Uri,
    fileName: String,
    kind: StatementKind,
    bankId: String?,
    password: String?,
    savePassword: Boolean,
    setState: (ImportState) -> Unit,
) {
    val pickedLabel = bankId?.let { id -> CC_BANK_SPECS.find { it.id == id }?.displayName }
    try {
        setState(ImportState.Working)
        // This bank's tracked cards, most-recently-used first.
        val cards = bankId?.let { dao.cardsForBank(it) } ?: emptyList()
        // Candidate passwords: just-typed first, then each saved card password
        // (MRU), then no password (for unlocked PDFs).
        val typed = password?.takeIf { it.isNotBlank() }
        val saved = cards.mapNotNull { it.password?.takeIf { p -> p.isNotBlank() } }
            .filter { it != typed }.distinct()
        val candidates = mutableListOf<String?>()
        typed?.let { candidates += it }
        candidates += saved
        if (typed == null) candidates += null

        var text: String? = null
        var used: String? = null
        for (cand in candidates) {
            try {
                text = context.contentResolver.openInputStream(uri)?.use { input ->
                    PdfTextExtractor.extract(context, input, cand)
                } ?: throw IllegalStateException("Could not read the PDF.")
                used = cand
                break
            } catch (_: PdfLockedException) {
                // locked and this candidate was null — try next
            } catch (_: PdfWrongPasswordException) {
                // wrong candidate — try next
            }
        }
        if (text == null) {
            val msg = if (saved.isNotEmpty() && typed == null)
                "The saved password${if (saved.size > 1) "s" else ""} for ${pickedLabel ?: "this bank"} didn't work — it may have changed."
            else null
            withContext(Dispatchers.Main) {
                setState(ImportState.NeedsPassword(uri, fileName, msg, kind, bankId))
            }
            return
        }
        if (text.isBlank()) throw IllegalStateException("No text found in this PDF (scanned image?).")
        val (detectedName, txns, period) = when (kind) {
            StatementKind.CREDIT_CARD -> parseCcStatement(text)
            StatementKind.BANK -> throw IllegalStateException("Bank statements aren't supported yet — credit cards first.")
        }
        // Prefer the detected bank; fall back to the user's pick when detection
        // only yields the generic label.
        val bankName = if (detectedName == "Credit Card") pickedLabel ?: detectedName else detectedName
        if (txns.isEmpty()) {
            throw IllegalStateException("No transactions recognized. This layout isn't supported yet.")
        }

        // Resolve the card: match by bank + auto-detected last digits, else
        // create a new one (person assigned later via the "whose card" prompt).
        // Done after a successful parse so failures leave no orphan cards.
        val now = System.currentTimeMillis()
        val last4 = extractCardLastDigits(fileName, text)
        val matched = bankId?.let { matchCard(cards, it, last4) }
        val card: StatementCard? = when {
            matched != null -> {
                val newPw = if (savePassword && !used.isNullOrBlank() && used != matched.password) used else matched.password
                // Refine identity: a migrated/identity-less card learns its digits.
                val refinedLast4 = matched.last4 ?: last4
                dao.updateCard(matched.copy(password = newPw, last4 = refinedLast4, lastUsedAt = now))
                matched.copy(password = newPw, last4 = refinedLast4, lastUsedAt = now)
            }
            bankId != null -> {
                val id = dao.insertCard(
                    StatementCard(
                        bankId = bankId,
                        bankName = pickedLabel ?: bankId,
                        last4 = last4,
                        nickname = null,
                        personId = null,
                        password = if (savePassword) used?.takeIf { it.isNotBlank() } else null,
                        lastUsedAt = now,
                        createdAt = now,
                    ),
                )
                dao.getCard(id)
            }
            else -> null
        }
        val cardLabel = card?.let { cardDisplayLabel(it, pickedLabel) } ?: ""
        val needsPerson = card != null && card.personId == null

        // Dedupe preview against existing hashes.
        val fresh = txns.filter { dao.hashExists(txnHash(it.dateMillis, it.amountPaise, it.description)) == 0 }
        withContext(Dispatchers.Main) {
            setState(
                ImportState.Preview(
                    uri, fileName, bankName, fresh.ifEmpty { txns }, period,
                    cardId = card?.id, cardLabel = cardLabel, needsPerson = needsPerson,
                ),
            )
        }
    } catch (e: Exception) {
        withContext(Dispatchers.Main) { setState(ImportState.Error(e.message ?: "Unknown error")) }
    }
}

private suspend fun commitImport(
    dao: app.finman.data.FinanceDao,
    preview: ImportState.Preview,
): Int {
    val statementId = dao.insertStatement(
        ImportedStatement(
            bankName = preview.bankName,
            fileName = preview.fileName,
            importedAt = System.currentTimeMillis(),
            txnCount = preview.txns.size.toLong(),
            periodStart = preview.period?.first,
            periodEnd = preview.period?.second,
            cardId = preview.cardId,
        ),
    )
    var skipped = 0
    val rows = preview.txns.mapNotNull { t ->
        val hash = txnHash(t.dateMillis, t.amountPaise, t.description)
        if (dao.hashExists(hash) > 0) {
            skipped++
            null
        } else {
            Txn(
                statementId = statementId,
                date = t.dateMillis,
                description = t.description,
                amountPaise = t.amountPaise,
                category = Categorizer.categorize(t.description, t.amountPaise),
                hash = hash,
                bankName = preview.bankName,
            )
        }
    }
    dao.insertTxns(rows)
    return skipped
}

// ---- Period selection (each tab owns its own) ----

private enum class PeriodPreset { THIS_MONTH, LAST_MONTH, LAST_3M, LAST_6M, CUSTOM }

private data class RangeSel(val from: Long, val to: Long, val preset: PeriodPreset)

private fun monthRange(month: YearMonth, zone: ZoneId, preset: PeriodPreset): RangeSel {
    val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return RangeSel(from, to, preset)
}

private fun presetRange(preset: PeriodPreset, zone: ZoneId): RangeSel {
    val now = YearMonth.now()
    return when (preset) {
        PeriodPreset.THIS_MONTH -> monthRange(now, zone, preset)
        PeriodPreset.LAST_MONTH -> monthRange(now.minusMonths(1), zone, preset)
        PeriodPreset.LAST_3M -> RangeSel(
            now.minusMonths(2).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            now.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            preset,
        )
        PeriodPreset.LAST_6M -> RangeSel(
            now.minusMonths(5).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            now.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            preset,
        )
        PeriodPreset.CUSTOM -> monthRange(now, zone, preset)
    }
}

private fun RangeSel.label(zone: ZoneId): String {
    val short = DateTimeFormatter.ofPattern("d MMM")
    val withYear = DateTimeFormatter.ofPattern("d MMM yyyy")
    return when (preset) {
        PeriodPreset.THIS_MONTH -> "This month"
        PeriodPreset.LAST_MONTH -> "Last month"
        PeriodPreset.LAST_3M -> "Last 3 months"
        PeriodPreset.LAST_6M -> "Last 6 months"
        PeriodPreset.CUSTOM -> {
            val f = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
            val t = Instant.ofEpochMilli(to).atZone(zone).toLocalDate().minusDays(1)
            "${f.format(short)} – ${t.format(if (f.year == t.year) short else withYear)}"
        }
    }
}

// ---- Filters: one tidy row (period + card/statement), owned independently per tab ----

private sealed interface CardFilter {
    data object All : CardFilter
    data class Bank(val bankName: String) : CardFilter
    data class Statement(val statementId: Long) : CardFilter
}

private fun periodLabelOf(start: Long?, end: Long?): String? {
    if (start == null || end == null) return null
    val zone = ZoneId.systemDefault()
    val f = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val t = Instant.ofEpochMilli(end).atZone(zone).toLocalDate().minusDays(1)
    val short = DateTimeFormatter.ofPattern("d MMM")
    val withYear = DateTimeFormatter.ofPattern("d MMM yyyy")
    return "${f.format(short)} – ${t.format(if (f.year == t.year) short else withYear)}"
}

private fun ImportedStatement.periodLabel(): String? = periodLabelOf(periodStart, periodEnd)

private fun CardFilter.label(stmtLabels: Map<Long, String>): String = when (this) {
    is CardFilter.All -> "All cards"
    is CardFilter.Bank -> bankName
    is CardFilter.Statement -> stmtLabels[statementId] ?: "Statement"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBar(
    range: RangeSel,
    onRangeChange: (RangeSel) -> Unit,
    cardFilter: CardFilter,
    onCardFilterChange: (CardFilter) -> Unit,
    statements: List<ImportedStatement>,
    stmtLabels: Map<Long, String>,
) {
    val zone = ZoneId.systemDefault()
    var periodOpen by remember { mutableStateOf(false) }
    var cardOpen by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val banks = remember(statements) { statements.map { it.bankName }.distinct() }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton(onClick = { periodOpen = true }) {
                Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(range.label(zone), maxLines = 1)
            }
            DropdownMenu(expanded = periodOpen, onDismissRequest = { periodOpen = false }) {
                listOf(
                    PeriodPreset.THIS_MONTH to "This month",
                    PeriodPreset.LAST_MONTH to "Last month",
                    PeriodPreset.LAST_3M to "Last 3 months",
                    PeriodPreset.LAST_6M to "Last 6 months",
                ).forEach { (p, name) ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = { onRangeChange(presetRange(p, zone)); periodOpen = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Custom range…") },
                    onClick = { periodOpen = false; showPicker = true },
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            OutlinedButton(
                onClick = { cardOpen = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    cardFilter.label(stmtLabels),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            DropdownMenu(
                expanded = cardOpen,
                onDismissRequest = { cardOpen = false },
                modifier = Modifier.fillMaxWidth(0.85f),
            ) {
                DropdownMenuItem(
                    text = { Text("All cards") },
                    onClick = { onCardFilterChange(CardFilter.All); cardOpen = false },
                )
                banks.forEach { b ->
                    DropdownMenuItem(
                        text = { Text(b, fontWeight = FontWeight.Bold) },
                        onClick = { onCardFilterChange(CardFilter.Bank(b)); cardOpen = false },
                    )
                    statements.filter { it.bankName == b }.forEach { s ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stmtLabels[s.id] ?: s.bankName,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                            onClick = { onCardFilterChange(CardFilter.Statement(s.id)); cardOpen = false },
                        )
                    }
                }
            }
        }
    }
    if (showPicker) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val s = state.selectedStartDateMillis
                    val e = state.selectedEndDateMillis
                    if (s != null && e != null) {
                        // Picker millis are UTC midnights; normalize to local start-of-day
                        // so boundary-day transactions aren't dropped.
                        val from = Instant.ofEpochMilli(s).atZone(ZoneOffset.UTC).toLocalDate()
                            .atStartOfDay(zone).toInstant().toEpochMilli()
                        val to = Instant.ofEpochMilli(e).atZone(ZoneOffset.UTC).toLocalDate().plusDays(1)
                            .atStartOfDay(zone).toInstant().toEpochMilli()
                        onRangeChange(RangeSel(from, to, PeriodPreset.CUSTOM))
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            },
        ) {
            // Fixed height: without it the calendar grows past the top of the screen.
            DateRangePicker(state = state, modifier = Modifier.height(440.dp))
        }
    }
}

/** Billing-cycle range for a statement: the stored period first, else the span
 * of its own transactions (covers statements imported before periods were
 * saved). Returns (startInclusive, endExclusive) or null. */
private suspend fun statementRangeMillis(
    dao: app.finman.data.FinanceDao,
    s: ImportedStatement,
): Pair<Long, Long>? {
    if (s.periodStart != null && s.periodEnd != null) return s.periodStart to s.periodEnd
    val b = dao.txnDateBounds(s.id)
    val mn = b?.min ?: return null
    val mx = b?.max ?: return null
    val zone = ZoneId.systemDefault()
    val from = Instant.ofEpochMilli(mn).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    val to = Instant.ofEpochMilli(mx).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return from to to
}

/** Compact statement label for dropdowns: HDFC_10Mar26-09Apr26. Never shows
 * the raw file name (which contains the masked card number). */
private suspend fun statementDisplayLabel(
    dao: app.finman.data.FinanceDao,
    s: ImportedStatement,
): String {
    val bank = s.bankName.removeSuffix(" Credit Card")
    val r = statementRangeMillis(dao, s)
    val zone = ZoneId.systemDefault()
    val fmt = DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH)
    val period = if (r != null) {
        val f = Instant.ofEpochMilli(r.first).atZone(zone).toLocalDate()
        val t = Instant.ofEpochMilli(r.second).atZone(zone).toLocalDate().minusDays(1)
        "${f.format(fmt)}-${t.format(fmt)}"
    } else {
        "Imported" + Instant.ofEpochMilli(s.importedAt).atZone(zone).toLocalDate().format(fmt)
    }
    return "${bank}_${period}"
}

/** Explains an empty result when a statement filter is active but its cycle
 * lies outside the selected period. */
private fun emptyHintFor(
    stmtLabels: Map<Long, String>,
    cardFilter: CardFilter,
    fallback: String,
): String {
    if (cardFilter !is CardFilter.Statement) return fallback
    val label = stmtLabels[cardFilter.statementId] ?: return fallback
    return "This statement ($label) is outside\nthe selected period.\nChange the period above or pick another statement."
}

/** Card-payment credits (BBPS/BPPY "PAYMENT" rows) are transfers, not income. */
private fun isPaymentLike(description: String): Boolean =
    description.contains("payment", ignoreCase = true)

// ---- Dashboard ----

@Composable
private fun DashboardSection(
    dao: app.finman.data.FinanceDao,
    statements: List<ImportedStatement>,
    stmtLabels: Map<Long, String>,
) {
    val zone = ZoneId.systemDefault()
    val scope = rememberCoroutineScope()
    var range by remember { mutableStateOf(presetRange(PeriodPreset.THIS_MONTH, zone)) }
    var cardFilter by remember { mutableStateOf<CardFilter>(CardFilter.All) }
    val txns by dao.observeTxnsInRange(range.from, range.to).collectAsState(initial = emptyList())
    val filtered = remember(txns, cardFilter) {
        when (val cf = cardFilter) {
            is CardFilter.All -> txns
            is CardFilter.Bank -> txns.filter { it.bankName == cf.bankName }
            is CardFilter.Statement -> txns.filter { it.statementId == cf.statementId }
        }
    }

    val spent = filtered.filter { it.amountPaise < 0 }.sumOf { -it.amountPaise }
    val payments = filtered.filter { it.amountPaise > 0 && isPaymentLike(it.description) }.sumOf { it.amountPaise }
    val received = filtered.filter { it.amountPaise > 0 && !isPaymentLike(it.description) }.sumOf { it.amountPaise }
    val trend = filtered.filter { it.amountPaise < 0 }
        .groupBy { YearMonth.from(Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate()) }
        .mapValues { (_, v) -> v.sumOf { -it.amountPaise } }
        .toList().sortedBy { it.first }.takeLast(8)
    val byCategory = filtered.filter { it.amountPaise < 0 }
        .groupBy { it.category }
        .mapValues { (_, v) -> v.sumOf { -it.amountPaise } }
        .toList().sortedByDescending { it.second }
    val topMerchants = filtered.filter { it.amountPaise < 0 }
        .groupBy { it.description }
        .mapValues { (_, v) -> v.sumOf { -it.amountPaise } }
        .toList().sortedByDescending { it.second }.take(5)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            FilterBar(
                range = range,
                onRangeChange = { range = it },
                cardFilter = cardFilter,
                onCardFilterChange = { cf ->
                    cardFilter = cf
                    scope.launch {
                        val st = (cf as? CardFilter.Statement)?.statementId?.let { sid ->
                            statements.find { s -> s.id == sid }
                        }
                        val r = st?.let { s ->
                            statementRangeMillis(dao, s)?.let { (a, b) ->
                                RangeSel(a, b, PeriodPreset.CUSTOM)
                            }
                        }
                        if (r != null) range = r
                    }
                },
                statements = statements,
                stmtLabels = stmtLabels,
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryCard("Spent", spent, MaterialTheme.colorScheme.error, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SummaryCard("Received", received, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SummaryCard("Payments", payments, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            if (trend.size > 1) {
                Text("Trend", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                val tmax = trend.maxOf { it.second }.coerceAtLeast(1)
                trend.forEach { (m, amt) ->
                    CategoryBar(
                        m.format(DateTimeFormatter.ofPattern("MMM yy")),
                        amt,
                        amt.toFloat() / tmax,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            Text("By category", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }
        if (byCategory.isEmpty()) {
            item {
                val hint = when {
                    statements.isEmpty() -> "No statements imported yet.\nTap + to import a statement PDF."
                    else -> emptyHintFor(stmtLabels, cardFilter, "No spending in this period.")
                }
                EmptyListHint(hint, Icons.Filled.PieChart)
            }
        } else {
            val max = byCategory.first().second.coerceAtLeast(1)
            items(byCategory) { (cat, amt) ->
                CategoryBar(cat, amt, amt.toFloat() / max)
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            Text("Top merchants", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }
        if (topMerchants.isEmpty()) {
            item { Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(topMerchants) { (name, amt) ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(name.take(28), modifier = Modifier.weight(1f))
                    Text(formatRupees(amt), fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    paise: Long,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text(
                formatRupees(paise),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CategoryBar(category: String, paise: Long, fraction: Float) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(category, modifier = Modifier.weight(1f))
            Text(formatRupees(paise), fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

// ---- Transactions ----

private enum class TxnTypeFilter { ALL, SPENT, RECEIVED }

@Composable
private fun TransactionsSection(
    dao: app.finman.data.FinanceDao,
    statements: List<ImportedStatement>,
    stmtLabels: Map<Long, String>,
) {
    val zone = ZoneId.systemDefault()
    val scope = rememberCoroutineScope()
    var range by remember { mutableStateOf(presetRange(PeriodPreset.THIS_MONTH, zone)) }
    var cardFilter by remember { mutableStateOf<CardFilter>(CardFilter.All) }
    var type by remember { mutableStateOf(TxnTypeFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<Txn?>(null) }
    val txns by dao.observeTxnsInRange(range.from, range.to).collectAsState(initial = emptyList())
    val filtered = remember(txns, cardFilter, type, query) {
        txns.filter { t ->
            (when (val cf = cardFilter) {
                is CardFilter.All -> true
                is CardFilter.Bank -> t.bankName == cf.bankName
                is CardFilter.Statement -> t.statementId == cf.statementId
            }) &&
                when (type) {
                    TxnTypeFilter.ALL -> true
                    TxnTypeFilter.SPENT -> t.amountPaise < 0
                    TxnTypeFilter.RECEIVED -> t.amountPaise > 0
                } &&
                (query.isBlank() ||
                    t.description.contains(query, ignoreCase = true) ||
                    t.category.contains(query, ignoreCase = true))
        }
    }
    val dateFmt = DateTimeFormatter.ofPattern("d MMM")

    Column(modifier = Modifier.fillMaxSize()) {
        FilterBar(
            range = range,
            onRangeChange = { range = it },
            cardFilter = cardFilter,
            onCardFilterChange = { cf ->
                cardFilter = cf
                scope.launch {
                    val st = (cf as? CardFilter.Statement)?.statementId?.let { sid ->
                        statements.find { s -> s.id == sid }
                    }
                    val r = st?.let { s ->
                        statementRangeMillis(dao, s)?.let { (a, b) ->
                            RangeSel(a, b, PeriodPreset.CUSTOM)
                        }
                    }
                    if (r != null) range = r
                }
            },
            statements = statements,
            stmtLabels = stmtLabels,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search transactions") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = type == TxnTypeFilter.ALL,
                    onClick = { type = TxnTypeFilter.ALL },
                    label = { Text("All") },
                )
            }
            item {
                FilterChip(
                    selected = type == TxnTypeFilter.SPENT,
                    onClick = { type = TxnTypeFilter.SPENT },
                    label = { Text("Spending") },
                )
            }
            item {
                FilterChip(
                    selected = type == TxnTypeFilter.RECEIVED,
                    onClick = { type = TxnTypeFilter.RECEIVED },
                    label = { Text("Income") },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${filtered.size} transactions · ${range.label(zone)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        if (filtered.isEmpty()) {
            EmptyListHint(
                emptyHintFor(
                    stmtLabels,
                    cardFilter,
                    "No transactions match.\nTry a wider period or clear the filters.",
                ),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().weight(1f)) {
                items(filtered, key = { it.id }) { t ->
                    val date = Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate()
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        onClick = { detail = t },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.description.take(40), fontWeight = FontWeight.Medium)
                                Text(
                                    "${date.format(dateFmt)} · ${t.category} · ${t.bankName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                (if (t.amountPaise < 0) "−" else "+") + formatRupees(abs(t.amountPaise)),
                                fontWeight = FontWeight.Bold,
                                color = if (t.amountPaise < 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }

    detail?.let { t ->
        TxnDetailDialog(dao, t, onDismiss = { detail = null })
    }
}

@Composable
private fun TxnDetailDialog(
    dao: app.finman.data.FinanceDao,
    txn: Txn,
    onDismiss: () -> Unit,
) {
    var statement by remember { mutableStateOf<ImportedStatement?>(null) }
    LaunchedEffect(txn.id) {
        statement = withContext(Dispatchers.IO) { dao.getStatement(txn.statementId) }
    }
    val zone = ZoneId.systemDefault()
    val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy")
    val date = Instant.ofEpochMilli(txn.date).atZone(zone).toLocalDate()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(txn.description.take(80)) },
        text = {
            Column {
                DetailRow("Amount", (if (txn.amountPaise < 0) "−" else "+") + formatRupees(abs(txn.amountPaise)))
                DetailRow("Date", date.format(dateFmt))
                DetailRow("Category", txn.category)
                DetailRow("Card", txn.bankName)
                statement?.let { s ->
                    DetailRow("Statement", s.fileName.take(40))
                    DetailRow(
                        "Imported",
                        Instant.ofEpochMilli(s.importedAt).atZone(zone).toLocalDate().format(dateFmt),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(2f),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

// ---- Statements ----

@Composable
private fun StatementsSection(dao: app.finman.data.FinanceDao) {
    val statements by dao.observeStatements().collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<ImportedStatement?>(null) }
    val scope = rememberCoroutineScope()
    val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

    if (statements.isEmpty()) {
        EmptyListHint("No statements imported yet.\nTap + to import your first PDF.", Icons.Filled.UploadFile)
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(statements, key = { it.id }) { s ->
                val date = Instant.ofEpochMilli(s.importedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${s.bankName} statement", fontWeight = FontWeight.Medium)
                            s.periodLabel()?.let { period ->
                                Text(
                                    period,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                "${s.fileName.take(30)} · ${s.txnCount} txns · ${date.format(dateFmt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { pendingDelete = s }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete statement")
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { s ->
        ConfirmDeleteDialog(
            title = "Delete statement?",
            message = "“${s.fileName}” and its ${s.txnCount} transactions will be removed.",
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    dao.deleteTxnsOf(s.id)
                    dao.deleteStatement(s.id)
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

// ---- shared ----

@Composable
private fun MoneySectionTabs(section: MoneySection, onSelect: (MoneySection) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth()) {
        MoneySection.entries.forEach { s ->
            val selected = s == section
            Text(
                text = s.name.lowercase().replaceFirstChar { it.uppercase() },
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { onSelect(s) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

fun formatRupees(paise: Long): String {
    val rupees = paise / 100.0
    val sign = if (paise < 0) "-" else ""
    val abs = kotlin.math.abs(rupees)
    return if (abs >= 100000) {
        "$sign₹%.2fL".format(abs / 100000)
    } else {
        "$sign₹%,.2f".format(abs)
    }
}
