package app.finman.ui.cards

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.finman.data.CardEntry
import app.finman.data.FinManDatabase
import app.finman.ui.components.CopyableField
import app.finman.ui.components.DetailTimestamps
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultDetailScaffold
import app.finman.ui.components.VaultSecretField
import app.finman.ui.components.VaultTextField
import app.finman.ui.components.shareText
import app.finman.ui.docs.AttachmentSection
import app.finman.ui.scan.CardScanResult
import app.finman.util.CardNetwork
import app.finman.util.Clipboard
import app.finman.util.detectNetwork
import app.finman.util.formatCardNumber
import app.finman.util.formatPan
import app.finman.util.luhnValid
import app.finman.util.maskPan
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * Card detail. Observes the cards Flow (not a one-shot load), so an edit
 * saved on the edit screen refreshes this screen on return. Delete offers
 * Snackbar Undo: the entry is re-inserted with its original id when Undo
 * is tapped; only after the Snackbar times out do we navigate back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CardDetailScreen(
    cardId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    // Shared-transition wiring from MainActivity (DESIGN_LANGUAGE.md §2):
    // null when the screen is opened without a row transition.
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Flow observation: edits refresh on return (no stale LaunchedEffect(id) load).
    val cards by dao.observeCards().collectAsState(initial = emptyList())
    val card = cards.firstOrNull { it.id == cardId }

    fun copiedFeedback(label: String) {
        scope.launch {
            val suffix = Clipboard.clearMessage(context)
                .let { if (it.isEmpty()) "" else " — $it" }
            snackbarHostState.showSnackbar("$label copied$suffix")
        }
    }

    // Share sends metadata only (label, holder, network, last 4, expiry) —
    // never the full number, CVV or PIN.
    val shareCard = card?.let { c ->
        {
            val last4 = c.number.filter(Char::isDigit).takeLast(4)
            shareText(
                context,
                "Card: ${c.label}",
                "Card: ${c.label}\nHolder: ${c.holderName}\n" +
                    "Network: ${detectNetwork(c.number).displayName} · •••• $last4\n" +
                    "Expiry: %02d/%02d".format(c.expiryMonth, c.expiryYear % 100),
            )
        }
    }

    VaultDetailScaffold(
        title = card?.label ?: "Loading…",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        sharedBoundsKey = "vault-item-$cardId",
        sharedElementKey = "vault-title-$cardId",
        onBack = onBack,
        onEdit = onEdit,
        onShare = shareCard,
        onDeleteConfirmed = {
            val deleted = card ?: return@VaultDetailScaffold
            scope.launch {
                dao.deleteCard(cardId)
                val result = snackbarHostState.showSnackbar(
                    message = "Card deleted",
                    actionLabel = "Undo",
                )
                if (result == SnackbarResult.ActionPerformed) {
                    dao.insertCard(deleted)
                } else {
                    onBack()
                }
            }
        },
        deleteTitle = "Delete card?",
        deleteMessage = "This deletes the card from your vault.",
        snackbarHostState = snackbarHostState,
    ) {
        val c = card
        if (c == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            // Card visual: network + masked number, with big copy buttons
            // (checkout is the common use — one tap, no hunting).
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = detectNetwork(c.number).displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "Exp %02d/%02d".format(c.expiryMonth, c.expiryYear % 100),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = formatPan(c.number),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = c.holderName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FieldSpacer()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (Clipboard.copyText(context, "Card number", c.number)) {
                            copiedFeedback("Card number")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Copy number") }
                OutlinedButton(
                    onClick = {
                        val expiry = "%02d/%02d".format(c.expiryMonth, c.expiryYear % 100)
                        if (Clipboard.copyText(context, "Expiry", expiry)) {
                            copiedFeedback("Expiry")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Copy expiry") }
                OutlinedButton(
                    onClick = {
                        if (c.cvv.isNotEmpty() &&
                            Clipboard.copyText(context, "CVV", c.cvv)
                        ) {
                            copiedFeedback("CVV")
                        }
                    },
                    enabled = c.cvv.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text("Copy CVV") }
            }
            FieldSpacer()
            CopyableField("Card holder", c.holderName, onCopied = ::copiedFeedback)
            FieldSpacer()
            SecretField(
                "Card number", formatPan(c.number), maskPan(c.number),
                onCopied = ::copiedFeedback,
            )
            FieldSpacer()
            CopyableField(
                "Expiry",
                "%02d/%02d".format(c.expiryMonth, c.expiryYear % 100),
                onCopied = ::copiedFeedback,
            )
            FieldSpacer()
            SecretField("CVV", c.cvv, "•••", onCopied = ::copiedFeedback)
            if (c.pin.isNotEmpty()) {
                FieldSpacer()
                SecretField("PIN", c.pin, "••••", onCopied = ::copiedFeedback)
            }
            if (c.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", c.notes, onCopied = ::copiedFeedback)
            }
            FieldSpacer()
            AttachmentSection(ownerType = "CARD", ownerId = cardId)
            FieldSpacer()
            // Expiry warning, computed locally from the stored expiry.
            val nowTotal = LocalDate.now().let { it.year * 12 + it.monthValue }
            val expiryTotal = c.expiryYear * 12 + c.expiryMonth
            if (expiryTotal < nowTotal) {
                Text(
                    "This card has expired.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error,
                )
                FieldSpacer()
            } else if (expiryTotal - nowTotal <= 3) {
                Text(
                    "Expires soon — check for a replacement card.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error,
                )
                FieldSpacer()
            }
            DetailTimestamps(createdAt = c.createdAt, updatedAt = c.updatedAt)
        }
    }
}

private data class CardFormSnapshot(
    val label: String,
    val holderName: String,
    val number: String,
    val expiry: String,
    val cvv: String,
    val pin: String,
    val notes: String,
)

/** "MM/YY" from digits typed so far, inserting the "/" after the month. */
private fun formatExpiryInput(raw: String): String {
    val d = raw.filter(Char::isDigit).take(4)
    return if (d.length <= 2) d else d.take(2) + "/" + d.drop(2)
}

/**
 * Unified Add Card screen: manual entry plus two pills at the top —
 * Scan Card (OCR) and Tap Card (NFC) — which autofill number, expiry and
 * holder into the form below. A scan/NFC tap lands straight on this
 * prefilled form (MainActivity routes the result here). Only number +
 * expiry are required; the label is auto-generated when left blank.
 */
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
    var number by remember { mutableStateOf("") } // digits only
    var expiry by remember { mutableStateOf("") } // "MM/YY"
    var cvv by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf(cardId == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var initial by remember {
        mutableStateOf<CardFormSnapshot?>(if (cardId == null) CardFormSnapshot("", "", "", "", "", "", "") else null)
    }

    fun currentSnapshot() = CardFormSnapshot(label, holderName, number, expiry, cvv, pin, notes)
    val dirty = initial?.let { it != currentSnapshot() } ?: false

    // Apply a fresh scan/NFC result into the form, then clear it.
    LaunchedEffect(scanResult) {
        scanResult?.let { r ->
            if (number.isEmpty()) number = r.pan.filter(Char::isDigit)
            if (expiry.isEmpty() && r.expiryMonth != null && r.expiryYear != null) {
                expiry = "%02d/%02d".format(r.expiryMonth, r.expiryYear % 100)
            }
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
                expiry = "%02d/%02d".format(c.expiryMonth, c.expiryYear % 100)
                cvv = c.cvv
                pin = c.pin
                notes = c.notes
                createdAt = c.createdAt
                initial = currentSnapshot()
            }
            loaded = true
        }
    }

    if (!loaded) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Loading…")
        }
        return
    }

    val network = detectNetwork(number)
    val digits = number.filter(Char::isDigit)
    val numberStateText = when {
        digits.isEmpty() -> null
        digits.length < 13 -> "Enter the full number (${digits.length}/13+ digits)"
        !luhnValid(digits) -> "This number fails the Luhn check — check the digits"
        else -> "${network.displayName} · valid number"
    }
    val cvvLength = if (network == CardNetwork.AMEX) 4 else 3

    EditFormScaffold(
        title = if (cardId == null) "Add card" else "Edit card",
        dirty = dirty,
        onBackRequest = onBack,
        onSave = {
            val month = expiry.filter(Char::isDigit).take(2).toIntOrNull()
            val yy = expiry.filter(Char::isDigit).drop(2).take(2).toIntOrNull()
            error = when {
                digits.length !in 13..19 -> "Enter the full card number (13–19 digits)"
                !luhnValid(digits) -> "Card number fails the Luhn check"
                month == null || month !in 1..12 -> "Enter expiry as MM/YY"
                yy == null -> "Enter expiry as MM/YY"
                cvv.isNotEmpty() && cvv.length != cvvLength ->
                    "CVV is $cvvLength digits for ${network.displayName}"
                else -> null
            }
            if (error == null) {
                scope.launch {
                    // Auto-label when blank, e.g. "Visa ••1008".
                    val finalLabel = label.trim().ifEmpty {
                        "${network.displayName} ••${digits.takeLast(4)}"
                    }
                    val entry = CardEntry(
                        id = cardId ?: 0,
                        label = finalLabel,
                        holderName = holderName.trim(),
                        number = digits,
                        expiryMonth = month!!,
                        expiryYear = 2000 + yy!!,
                        cvv = cvv,
                        pin = pin,
                        notes = notes.trim(),
                        // Keep the original creation date on edit, so the
                        // detail screen's "Added" date stays honest.
                        createdAt = if (cardId == null) System.currentTimeMillis() else createdAt,
                        updatedAt = System.currentTimeMillis(),
                    )
                    if (cardId == null) dao.insertCard(entry) else dao.updateCard(entry)
                    onDone()
                }
            }
        },
        saveLabel = "Save card",
    ) {
        if (cardId == null) {
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onScanClick,
                    modifier = Modifier.weight(1f),
                ) { Text("Scan card (OCR)") }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onNfcClick,
                    modifier = Modifier.weight(1f),
                ) { Text("Tap card (NFC)") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Tip: tap the card on the phone (NFC) and the number and expiry fill in automatically — nothing is sent anywhere.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FieldSpacer()
        }
        VaultTextField(
            "Label (optional — auto-filled from the card)",
            label, { label = it },
        )
        FieldSpacer()
        VaultTextField("Card holder name", holderName, { holderName = it })
        FieldSpacer()
        VaultTextField(
            "Card number", formatCardNumber(number),
            { number = it.filter(Char::isDigit).take(19) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = digits.isNotEmpty() && digits.length >= 13 && !luhnValid(digits),
            supportingText = numberStateText?.let { { Text(it) } },
        )
        FieldSpacer()
        VaultTextField(
            "Expiry (MM/YY)", expiry,
            { expiry = formatExpiryInput(it) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        FieldSpacer()
        VaultSecretField(
            "CVV (optional${if (network == CardNetwork.AMEX) " — 4 digits for Amex" else ""})",
            cvv, { cvv = it.filter(Char::isDigit).take(4) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        FieldSpacer()
        VaultSecretField(
            "PIN (optional)", pin,
            { pin = it.filter(Char::isDigit).take(12) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        FieldSpacer()
        VaultTextField("Notes (optional)", notes, { notes = it }, singleLine = false)
        FieldSpacer()
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            FieldSpacer()
        }
    }
}
