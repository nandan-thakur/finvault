package app.finman.ui.cards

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.ui.components.CopyableField
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.ScreenTitle
import app.finman.ui.components.SecretField
import app.finman.ui.docs.AttachmentSection
import app.finman.ui.components.VaultTextField
import app.finman.ui.scan.CardScanResult
import app.finman.util.formatPan
import app.finman.util.maskPan
import kotlinx.coroutines.launch

@Composable
fun CardDetailScreen(
    cardId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<CardEntry?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(cardId) { card = dao.getCard(cardId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit")
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete")
            }
        }
        val c = card
        if (c == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            ScreenTitle(c.label)
            CopyableField("Card holder", c.holderName)
            FieldSpacer()
            SecretField("Card number", formatPan(c.number), maskPan(c.number))
            FieldSpacer()
            CopyableField("Expiry", "%02d / %d".format(c.expiryMonth, c.expiryYear))
            FieldSpacer()
            SecretField("CVV", c.cvv, "•••")
            if (c.pin.isNotEmpty()) {
                FieldSpacer()
                SecretField("PIN", c.pin, "••••")
            }
            if (c.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", c.notes)
            }
            FieldSpacer()
            AttachmentSection(ownerType = "CARD", ownerId = cardId)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete card?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            dao.deleteCard(cardId)
                            confirmDelete = false
                            onBack()
                        }
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun CardEditScreen(
    cardId: Long?, // null = new card
    onDone: () -> Unit,
    onBack: () -> Unit,
    onScanClick: () -> Unit,
    onNfcClick: () -> Unit,
    scanResult: CardScanResult?,
    onScanConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var label by remember { mutableStateOf("") }
    var holderName by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var expiryMonth by remember { mutableStateOf("") }
    var expiryYear by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(cardId == null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Apply a fresh scan/NFC result into the form, then clear it.
    LaunchedEffect(scanResult) {
        scanResult?.let { r ->
            if (number.isEmpty()) number = r.pan
            r.expiryMonth?.let { if (expiryMonth.isEmpty()) expiryMonth = it.toString() }
            r.expiryYear?.let { if (expiryYear.isEmpty()) expiryYear = it.toString() }
            if (holderName.isEmpty() && r.holderName.isNotEmpty()) holderName = r.holderName
            onScanConsumed()
        }
    }

    LaunchedEffect(cardId) {
        if (cardId != null) {
            dao.getCard(cardId)?.let { c ->
                label = c.label
                holderName = c.holderName
                number = c.number
                expiryMonth = c.expiryMonth.toString()
                expiryYear = c.expiryYear.toString()
                cvv = c.cvv
                pin = c.pin
                notes = c.notes
            }
            loaded = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        ScreenTitle(if (cardId == null) "Add card" else "Edit card")
        if (!loaded) {
            Text("Loading…")
        } else {
            if (cardId == null) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onScanClick,
                        modifier = Modifier.weight(1f),
                    ) { Text("Scan card") }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onNfcClick,
                        modifier = Modifier.weight(1f),
                    ) { Text("Tap NFC card") }
                }
                FieldSpacer()
            }
            VaultTextField("Label (e.g. HDFC Regalia)", label, { label = it })
            FieldSpacer()
            VaultTextField("Card holder name", holderName, { holderName = it })
            FieldSpacer()
            VaultTextField("Card number", number, { number = it.filter(Char::isDigit).take(19) })
            FieldSpacer()
            Row(modifier = Modifier.fillMaxWidth()) {
                VaultTextField(
                    "Expiry month (MM)", expiryMonth,
                    { expiryMonth = it.filter(Char::isDigit).take(2) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                VaultTextField(
                    "Expiry year (YYYY)", expiryYear,
                    { expiryYear = it.filter(Char::isDigit).take(4) },
                    modifier = Modifier.weight(1f),
                )
            }
            FieldSpacer()
            VaultTextField("CVV", cvv, { cvv = it.filter(Char::isDigit).take(4) })
            FieldSpacer()
            VaultTextField("PIN (optional)", pin, { pin = it.filter(Char::isDigit).take(12) })
            FieldSpacer()
            VaultTextField("Notes (optional)", notes, { notes = it }, singleLine = false)
            FieldSpacer()
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                FieldSpacer()
            }
            Button(
                onClick = {
                    val month = expiryMonth.toIntOrNull()
                    val year = expiryYear.toIntOrNull()
                    error = when {
                        label.isBlank() -> "Label is required"
                        number.length < 12 -> "Card number looks too short"
                        month == null || month !in 1..12 -> "Enter expiry month as 1–12"
                        year == null || year < 2000 -> "Enter a valid expiry year"
                        cvv.isEmpty() -> "CVV is required"
                        else -> null
                    }
                    if (error == null) {
                        scope.launch {
                            val entry = CardEntry(
                                id = cardId ?: 0,
                                label = label.trim(),
                                holderName = holderName.trim(),
                                number = number,
                                expiryMonth = month!!,
                                expiryYear = year!!,
                                cvv = cvv,
                                pin = pin,
                                notes = notes.trim(),
                                updatedAt = System.currentTimeMillis(),
                            )
                            if (cardId == null) dao.insertCard(entry) else dao.updateCard(entry)
                            onDone()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save card")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}
