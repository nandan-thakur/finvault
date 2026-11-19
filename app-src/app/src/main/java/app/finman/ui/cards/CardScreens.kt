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
            CardDetailContent(
                card = c,
                onCopied = ::copiedFeedback,
                attachments = { AttachmentSection(ownerType = "CARD", ownerId = c.id) },
            )
        }
    }
}

/**
 * Stateless production layout of the card detail body: the card visual,
 * the single SecretField/CopyableField copy pattern, expiry warning and
 * timestamps. [attachments] is a slot because AttachmentSection reads the
 * database; the screen passes the real section, JVM screenshot tests pass
 * null (the document row pattern is covered by the documents shots).
 */
@Composable
internal fun CardDetailContent(
    card: CardEntry,
    onCopied: (String) -> Unit,
    attachments: (@Composable () -> Unit)? = null,
) {
        // Card visual: network + masked number, with big copy buttons
        // (checkout is the common use — one tap, no hunting).
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = detectNetwork(card.number).displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "Exp %02d/%02d".format(card.expiryMonth, card.expiryYear % 100),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = formatPan(card.number),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = card.holderName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FieldSpacer()
        // One copy pattern only (approved redesign): the per-field copy
        // icons on the rows below. The duplicate Copy number/expiry/CVV
        // button row is gone; SecretField keeps its reveal-before-copy
        // guard exactly as before.
        CopyableField("Card holder", card.holderName, onCopied = onCopied)
        FieldSpacer()
        SecretField(
            "Card number", formatPan(card.number), maskPan(card.number),
            onCopied = onCopied,
        )
        FieldSpacer()
        CopyableField(
            "Expiry",
            "%02d/%02d".format(card.expiryMonth, card.expiryYear % 100),
            onCopied = onCopied,
        )
        FieldSpacer()
        SecretField("CVV", card.cvv, "•••", onCopied = onCopied)
        if (card.pin.isNotEmpty()) {
            FieldSpacer()
            SecretField("PIN", card.pin, "••••", onCopied = onCopied)
        }
        if (card.notes.isNotEmpty()) {
            FieldSpacer()
            CopyableField("Notes", card.notes, onCopied = onCopied)
        }
        if (attachments != null) {
            FieldSpacer()
            attachments()
        }
        FieldSpacer()
        // Expiry warning, computed locally from the stored expiry.
        val nowTotal = LocalDate.now().let { it.year * 12 + it.monthValue }
        val expiryTotal = card.expiryYear * 12 + card.expiryMonth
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
        DetailTimestamps(createdAt = card.createdAt, updatedAt = card.updatedAt)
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

    val numberState = cardNumberState(number)
    val network = numberState.network
    val digits = numberState.digits
    val cvvLength = numberState.cvvLength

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
        CardFormContent(
            isNew = cardId == null,
            onScanClick = onScanClick,
            onNfcClick = onNfcClick,
            label = label, onLabelChange = { label = it },
            holderName = holderName, onHolderNameChange = { holderName = it },
            number = number, onNumberChange = { number = it.filter(Char::isDigit).take(19) },
            expiry = expiry, onExpiryChange = { expiry = formatExpiryInput(it) },
            cvv = cvv, onCvvChange = { cvv = it.filter(Char::isDigit).take(4) },
            pin = pin, onPinChange = { pin = it.filter(Char::isDigit).take(12) },
            notes = notes, onNotesChange = { notes = it },
            error = error,
        )
    }
}

/** Display-only derivation for the card-number field, shared by the edit
 * screen's save validation and [CardFormContent]. */
internal class CardNumberState(
    val digits: String,
    val network: CardNetwork,
    val stateText: String?,
    val cvvLength: Int,
)

internal fun cardNumberState(number: String): CardNumberState {
    val network = detectNetwork(number)
    val digits = number.filter(Char::isDigit)
    val stateText = when {
        digits.isEmpty() -> null
        digits.length < 13 -> "Enter the full number (${digits.length}/13+ digits)"
        !luhnValid(digits) -> "This number fails the Luhn check — check the digits"
        else -> "${network.displayName} · valid number"
    }
    return CardNumberState(digits, network, stateText, if (network == CardNetwork.AMEX) 4 else 3)
}

/**
 * Stateless production layout of the Add/Edit card form fields: Scan/Tap
 * pills (new cards only), all seven fields and the error line. Save
 * validation stays in [CardEditScreen]; JVM screenshot tests render this
 * exact code path with synthetic values.
 */
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.CardFormContent(
    isNew: Boolean,
    onScanClick: () -> Unit,
    onNfcClick: () -> Unit,
    label: String, onLabelChange: (String) -> Unit,
    holderName: String, onHolderNameChange: (String) -> Unit,
    number: String, onNumberChange: (String) -> Unit,
    expiry: String, onExpiryChange: (String) -> Unit,
    cvv: String, onCvvChange: (String) -> Unit,
    pin: String, onPinChange: (String) -> Unit,
    notes: String, onNotesChange: (String) -> Unit,
    error: String?,
) {
    val numberState = cardNumberState(number)
    if (isNew) {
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
        label, onLabelChange,
    )
    FieldSpacer()
    VaultTextField("Card holder name", holderName, onHolderNameChange)
    FieldSpacer()
    VaultTextField(
        "Card number", formatCardNumber(number),
        onNumberChange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = numberState.digits.isNotEmpty() && numberState.digits.length >= 13 && !luhnValid(numberState.digits),
        supportingText = numberState.stateText?.let { { Text(it) } },
    )
    FieldSpacer()
    VaultTextField(
        "Expiry (MM/YY)", expiry,
        onExpiryChange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    FieldSpacer()
    VaultSecretField(
        "CVV (optional${if (numberState.network == CardNetwork.AMEX) " — 4 digits for Amex" else ""})",
        cvv, onCvvChange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
    FieldSpacer()
    VaultSecretField(
        "PIN (optional)", pin,
        onPinChange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
    FieldSpacer()
    VaultTextField("Notes (optional)", notes, onNotesChange, singleLine = false)
    FieldSpacer()
    error?.let {
        Text(it, color = MaterialTheme.colorScheme.error)
        FieldSpacer()
    }
}
