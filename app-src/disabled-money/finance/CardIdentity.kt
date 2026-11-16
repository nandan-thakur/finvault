package app.finman.finance

import app.finman.data.StatementCard

/**
 * Card identity: which physical card a statement belongs to.
 *
 * Identity = bank + last digits, auto-detected from the statement filename
 * (`5522XXXXXXXXXX81_02-10-2026_695.pdf` → `81`) or from masked numbers in the
 * PDF text (`440006******1517` → `1517`, `XXXX XXXX XXXX XX70` → `70`).
 * Null when nothing detectable — the card is then matched by bank alone (when
 * unambiguous) or the user is asked.
 */

/** Trailing digits of a masked card token, e.g. `X+(\d{2,4})`. */
private val maskedTail = Regex("""[Xx*]+(\d{2,4})""")

/** Last digits of the card this statement is for, or null if not detectable. */
fun extractCardLastDigits(fileName: String, text: String?): String? {
    // Filenames first: they name the card deliberately
    // (5522XXXXXXXXXX81_... / 4315XXXXXXXX8000_... / Credit Card Statement.pdf).
    maskedTail.findAll(fileName).lastOrNull()?.let { return it.groupValues[1] }
    // Then masked numbers printed inside the statement.
    text?.let { t ->
        maskedTail.findAll(t).lastOrNull()?.let { return it.groupValues[1] }
    }
    return null
}

/** Trailing run of a masked bank account number, e.g. `xxxx51670795`. */
private val maskedAcctTail = Regex("""[Xx*]+(\d{4,})""")

/**
 * Last 4 digits of the bank account this statement is for, or null if not
 * detectable. Account numbers are longer than card PANs, so this looks for
 * 4+ digit tails (the card extractor's 2–4 digit window would clip them).
 */
fun extractAccountLastDigits(fileName: String, text: String?): String? {
    // Filenames first (Email_Bank_Statement_xxxx51670795.pdf → 7995).
    maskedAcctTail.findAll(fileName).lastOrNull()?.let { return it.groupValues[1].takeLast(4) }
    text?.let { t ->
        maskedAcctTail.findAll(t).lastOrNull()?.let { return it.groupValues[1].takeLast(4) }
    }
    return null
}

/**
 * Match a statement to a tracked card. In order:
 * 1. bank + last digits (exact card),
 * 2. the bank's identity-less card (migrated or manually added without digits),
 * 3. bank alone, when the user tracks exactly one card for that bank,
 * 4. null → ask the user (new card, or ambiguous).
 */
fun matchCard(cards: List<StatementCard>, bankId: String, last4: String?): StatementCard? {
    val ofBank = cards.filter { it.bankId == bankId }
    if (last4 != null) {
        ofBank.firstOrNull { it.last4 == last4 }?.let { return it }
    } else {
        ofBank.firstOrNull { it.last4 == null }?.let { return it }
    }
    if (ofBank.size == 1) return ofBank.first()
    return null
}

/** Short identity label, e.g. `··81` or `··1517`. Empty when unknown. */
fun cardIdentityLabel(card: StatementCard): String =
    card.last4?.let { "··$it" } ?: ""

/**
 * Display label for a card: bank + identity + nickname, e.g.
 * `HDFC ··81 · Regalia`. Falls back gracefully when pieces are missing.
 */
fun cardDisplayLabel(card: StatementCard, bankDisplayName: String?): String {
    val bank = bankDisplayName ?: card.bankName
    val identity = cardIdentityLabel(card)
    val nick = card.nickname?.takeIf { it.isNotBlank() }
    return buildString {
        append(bank)
        if (identity.isNotEmpty()) append(" ").append(identity)
        if (nick != null) append(" · ").append(nick)
    }
}
