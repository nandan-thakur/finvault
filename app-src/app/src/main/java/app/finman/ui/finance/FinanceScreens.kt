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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.ImportedStatement
import app.finman.data.Txn
import app.finman.finance.Categorizer
import app.finman.finance.ParsedTxn
import app.finman.finance.BANK_PW_SPECS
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
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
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

    var showImportChoice by remember { mutableStateOf(false) }
    var showBankSoon by remember { mutableStateOf(false) }
    var pendingKind by remember { mutableStateOf(StatementKind.CREDIT_CARD) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            val (name, _, _) = queryFileMeta(context, uri)
            importState = ImportState.Picked(uri, name)
            scope.launch(Dispatchers.IO) { runImport(context, dao, uri, name, pendingKind, null) { importState = it } }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            MoneySectionTabs(section) { section = it }
            Spacer(Modifier.height(8.dp))
            when (section) {
                MoneySection.DASHBOARD -> DashboardSection(dao)
                MoneySection.TRANSACTIONS -> TransactionsSection(dao)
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
                    pdfPicker.launch("application/pdf")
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
            var spec by remember { mutableStateOf(BANK_PW_SPECS.first()) }
            var fieldValues by remember { mutableStateOf<Map<PwField, String>>(emptyMap()) }
            var builderError by remember { mutableStateOf<String?>(null) }
            var trying by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { importState = ImportState.Idle },
                title = { Text("PDF is locked") },
                text = {
                    Column {
                        Text("Enter the statement password, or build it from your details below.")
                        s.error?.let {
                            FieldSpacer()
                            Text(it, color = MaterialTheme.colorScheme.error)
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
                                    BANK_PW_SPECS.forEach { b ->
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
                                            if (good != null) {
                                                importState = ImportState.Working
                                                scope.launch(Dispatchers.IO) {
                                                    runImport(context, dao, st.uri, st.fileName, st.kind, good) {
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
                        importState = ImportState.Working
                        scope.launch(Dispatchers.IO) {
                            runImport(context, dao, st.uri, st.fileName, st.kind, password.ifBlank { null }) {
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
                        importState = ImportState.Working
                        scope.launch(Dispatchers.IO) {
                            val skipped = commitImport(dao, s)
                            withContext(Dispatchers.Main) {
                                importState = ImportState.Done(s.txns.size, skipped)
                            }
                        }
                    }) { Text("Import") }
                },
                dismissButton = {
                    TextButton(onClick = { importState = ImportState.Idle }) { Text("Cancel") }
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
    data class Picked(val uri: Uri, val fileName: String) : ImportState
    data object Working : ImportState
    data class NeedsPassword(val uri: Uri, val fileName: String, val error: String?, val kind: StatementKind) : ImportState
    data class Preview(
        val uri: Uri,
        val fileName: String,
        val bankName: String,
        val txns: List<ParsedTxn>,
    ) : ImportState
    data class Done(val imported: Int, val skipped: Int) : ImportState
    data class Error(val message: String) : ImportState
}

private suspend fun runImport(
    context: android.content.Context,
    dao: app.finman.data.FinanceDao,
    uri: Uri,
    fileName: String,
    kind: StatementKind,
    password: String?,
    setState: (ImportState) -> Unit,
) {
    try {
        setState(ImportState.Working)
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            PdfTextExtractor.extract(context, input, password)
        } ?: throw IllegalStateException("Could not read the PDF.")
        if (text.isBlank()) throw IllegalStateException("No text found in this PDF (scanned image?).")
        val (bankName, txns) = when (kind) {
            StatementKind.CREDIT_CARD -> parseCcStatement(text)
            StatementKind.BANK -> throw IllegalStateException("Bank statements aren't supported yet — credit cards first.")
        }
        if (txns.isEmpty()) {
            throw IllegalStateException("No transactions recognized. This layout isn't supported yet.")
        }
        // Dedupe preview against existing hashes.
        val fresh = txns.filter { dao.hashExists(txnHash(it.dateMillis, it.amountPaise, it.description)) == 0 }
        withContext(Dispatchers.Main) {
            setState(ImportState.Preview(uri, fileName, bankName, fresh.ifEmpty { txns }))
        }
    } catch (e: PdfLockedException) {
        withContext(Dispatchers.Main) { setState(ImportState.NeedsPassword(uri, fileName, null, kind)) }
    } catch (e: PdfWrongPasswordException) {
        withContext(Dispatchers.Main) { setState(ImportState.NeedsPassword(uri, fileName, e.message, kind)) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodBar(sel: RangeSel, onChange: (RangeSel) -> Unit) {
    val zone = ZoneId.systemDefault()
    var showPicker by remember { mutableStateOf(false) }
    val presets = listOf(
        PeriodPreset.THIS_MONTH to "This month",
        PeriodPreset.LAST_MONTH to "Last month",
        PeriodPreset.LAST_3M to "3M",
        PeriodPreset.LAST_6M to "6M",
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(presets) { (p, name) ->
            FilterChip(
                selected = sel.preset == p,
                onClick = { onChange(presetRange(p, zone)) },
                label = { Text(name) },
            )
        }
        item {
            FilterChip(
                selected = sel.preset == PeriodPreset.CUSTOM,
                onClick = { showPicker = true },
                label = { Text(if (sel.preset == PeriodPreset.CUSTOM) sel.label(zone) else "Custom") },
                leadingIcon = {
                    Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                },
            )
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
                        onChange(RangeSel(from, to, PeriodPreset.CUSTOM))
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            },
        ) {
            DateRangePicker(state = state)
        }
    }
}

@Composable
private fun BankChips(banks: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (banks.size <= 1) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("All cards") },
            )
        }
        items(banks) { b ->
            FilterChip(
                selected = selected == b,
                onClick = { onSelect(if (selected == b) null else b) },
                label = { Text(b) },
            )
        }
    }
}

/** Card-payment credits (BBPS/BPPY "PAYMENT" rows) are transfers, not income. */
private fun isPaymentLike(description: String): Boolean =
    description.contains("payment", ignoreCase = true)

// ---- Dashboard ----

@Composable
private fun DashboardSection(dao: app.finman.data.FinanceDao) {
    val zone = ZoneId.systemDefault()
    var range by remember { mutableStateOf(presetRange(PeriodPreset.THIS_MONTH, zone)) }
    var bank by remember { mutableStateOf<String?>(null) }
    val banks by dao.observeDistinctBanks().collectAsState(initial = emptyList())
    val txns by dao.observeTxnsInRange(range.from, range.to).collectAsState(initial = emptyList())
    val filtered = remember(txns, bank) {
        if (bank == null) txns else txns.filter { it.bankName == bank }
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
            PeriodBar(range, onChange = { range = it })
            Spacer(Modifier.height(8.dp))
            BankChips(banks, bank, onSelect = { bank = it })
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
            item { EmptyListHint("No spending in this period.\nTap + to import a statement PDF.", Icons.Filled.PieChart) }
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
private fun TransactionsSection(dao: app.finman.data.FinanceDao) {
    val zone = ZoneId.systemDefault()
    var range by remember { mutableStateOf(presetRange(PeriodPreset.THIS_MONTH, zone)) }
    var bank by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf(TxnTypeFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<Txn?>(null) }
    val banks by dao.observeDistinctBanks().collectAsState(initial = emptyList())
    val txns by dao.observeTxnsInRange(range.from, range.to).collectAsState(initial = emptyList())
    val filtered = remember(txns, bank, type, query) {
        txns.filter { t ->
            (bank == null || t.bankName == bank) &&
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
        PeriodBar(range, onChange = { range = it })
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
        Spacer(Modifier.height(8.dp))
        BankChips(banks, bank, onSelect = { bank = it })
        Spacer(Modifier.height(4.dp))
        Text(
            "${filtered.size} transactions · ${range.label(zone)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        if (filtered.isEmpty()) {
            EmptyListHint("No transactions match.\nTry a wider period or clear the filters.")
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
