package app.finman.ui.fresh

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.finman.data.BankAccountEntry
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import app.finman.data.SecureNoteEntry
import app.finman.ui.nfc.NfcAutoReadEffect
import app.finman.ui.scan.CardScanResult
import app.finman.ui.scan.IdScanResult
import app.finman.util.CardNetwork
import app.finman.util.detectNetwork
import app.finman.util.formatCardNumber
import app.finman.util.luhnValid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ID_TYPES = listOf(
    "Aadhaar", "PAN", "Driving Licence", "Passport", "Voter ID", "Vehicle RC", "Other",
)
private val BANK_OPTIONS = listOf(
    "HDFC", "ICICI", "SBI", "Axis", "Kotak", "Amex", "BOB", "IndusInd", "Yes Bank", "Other",
)
private val NETWORK_OPTIONS = CardNetwork.entries
    .filter { it != CardNetwork.UNKNOWN }
    .map { it.displayName }

/** Inline field error text (mockup 28). */
@Composable
private fun FieldError(message: String?) {
    if (message != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** Confirm dialog when leaving a dirty form. */
@Composable
private fun DiscardDialog(onDiscard: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("Discard changes?") },
        text = {
            Text(
                "You have unsaved changes. Leaving now loses them.",
                style = MaterialTheme.typography.bodyLarge,
                color = ink2(),
            )
        },
        confirmButton = {
            TextButton(onClick = onDiscard) { Text("Discard", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onStay) { Text("Keep editing", color = emerald()) }
        },
    )
}

/** Simple single-choice dropdown used by the Bank/Network/ID-type selects. */
@Composable
private fun SelectWithMenu(
    label: String,
    options: List<String>,
    value: String?,
    placeholder: String,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    FieldLabel(label)
    Spacer(Modifier.height(6.dp))
    androidx.compose.foundation.layout.Box {
        SelectField(
            value = value,
            placeholder = placeholder,
            onClick = { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(option)
                        open = false
                    },
                )
            }
        }
    }
}

/* ============================ Card form ============================ */

@Composable
fun CardEditScreenFresh(
    cardId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
    onScanClick: () -> Unit,
    scanResult: CardScanResult?,
    onScanConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(cardId == null) }
    var existing by remember { mutableStateOf<CardEntry?>(null) }

    var label by remember { mutableStateOf("") }
    var holder by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    var cardPin by remember { mutableStateOf("") }
    var bank by remember { mutableStateOf<String?>(null) }
    var owner by remember { mutableStateOf("Me") }
    var network by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf("Credit") }
    var note by remember { mutableStateOf("") }

    var attempted by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(cardId) {
        if (cardId != null) {
            val entry = withContext(Dispatchers.IO) { dao.getCard(cardId) }
            if (entry != null) {
                existing = entry
                label = entry.label
                holder = entry.holderName
                number = formatCardNumber(entry.number)
                expiry = "%02d/%02d".format(entry.expiryMonth, entry.expiryYear % 100)
                cvv = entry.cvv
                cardPin = entry.pin
                bank = entry.bank.ifEmpty { null }
                owner = entry.owner.ifEmpty { "Me" }
                network = entry.network.ifEmpty { null }
                type = entry.cardType.ifEmpty { "Credit" }
                note = entry.notes
            }
            loaded = true
        }
    }

    LaunchedEffect(scanResult) {
        scanResult?.let { r ->
            number = formatCardNumber(r.pan)
            if (r.expiryMonth != null && r.expiryYear != null) {
                expiry = "%02d/%02d".format(r.expiryMonth, r.expiryYear % 100)
            }
            if (r.holderName.isNotBlank()) holder = r.holderName
            onScanConsumed()
        }
    }

    // NFC auto-read: while this form is visible and NFC is on, tapping a
    // contactless card fills the number and expiry in place - no button,
    // no popup. The hint row below shows the live status; null hides it.
    var nfcHint by remember { mutableStateOf<String?>(null) }
    // Overwrite guard: a second tap only fills when the number field is
    // still empty or still holds what the previous tap put there; a number
    // the user typed themselves is never clobbered.
    var lastNfcFill by remember { mutableStateOf<String?>(null) }
    NfcAutoReadEffect(
        onRead = { r ->
            val current = number.filter(Char::isDigit)
            if (current.isEmpty() || current == lastNfcFill) {
                number = formatCardNumber(r.pan)
                if (r.expiryMonth != null && r.expiryYear != null) {
                    expiry = "%02d/%02d".format(r.expiryMonth, r.expiryYear % 100)
                }
                if (r.holderName.isNotBlank()) holder = r.holderName
                lastNfcFill = r.pan.filter(Char::isDigit)
                true
            } else {
                false
            }
        },
        onStatus = { nfcHint = it },
    )

    val digits = number.filter(Char::isDigit)
    val expiryDigits = expiry.filter(Char::isDigit)
    val detected = if (digits.length >= 2) detectNetwork(digits).displayName else null
    val effectiveNetwork = network ?: detected

    val dirty = label.isNotBlank() || holder.isNotBlank() || digits.isNotEmpty() ||
        cvv.isNotEmpty() || cardPin.isNotEmpty() || note.isNotBlank()

    fun numberError(): String? = when {
        digits.isEmpty() -> "Enter the card number"
        digits.length !in 14..19 -> "Card numbers have 14 to 19 digits"
        !luhnValid(digits) -> "That card number doesn't look right"
        else -> null
    }
    fun expiryError(): String? {
        if (expiryDigits.length != 4) return "Use MM/YY"
        val m = expiryDigits.take(2).toInt()
        if (m !in 1..12) return "Month must be 01–12"
        return null
    }
    fun cvvError(): String? = when {
        cvv.isEmpty() -> "Enter the CVV"
        cvv.length !in 3..4 -> "CVV is 3–4 digits"
        else -> null
    }
    fun pinError(): String? = if (cardPin.isNotEmpty() && cardPin.length !in 4..6) "PIN is 4 to 6 digits" else null
    fun holderError(): String? = if (holder.isBlank()) "Enter the name on the card" else null
    fun labelError(): String? = if (label.isBlank()) "Give the card a name, e.g. HDFC Regalia" else null

    val valid = labelError() == null && holderError() == null &&
        numberError() == null && expiryError() == null && cvvError() == null && pinError() == null

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    if (!loaded) return

    FormScaffold(
        title = if (cardId == null) "Add card" else "Edit card",
        onClose = ::requestClose,
        actionLabel = if (cardId == null) "Save card" else "Save changes",
        onAction = {
            if (!valid) {
                attempted = true
                return@FormScaffold
            }
            val month = expiryDigits.take(2).toInt()
            val year = 2000 + expiryDigits.takeLast(2).toInt()
            val now = System.currentTimeMillis()
            val entry = (existing ?: CardEntry(label = "", holderName = "", number = "", expiryMonth = 1, expiryYear = 2000, cvv = "")).copy(
                label = label.trim(),
                holderName = holder.trim(),
                number = digits,
                expiryMonth = month,
                expiryYear = year,
                cvv = cvv,
                pin = cardPin,
                notes = note.trim(),
                owner = owner,
                bank = bank ?: "",
                cardType = type,
                network = if (network != null) network!! else "",
                updatedAt = now,
                createdAt = existing?.createdAt ?: now,
            )
            scope.launch(Dispatchers.IO) {
                if (existing == null) dao.insertCard(entry) else dao.updateCard(entry)
                withContext(Dispatchers.Main) { onDone() }
            }
        },
    ) {
        FieldLabel("Card name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = label, onValueChange = { label = it }, placeholder = "e.g. HDFC Regalia")
        if (attempted) FieldError(labelError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Cardholder name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = holder, onValueChange = { holder = it }, placeholder = "Name on the card")
        if (attempted) FieldError(holderError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Card number")
        Spacer(Modifier.height(6.dp))
        FreshField(
            value = number,
            onValueChange = { typed ->
                val d = typed.filter(Char::isDigit).take(19)
                number = formatCardNumber(d)
            },
            placeholder = "0000 0000 0000 0000",
            mono = true,
            keyboardType = KeyboardType.Number,
            trailing = {
                IconButton(onClick = onScanClick) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = "Scan card", tint = ink2())
                }
            },
        )
        if (attempted) FieldError(numberError())
        if (nfcHint != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Nfc, contentDescription = null, tint = ink2())
                Spacer(Modifier.width(8.dp))
                Text(nfcHint!!, style = MaterialTheme.typography.bodyMedium, color = ink2())
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                FieldLabel("Expiry")
                Spacer(Modifier.height(6.dp))
                FreshField(
                    value = expiry,
                    onValueChange = { typed ->
                        val d = typed.filter(Char::isDigit).take(4)
                        expiry = if (d.length > 2) d.take(2) + "/" + d.drop(2) else d
                    },
                    placeholder = "MM/YY",
                    mono = true,
                    keyboardType = KeyboardType.Number,
                )
                if (attempted) FieldError(expiryError())
            }
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                FieldLabel("CVV")
                Spacer(Modifier.height(6.dp))
                FreshField(
                    value = cvv,
                    onValueChange = { cvv = it.filter(Char::isDigit).take(4) },
                    placeholder = "•••",
                    mono = true,
                    keyboardType = KeyboardType.NumberPassword,
                )
                if (attempted) FieldError(cvvError())
            }
        }
        Spacer(Modifier.height(16.dp))

        FieldLabel("Card PIN (optional)")
        Spacer(Modifier.height(6.dp))
        FreshField(
            secret = true,
            value = cardPin,
            onValueChange = { cardPin = it.filter(Char::isDigit).take(6) },
            placeholder = "4 to 6 digits",
            mono = true,
            keyboardType = KeyboardType.NumberPassword,
        )
        if (attempted) FieldError(pinError())
        Spacer(Modifier.height(16.dp))

        SelectWithMenu(
            label = "Bank",
            options = BANK_OPTIONS,
            value = bank,
            placeholder = "Select bank",
            onSelect = { bank = it },
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Owner")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentChip("Me", selected = owner == "Me", onClick = { owner = "Me" })
            SegmentChip("Family member", selected = owner != "Me", onClick = { owner = "Family member" })
        }
        Spacer(Modifier.height(16.dp))

        SelectWithMenu(
            label = "Network",
            options = NETWORK_OPTIONS,
            value = effectiveNetwork,
            placeholder = "Visa, Mastercard, RuPay…",
            onSelect = { network = it },
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Type")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentChip("Credit", selected = type == "Credit", onClick = { type = "Credit" })
            SegmentChip("Debit", selected = type == "Debit", onClick = { type = "Debit" })
        }
        Spacer(Modifier.height(16.dp))

        FieldLabel("Note", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = note, onValueChange = { note = it }, placeholder = "e.g. primary household card")
    }

    if (showDiscard) {
        DiscardDialog(
            onDiscard = {
                showDiscard = false
                onBack()
            },
            onStay = { showDiscard = false },
        )
    }
}

/* ============================ Login form ============================ */

@Composable
fun PasswordEditScreenFresh(
    passwordId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(passwordId == null) }
    var existing by remember { mutableStateOf<PasswordEntry?>(null) }

    var title by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(passwordId) {
        if (passwordId != null) {
            val entry = withContext(Dispatchers.IO) { dao.getPassword(passwordId) }
            if (entry != null) {
                existing = entry
                title = entry.title
                username = entry.username
                password = entry.password
                url = entry.url
                note = entry.notes
            }
            loaded = true
        }
    }

    val dirty = title.isNotBlank() || username.isNotBlank() || password.isNotEmpty()
    fun titleError(): String? = if (title.isBlank()) "Name this login, e.g. Gmail" else null
    fun usernameError(): String? = if (username.isBlank()) "Enter the username or email" else null
    fun passwordError(): String? = if (password.isEmpty()) "Enter the password" else null
    val valid = titleError() == null && usernameError() == null && passwordError() == null

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    if (!loaded) return

    FormScaffold(
        title = if (passwordId == null) "Add login" else "Edit login",
        onClose = ::requestClose,
        actionLabel = if (passwordId == null) "Save login" else "Save changes",
        onAction = {
            if (!valid) {
                attempted = true
                return@FormScaffold
            }
            val now = System.currentTimeMillis()
            val entry = (existing ?: PasswordEntry(title = "", username = "", password = "")).copy(
                title = title.trim(),
                username = username.trim(),
                password = password,
                url = url.trim(),
                notes = note.trim(),
                updatedAt = now,
                createdAt = existing?.createdAt ?: now,
            )
            scope.launch(Dispatchers.IO) {
                if (existing == null) dao.insertPassword(entry) else dao.updatePassword(entry)
                withContext(Dispatchers.Main) { onDone() }
            }
        },
    ) {
        FieldLabel("Name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = title, onValueChange = { title = it }, placeholder = "e.g. Gmail")
        if (attempted) FieldError(titleError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Username or email")
        Spacer(Modifier.height(6.dp))
        FreshField(value = username, onValueChange = { username = it }, placeholder = "you@example.com", mono = true)
        if (attempted) FieldError(usernameError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Password")
        Spacer(Modifier.height(6.dp))
        FreshField(value = password, onValueChange = { password = it }, placeholder = "Password", mono = true)
        if (attempted) FieldError(passwordError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Website", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = url, onValueChange = { url = it }, placeholder = "https://…", keyboardType = KeyboardType.Uri)
        Spacer(Modifier.height(16.dp))

        FieldLabel("Note", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = note, onValueChange = { note = it }, placeholder = "e.g. recovery phone ends 7061")
    }

    if (showDiscard) {
        DiscardDialog(
            onDiscard = {
                showDiscard = false
                onBack()
            },
            onStay = { showDiscard = false },
        )
    }
}

/* ============================ ID form ============================ */

@Composable
fun IdEditScreenFresh(
    idEntryId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
    onScanClick: () -> Unit = {},
    scanResult: IdScanResult? = null,
    onScanConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(idEntryId == null) }
    var existing by remember { mutableStateOf<IdEntry?>(null) }

    var idType by remember { mutableStateOf(ID_TYPES[0]) }
    var label by remember { mutableStateOf("") }
    var idNumber by remember { mutableStateOf("") }
    var nameOnId by remember { mutableStateOf("") }
    var validTill by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(idEntryId) {
        if (idEntryId != null) {
            val entry = withContext(Dispatchers.IO) { dao.getId(idEntryId) }
            if (entry != null) {
                existing = entry
                idType = entry.idType
                label = entry.label
                idNumber = entry.idNumber
                nameOnId = entry.nameOnId
                validTill = entry.validTill
                address = entry.address
                note = entry.notes
            }
            loaded = true
        }
    }

    LaunchedEffect(scanResult) {
        scanResult?.let { r ->
            if (r.idType in ID_TYPES) idType = r.idType
            if (r.idNumber.isNotBlank()) idNumber = r.idNumber
            if (r.nameOnId.isNotBlank()) nameOnId = r.nameOnId
            if (r.address.isNotBlank()) address = r.address
            if (r.notes.isNotBlank()) note = r.notes
            onScanConsumed()
        }
    }

    val dirty = label.isNotBlank() || idNumber.isNotBlank() || nameOnId.isNotBlank()
    fun labelError(): String? = if (label.isBlank()) "Name this ID, e.g. Nandan — Aadhaar" else null
    fun numberError(): String? = if (idNumber.isBlank()) "Enter the ID number" else null
    val valid = labelError() == null && numberError() == null

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    if (!loaded) return

    FormScaffold(
        title = if (idEntryId == null) "Add ID" else "Edit ID",
        onClose = ::requestClose,
        actionLabel = if (idEntryId == null) "Save ID" else "Save changes",
        onAction = {
            if (!valid) {
                attempted = true
                return@FormScaffold
            }
            val now = System.currentTimeMillis()
            val entry = (existing ?: IdEntry(idType = idType, label = "", idNumber = "")).copy(
                idType = idType,
                label = label.trim(),
                idNumber = idNumber.trim(),
                nameOnId = nameOnId.trim(),
                validTill = validTill.trim(),
                address = address.trim(),
                notes = note.trim(),
                updatedAt = now,
                createdAt = existing?.createdAt ?: now,
            )
            scope.launch(Dispatchers.IO) {
                if (existing == null) dao.insertId(entry) else dao.updateId(entry)
                withContext(Dispatchers.Main) { onDone() }
            }
        },
    ) {
        SelectWithMenu(
            label = "ID type",
            options = ID_TYPES,
            value = idType,
            placeholder = "Select type",
            onSelect = { idType = it },
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = label, onValueChange = { label = it }, placeholder = "e.g. Nandan — Aadhaar")
        if (attempted) FieldError(labelError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("ID number")
        Spacer(Modifier.height(6.dp))
        FreshField(value = idNumber, onValueChange = { idNumber = it }, placeholder = "0000 0000 0000", mono = true)
        if (attempted) FieldError(numberError())
        Spacer(Modifier.height(4.dp))
        EmeraldTextAction("Scan ID with camera instead", onClick = onScanClick)
        Spacer(Modifier.height(12.dp))

        FieldLabel("Name on ID", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = nameOnId, onValueChange = { nameOnId = it }, placeholder = "As printed")
        Spacer(Modifier.height(16.dp))

        FieldLabel("Valid till", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = validTill, onValueChange = { validTill = it }, placeholder = "e.g. 31 Dec 2030")
        Spacer(Modifier.height(16.dp))

        FieldLabel("Address", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(
            value = address,
            onValueChange = { address = it },
            placeholder = "Address on the ID",
            singleLine = false,
            minHeight = 88.dp,
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Note", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = note, onValueChange = { note = it }, placeholder = "e.g. linked mobile ends 7061")
    }

    if (showDiscard) {
        DiscardDialog(
            onDiscard = {
                showDiscard = false
                onBack()
            },
            onStay = { showDiscard = false },
        )
    }
}

/* ============================ Note form ============================ */

@Composable
fun NoteEditScreenFresh(
    noteId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(noteId == null) }
    var existing by remember { mutableStateOf<SecureNoteEntry?>(null) }

    var title by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf(listOf("")) }
    var attempted by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            val entry = withContext(Dispatchers.IO) { dao.getNote(noteId) }
            if (entry != null) {
                existing = entry
                title = entry.title
                blocks = app.finman.data.NoteBlocks.decode(entry.body)
            }
            loaded = true
        }
    }

    val dirty = title.isNotBlank() || blocks.any { it.isNotBlank() }
    fun titleError(): String? = if (title.isBlank()) "Give the note a title" else null
    val valid = titleError() == null

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    if (!loaded) return

    FormScaffold(
        title = if (noteId == null) "Add note" else "Edit note",
        onClose = ::requestClose,
        actionLabel = if (noteId == null) "Save note" else "Save changes",
        onAction = {
            if (!valid) {
                attempted = true
                return@FormScaffold
            }
            val now = System.currentTimeMillis()
            val entry = (existing ?: SecureNoteEntry(title = "")).copy(
                title = title.trim(),
                body = app.finman.data.NoteBlocks.encode(blocks),
                updatedAt = now,
                createdAt = existing?.createdAt ?: now,
            )
            scope.launch(Dispatchers.IO) {
                if (existing == null) dao.insertNote(entry) else dao.updateNote(entry)
                withContext(Dispatchers.Main) { onDone() }
            }
        },
    ) {
        FieldLabel("Title")
        Spacer(Modifier.height(6.dp))
        FreshField(value = title, onValueChange = { title = it }, placeholder = "e.g. Insurance renewal checklist")
        if (attempted) FieldError(titleError())
        Spacer(Modifier.height(16.dp))

        blocks.forEachIndexed { index, text ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    FieldLabel(if (blocks.size > 1) "Note ${index + 1}" else "Note")
                }
                if (blocks.size > 1) {
                    IconButton(onClick = { blocks = blocks.filterIndexed { i, _ -> i != index } }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove note part ${index + 1}", tint = ink())
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            FreshField(
                value = text,
                onValueChange = { v -> blocks = blocks.mapIndexed { i, old -> if (i == index) v else old } },
                placeholder = "Write it down…",
                singleLine = false,
                minHeight = if (blocks.size > 1) 100.dp else 180.dp,
            )
            Spacer(Modifier.height(12.dp))
        }
        EmeraldTextAction("+ Add another note part") { blocks = blocks + "" }
    }

    if (showDiscard) {
        DiscardDialog(
            onDiscard = {
                showDiscard = false
                onBack()
            },
            onStay = { showDiscard = false },
        )
    }
}

/* ============================ Bank account form ============================ */

private val BANK_ACCOUNT_TYPES = listOf("Savings", "Current", "Salary", "NRE", "NRO", "Other")

/** Formats epoch ms as DD/MM/YYYY for the password-last-updated field. */
internal fun formatBankDate(epochMillis: Long): String =
    java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(java.util.Date(epochMillis))

/** Strict DD/MM/YYYY parse; null when invalid. */
internal fun parseBankDate(text: String): Long? {
    val fmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US)
    fmt.isLenient = false
    return runCatching { fmt.parse(text.trim())?.time }.getOrNull()
}

/**
 * Add/edit a bank account. The "password last updated" date defaults to
 * today on add (and to the stored date on edit), is freely editable, and
 * auto-resets to today when the net-banking password field is changed
 * unless the user has already typed a date themselves. Viewing the item
 * never changes it.
 */
@Composable
fun BankEditScreenFresh(
    bankId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(bankId == null) }
    var existing by remember { mutableStateOf<BankAccountEntry?>(null) }

    var label by remember { mutableStateOf("") }
    var bankName by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var ifsc by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf<String?>(null) }
    var holderName by remember { mutableStateOf("") }
    var ibUserId by remember { mutableStateOf("") }
    var ibPassword by remember { mutableStateOf("") }
    var passwordDate by remember { mutableStateOf(formatBankDate(System.currentTimeMillis())) }
    var dateTouched by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(bankId) {
        if (bankId != null) {
            val entry = withContext(Dispatchers.IO) { dao.getBankAccount(bankId) }
            if (entry != null) {
                existing = entry
                label = entry.label
                bankName = entry.bankName
                accountNumber = entry.accountNumber
                ifsc = entry.ifsc
                branch = entry.branch
                accountType = entry.accountType.ifBlank { null }
                holderName = entry.holderName
                ibUserId = entry.ibUserId
                ibPassword = entry.ibPassword
                passwordDate = formatBankDate(entry.passwordUpdatedAt)
            }
            loaded = true
        }
    }

    val dirty = label.isNotBlank() || bankName.isNotBlank() || accountNumber.isNotBlank() ||
        ibPassword.isNotEmpty()
    fun labelError(): String? = if (label.isBlank()) "Name this account, e.g. HDFC Savings" else null
    fun bankError(): String? = if (bankName.isBlank()) "Enter the bank name" else null
    fun numberError(): String? = when {
        accountNumber.isBlank() -> "Enter the account number"
        accountNumber.filter(Char::isDigit).length < 6 -> "That looks too short"
        else -> null
    }
    fun dateError(): String? = when {
        passwordDate.isBlank() -> "Enter the date the password was last changed"
        parseBankDate(passwordDate) == null -> "Use DD/MM/YYYY"
        else -> null
    }
    val valid = labelError() == null && bankError() == null && numberError() == null && dateError() == null

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    if (!loaded) return

    FormScaffold(
        title = if (bankId == null) "Add bank account" else "Edit bank account",
        onClose = ::requestClose,
        actionLabel = if (bankId == null) "Save account" else "Save changes",
        onAction = {
            if (!valid) {
                attempted = true
                return@FormScaffold
            }
            val now = System.currentTimeMillis()
            val entry = (existing ?: BankAccountEntry(label = "", bankName = "", accountNumber = "")).copy(
                label = label.trim(),
                bankName = bankName.trim(),
                accountNumber = accountNumber.trim(),
                ifsc = ifsc.trim().uppercase(),
                branch = branch.trim(),
                accountType = accountType ?: "",
                holderName = holderName.trim(),
                ibUserId = ibUserId.trim(),
                ibPassword = ibPassword,
                passwordUpdatedAt = parseBankDate(passwordDate) ?: now,
                notes = note.trim(),
                updatedAt = now,
                createdAt = existing?.createdAt ?: now,
            )
            scope.launch(Dispatchers.IO) {
                if (existing == null) dao.insertBankAccount(entry) else dao.updateBankAccount(entry)
                withContext(Dispatchers.Main) { onDone() }
            }
        },
    ) {
        FieldLabel("Account name")
        Spacer(Modifier.height(6.dp))
        FreshField(value = label, onValueChange = { label = it }, placeholder = "e.g. HDFC Savings")
        if (attempted) FieldError(labelError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Bank")
        Spacer(Modifier.height(6.dp))
        FreshField(value = bankName, onValueChange = { bankName = it }, placeholder = "e.g. HDFC Bank")
        if (attempted) FieldError(bankError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Account number")
        Spacer(Modifier.height(6.dp))
        FreshField(value = accountNumber, onValueChange = { accountNumber = it }, placeholder = "Account number", mono = true, keyboardType = KeyboardType.Number)
        if (attempted) FieldError(numberError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("IFSC", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = ifsc, onValueChange = { ifsc = it }, placeholder = "e.g. HDFC0001234", mono = true)
        Spacer(Modifier.height(16.dp))

        FieldLabel("Branch", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = branch, onValueChange = { branch = it }, placeholder = "e.g. Ranchi Main")
        Spacer(Modifier.height(16.dp))

        SelectWithMenu(
            label = "Account type",
            options = BANK_ACCOUNT_TYPES,
            value = accountType,
            placeholder = "Optional",
            onSelect = { accountType = it },
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Account holder", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = holderName, onValueChange = { holderName = it }, placeholder = "Name as on the account")
        Spacer(Modifier.height(16.dp))

        FieldLabel("Net-banking user ID", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = ibUserId, onValueChange = { ibUserId = it }, placeholder = "Customer ID / user ID", mono = true)
        Spacer(Modifier.height(16.dp))

        FieldLabel("Net-banking password", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(
            value = ibPassword,
            onValueChange = {
                ibPassword = it
                // The password changed: refresh its last-updated date unless
                // the user already typed a date of their own.
                if (!dateTouched) passwordDate = formatBankDate(System.currentTimeMillis())
            },
            placeholder = "Password",
            mono = true,
            secret = true,
        )
        Spacer(Modifier.height(16.dp))

        FieldLabel("Password last updated", trailing = "· DD/MM/YYYY")
        Spacer(Modifier.height(6.dp))
        FreshField(
            value = passwordDate,
            onValueChange = {
                passwordDate = it
                dateTouched = true
            },
            placeholder = formatBankDate(System.currentTimeMillis()),
            mono = true,
            keyboardType = KeyboardType.Number,
        )
        if (attempted) FieldError(dateError())
        Spacer(Modifier.height(16.dp))

        FieldLabel("Note", trailing = "· optional")
        Spacer(Modifier.height(6.dp))
        FreshField(value = note, onValueChange = { note = it }, placeholder = "e.g. linked to family FD")
    }

    if (showDiscard) {
        DiscardDialog(
            onDiscard = {
                showDiscard = false
                onBack()
            },
            onStay = { showDiscard = false },
        )
    }
}
