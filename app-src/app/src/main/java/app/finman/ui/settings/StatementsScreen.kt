package app.finman.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.FinanceDao
import app.finman.data.FetchAttention
import app.finman.data.GmailSender
import app.finman.data.Person
import app.finman.data.StatementCard
import app.finman.finance.ALL_BANK_SPECS
import app.finman.finance.kindOfBankId
import app.finman.finance.PrepareOutcome
import app.finman.finance.PdfLockedException
import app.finman.finance.PdfTextExtractor
import app.finman.finance.PdfWrongPasswordException
import app.finman.finance.cardDisplayLabel
import app.finman.finance.commitPreparedImport
import app.finman.finance.dismissAttention
import app.finman.finance.fetchDir
import app.finman.finance.prepareStatementImport
import app.finman.ui.finance.PasswordBuilderSection
import app.finman.ui.components.FieldSpacer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Statements: the statement settings manager.
 *
 * Three groups:
 * - Cards: auto-created on import (bank + detected last digits + optional
 *   nickname), assigned person, password shown only as "Saved ✓".
 * - Persons: "Me" by default; add/rename; delete reassigns cards first.
 * - Gmail: dormant until the fetcher exists — sender addresses per bank,
 *   prefilled and editable.
 *
 * Nothing here is mandatory before the first import: everything is learned,
 * this screen is for review and fixes.
 */
@Composable
fun StatementsScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).financeDao() }
    val scope = rememberCoroutineScope()
    val cards by dao.observeCards().collectAsState(initial = emptyList())
    val persons by dao.observePersons().collectAsState(initial = emptyList())
    val senders by dao.observeSenders().collectAsState(initial = emptyList())
    val attention by dao.observeAttention().collectAsState(initial = emptyList())

    var detailCard by remember { mutableStateOf<StatementCard?>(null) }
    var showAddCard by remember { mutableStateOf(false) }
    var showAddPerson by remember { mutableStateOf(false) }
    var renamePerson by remember { mutableStateOf<Person?>(null) }
    var deletePerson by remember { mutableStateOf<Person?>(null) }
    var retryItem by remember { mutableStateOf<FetchAttention?>(null) }

    fun personName(id: Long?): String =
        persons.find { it.id == id }?.name ?: "Unassigned"

    fun bankLabel(bankId: String, fallback: String): String =
        ALL_BANK_SPECS.find { it.id == bankId }?.displayName ?: fallback

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Statements", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // ---- Cards ----
            Text("Cards", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    if (cards.isEmpty()) {
                        Text(
                            "No cards yet — import a statement and FinMan will learn its card automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    cards.forEach { card ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { detailCard = card }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    cardDisplayLabel(card, bankLabel(card.bankId, card.bankName)),
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    personName(card.personId),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                if (!card.password.isNullOrBlank()) "Saved ✓" else "No password",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!card.password.isNullOrBlank())
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = { showAddCard = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add card or account")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            // ---- Needs attention (Gmail fetch failures) ----
            if (attention.isNotEmpty()) {
                Text("Needs attention", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(8.dp)) {
                        attention.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.bankName, fontWeight = FontWeight.Medium)
                                    Text(
                                        item.fileName.take(32),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        when (item.reason) {
                                            "unlock" -> "Couldn't unlock — the saved passwords didn't work."
                                            "unlock_nosaved" -> "No password saved for this card yet — enter it once."
                                            else -> "Couldn't read any transactions from this statement."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    TextButton(onClick = { retryItem = item }) { Text("Enter password") }
                                    TextButton(onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            dismissAttention(context, dao, item)
                                        }
                                    }) { Text("Dismiss") }
                                }
                            }
                        }
                        Text(
                            "Enter the password once — FinMan saves it to the card and imports the statement.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // ---- Persons ----
            Text("Persons", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    persons.forEach { person ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(person.name, fontWeight = FontWeight.Medium)
                                    if (person.isDefault) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "default",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { renamePerson = person }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Rename")
                            }
                            if (!person.isDefault) {
                                IconButton(onClick = { deletePerson = person }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    }
                    TextButton(onClick = { showAddPerson = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add person")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            // ---- Gmail (dormant) ----
            Text("Gmail", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Sender addresses the fetcher searches. Edit if your bank changes theirs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FieldSpacer()
                    Text(
                        "Account: not connected yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FieldSpacer()
                    ALL_BANK_SPECS.forEach { spec ->
                        SenderRow(
                            specId = spec.id,
                            displayName = spec.displayName,
                            current = senders.find { it.bankId == spec.id }?.sender.orEmpty(),
                            onSave = { value ->
                                scope.launch(Dispatchers.IO) {
                                    dao.saveSender(GmailSender(spec.id, value))
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    detailCard?.let { card ->
        CardDetailDialog(
            card = card,
            persons = persons,
            bankDisplayName = bankLabel(card.bankId, card.bankName),
            onDismiss = { detailCard = null },
            onSaved = { updated -> detailCard = updated },
            dao = dao,
        )
    }
    if (showAddCard) {
        AddCardDialog(
            persons = persons,
            dao = dao,
            onDismiss = { showAddCard = false },
        )
    }
    if (showAddPerson) {
        PersonNameDialog(
            title = "Add person",
            initial = "",
            onDismiss = { showAddPerson = false },
            onConfirm = { name ->
                showAddPerson = false
                scope.launch(Dispatchers.IO) {
                    dao.insertPerson(Person(name = name))
                }
            },
        )
    }
    renamePerson?.let { person ->
        PersonNameDialog(
            title = "Rename person",
            initial = person.name,
            onDismiss = { renamePerson = null },
            onConfirm = { name ->
                renamePerson = null
                scope.launch(Dispatchers.IO) {
                    dao.updatePerson(person.copy(name = name))
                }
            },
        )
    }
    deletePerson?.let { person ->
        DeletePersonDialog(
            person = person,
            persons = persons,
            dao = dao,
            onDismiss = { deletePerson = null },
        )
    }
    retryItem?.let { item ->
        RetryAttentionDialog(
            item = item,
            dao = dao,
            onDismiss = { retryItem = null },
        )
    }
}

/** Editable Gmail sender row (dormant config for the future fetcher). */
@Composable
private fun SenderRow(
    specId: String,
    displayName: String,
    current: String,
    onSave: (String) -> Unit,
) {
    var sender by remember(specId) { mutableStateOf(current) }
    // Refresh when the DB value changes underneath (e.g. after migration seed).
    androidx.compose.runtime.LaunchedEffect(current) {
        if (current.isNotEmpty() && sender.isEmpty()) sender = current
    }
    Text(displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    OutlinedTextField(
        value = sender,
        onValueChange = { v ->
            sender = v
            onSave(v.trim())
        },
        placeholder = { Text("sender address") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    FieldSpacer()
}

/** Card detail: nickname, person, read-only last-4, password (never shown), delete (unlink). */
@Composable
private fun CardDetailDialog(
    card: StatementCard,
    persons: List<Person>,
    bankDisplayName: String,
    dao: FinanceDao,
    onDismiss: () -> Unit,
    onSaved: (StatementCard) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var nickname by remember(card.id) { mutableStateOf(card.nickname.orEmpty()) }
    var personId by remember(card.id) { mutableStateOf(card.personId) }
    var personMenu by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var editingPassword by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val savedPw = !card.password.isNullOrBlank()

    fun persist(update: StatementCard) {
        scope.launch(Dispatchers.IO) {
            dao.updateCard(update)
            withContext(Dispatchers.Main) { onSaved(update) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(cardDisplayLabel(card, bankDisplayName)) },
        text = {
            Column {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Nickname (optional)") },
                    placeholder = { Text("e.g. Regalia") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldSpacer()
                Text("Person", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { personMenu = true }, modifier = Modifier.weight(1f)) {
                        Text(persons.find { it.id == personId }?.name ?: "Unassigned")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = personMenu, onDismissRequest = { personMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Unassigned") },
                            onClick = { personId = null; personMenu = false },
                        )
                        persons.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.name) },
                                onClick = { personId = p.id; personMenu = false },
                            )
                        }
                    }
                }
                FieldSpacer()
                Text(
                    "Card: ${card.last4?.let { "··$it" } ?: "not detected"} (auto-detected)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FieldSpacer()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (savedPw) "Password: Saved ✓" else "Password: not saved",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (savedPw) {
                        TextButton(onClick = {
                            scope.launch(Dispatchers.IO) {
                                val updated = card.copy(password = null)
                                dao.updateCard(updated)
                                withContext(Dispatchers.Main) { onSaved(updated) }
                            }
                        }) { Text("Clear") }
                    }
                    TextButton(onClick = { editingPassword = !editingPassword }) {
                        Text(if (savedPw) "Update" else "Set")
                    }
                }
                if (editingPassword) {
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = { Text("Statement password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FieldSpacer()
                    OutlinedButton(
                        onClick = {
                            val updated = card.copy(password = newPassword.ifBlank { null })
                            newPassword = ""
                            editingPassword = false
                            persist(updated)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save password") }
                }
                FieldSpacer()
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Delete card", color = MaterialTheme.colorScheme.error) }
                Text(
                    "Deletes the card only — imported statements and transactions are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                persist(
                    card.copy(
                        nickname = nickname.ifBlank { null },
                        personId = personId,
                    ),
                )
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete card?") },
            text = { Text("The card is removed. Its statements and transactions stay untouched.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch(Dispatchers.IO) {
                        dao.unlinkCard(card.id)
                        dao.deleteCard(card.id)
                        withContext(Dispatchers.Main) { onDismiss() }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

/** Manual card creation (rare path — cards are normally auto-created on import). */
@Composable
private fun AddCardDialog(
    persons: List<Person>,
    dao: FinanceDao,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var specId by remember { mutableStateOf(ALL_BANK_SPECS.first().id) }
    var bankMenu by remember { mutableStateOf(false) }
    var last4 by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var personId by remember { mutableStateOf<Long?>(persons.find { it.isDefault }?.id) }
    var personMenu by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add card or account") },
        text = {
            Column {
                Text("Bank", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { bankMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(ALL_BANK_SPECS.find { it.id == specId }?.displayName.orEmpty(), modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = bankMenu, onDismissRequest = { bankMenu = false }) {
                    ALL_BANK_SPECS.forEach { spec ->
                        DropdownMenuItem(
                            text = { Text(spec.displayName) },
                            onClick = { specId = spec.id; bankMenu = false },
                        )
                    }
                }
                FieldSpacer()
                OutlinedTextField(
                    value = last4,
                    onValueChange = { last4 = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Last digits (optional)") },
                    placeholder = { Text("e.g. 1517") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldSpacer()
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Nickname (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldSpacer()
                Text("Person", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { personMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        persons.find { it.id == personId }?.name ?: "Unassigned",
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = personMenu, onDismissRequest = { personMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Unassigned") },
                        onClick = { personId = null; personMenu = false },
                    )
                    persons.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.name) },
                            onClick = { personId = p.id; personMenu = false },
                        )
                    }
                }
                FieldSpacer()
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Statement password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val spec = ALL_BANK_SPECS.find { it.id == specId } ?: return@TextButton
                val now = System.currentTimeMillis()
                scope.launch(Dispatchers.IO) {
                    dao.insertCard(
                        StatementCard(
                            bankId = spec.id,
                            bankName = spec.displayName,
                            last4 = last4.ifBlank { null },
                            nickname = nickname.ifBlank { null },
                            personId = personId,
                            password = password.ifBlank { null },
                            lastUsedAt = now,
                            createdAt = now,
                        ),
                    )
                    withContext(Dispatchers.Main) { onDismiss() }
                }
            }) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PersonNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Delete a person: cards must be reassigned first (or the person keeps none). */
@Composable
private fun DeletePersonDialog(
    person: Person,
    persons: List<Person>,
    dao: FinanceDao,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var cardCount by remember { mutableStateOf<Int?>(null) }
    var targetId by remember { mutableStateOf<Long?>(null) }
    var targetMenu by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(person.id) {
        cardCount = withContext(Dispatchers.IO) { dao.cardCountForPerson(person.id) }
    }
    val others = persons.filter { it.id != person.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete ${person.name}?") },
        text = {
            Column {
                when (val n = cardCount) {
                    null -> Text("Checking…")
                    0 -> Text("This person has no cards. Delete?")
                    else -> {
                        Text("$n card${if (n == 1) "" else "s"} belong to ${person.name}. Move them to:")
                        FieldSpacer()
                        OutlinedButton(onClick = { targetMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                others.find { it.id == targetId }?.name ?: "Choose person",
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = targetMenu, onDismissRequest = { targetMenu = false }) {
                            others.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p.name) },
                                    onClick = { targetId = p.id; targetMenu = false },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        if ((cardCount ?: 0) > 0) {
                            dao.reassignCards(person.id, targetId)
                        }
                        dao.deletePerson(person.id)
                        withContext(Dispatchers.Main) { onDismiss() }
                    }
                },
                enabled = (cardCount ?: 0) == 0 || (targetId != null && others.isNotEmpty()),
            ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * "Whose card is this?" — asked once after importing a newly detected card.
 * The default person is preselected; one tap in the common case.
 */
@Composable
fun AssignCardPersonDialog(
    dao: FinanceDao,
    cardLabel: String,
    onDone: (personId: Long?, nickname: String?) -> Unit,
    onSkip: () -> Unit,
) {
    val persons by dao.observePersons().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selectedId by remember(persons) {
        mutableStateOf(persons.find { it.isDefault }?.id ?: persons.firstOrNull()?.id)
    }
    var nickname by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("New card detected") },
        text = {
            Column {
                Text("$cardLabel — whose card is this?")
                FieldSpacer()
                persons.forEach { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedId = p.id }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selectedId == p.id, onClick = { selectedId = p.id })
                        Spacer(Modifier.width(8.dp))
                        Text(p.name)
                    }
                }
                if (adding) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    scope.launch(Dispatchers.IO) {
                                        val id = dao.insertPerson(Person(name = newName.trim()))
                                        withContext(Dispatchers.Main) {
                                            selectedId = id
                                            newName = ""
                                            adding = false
                                        }
                                    }
                                }
                            },
                            enabled = newName.isNotBlank(),
                        ) { Text("Add") }
                    }
                } else {
                    TextButton(onClick = { adding = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("New person")
                    }
                }
                FieldSpacer()
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Nickname (optional)") },
                    placeholder = { Text("e.g. Regalia") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(selectedId, nickname.ifBlank { null }) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onSkip) { Text("Skip") }
        },
    )
}

/** Retry a queued statement with a freshly entered password. On success the
 * password is saved to the card, the statement imports, and the queue item
 * (plus its stored PDF) is removed. */
@Composable
private fun RetryAttentionDialog(
    item: FetchAttention,
    dao: FinanceDao,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var trying by remember { mutableStateOf(false) }

    fun doRetry(pw: String) {
        trying = true
        error = null
        scope.launch(Dispatchers.IO) {
            val spec = ALL_BANK_SPECS.find { it.id == item.bankId }
            val outcome = try {
                prepareStatementImport(
                    dao, context, item.fileName, item.bankId, spec?.displayName,
                    typedPassword = pw, savePassword = true, kind = kindOfBankId(item.bankId),
                ) { java.io.File(fetchDir(context), item.storedName).inputStream() }
            } catch (e: Exception) {
                PrepareOutcome.Failed(e.message ?: "unexpected error")
            }
            when (outcome) {
                is PrepareOutcome.Ok -> {
                    val p = outcome.prepared
                    commitPreparedImport(
                        dao, p.bankName, item.fileName, p.txns, p.period, p.card?.id,
                    )
                    dismissAttention(context, dao, item)
                    withContext(Dispatchers.Main) { onDismiss() }
                }
                is PrepareOutcome.Locked ->
                    withContext(Dispatchers.Main) {
                        trying = false
                        error = "That password didn't work."
                    }
                is PrepareOutcome.Failed ->
                    withContext(Dispatchers.Main) {
                        trying = false
                        error = outcome.message
                    }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!trying) onDismiss() },
        title = { Text(item.bankName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(item.fileName.take(40), style = MaterialTheme.typography.bodySmall)
                if (item.reason == "parse") {
                    // Unlock already worked for these; the parser just found
                    // nothing (zero-spend period or a layout since fixed).
                    FieldSpacer()
                    Text(
                        "This statement unlocked fine but no transactions were recognized — " +
                            "likely a zero-spend period, or a layout that's since been fixed. " +
                            "Retry imports it with the current parser.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    FieldSpacer()
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        label = { Text("Statement password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let {
                        FieldSpacer()
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    FieldSpacer()
                    PasswordBuilderSection(
                        initialBankId = item.bankId,
                        testPassword = { cand ->
                            try {
                                java.io.File(fetchDir(context), item.storedName).inputStream().use { input ->
                                    PdfTextExtractor.extract(context, input, cand)
                                }
                                true
                            } catch (_: PdfWrongPasswordException) {
                                false
                            } catch (_: PdfLockedException) {
                                false
                            }
                        },
                        onUnlocked = { good -> doRetry(good) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { doRetry(password) },
                enabled = !trying && (item.reason == "parse" || password.isNotBlank()),
            ) {
                Text(
                    if (trying) "Trying…"
                    else if (item.reason == "parse") "Retry import"
                    else "Unlock & import",
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !trying) { Text("Cancel") }
        },
    )
}
