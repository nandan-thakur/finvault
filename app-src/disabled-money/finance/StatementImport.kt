package app.finman.finance

import android.content.Context
import app.finman.data.FinanceDao
import app.finman.data.ImportedStatement
import app.finman.data.StatementCard
import app.finman.data.Txn
import java.io.InputStream

/**
 * Shared statement-import pipeline, used by both manual import (shows a
 * preview first) and the Gmail fetcher (imports unattended).
 *
 * Steps: unlock (typed → saved card passwords, MRU → none) → parse →
 * resolve the card (match by bank + last digits, else create) → ready to
 * commit. Nothing is written until the caller commits.
 */
data class PreparedImport(
    val bankName: String,
    val txns: List<ParsedTxn>,
    val period: Pair<Long, Long>?,
    val card: StatementCard?,
    val cardLabel: String,
    /** True when the card was just created and still needs a person assigned. */
    val needsPerson: Boolean,
)

sealed interface PrepareOutcome {
    data class Ok(val prepared: PreparedImport) : PrepareOutcome
    data class Locked(val triedSaved: Boolean) : PrepareOutcome
    data class Failed(val message: String) : PrepareOutcome
}

suspend fun prepareStatementImport(
    dao: FinanceDao,
    context: Context,
    fileName: String,
    bankId: String?,
    bankDisplayName: String?,
    typedPassword: String?,
    savePassword: Boolean,
    kind: StatementKind = StatementKind.CREDIT_CARD,
    openStream: () -> InputStream?,
): PrepareOutcome {
    // This bank's tracked cards, most-recently-used first.
    val cards = bankId?.let { dao.cardsForBank(it) } ?: emptyList()
    // Candidate passwords: just-typed first, then each saved card password
    // (MRU), then no password (for unlocked PDFs).
    val typed = typedPassword?.takeIf { it.isNotBlank() }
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
            text = openStream()?.use { input ->
                PdfTextExtractor.extract(context, input, cand)
            } ?: return PrepareOutcome.Failed("Could not read the PDF.")
            used = cand
            break
        } catch (_: PdfLockedException) {
            // locked and this candidate was null — try next
        } catch (_: PdfWrongPasswordException) {
            // wrong candidate — try next
        } catch (e: Exception) {
            return PrepareOutcome.Failed(e.message ?: "Couldn't read the PDF.")
        }
    }
    if (text == null) return PrepareOutcome.Locked(triedSaved = saved.isNotEmpty() && typed == null)
    if (text.isBlank()) return PrepareOutcome.Failed("No text found in this PDF (scanned image?).")

    val (detectedName, txns, period) = try {
        if (kind == StatementKind.BANK) parseBankStatement(text) else parseCcStatement(text)
    } catch (e: Exception) {
        return PrepareOutcome.Failed(e.message ?: "Couldn't parse this statement.")
    }
    // Prefer the detected bank; fall back to the user's pick when detection
    // only yields the generic label.
    val genericLabel = if (kind == StatementKind.BANK) "Bank Account" else "Credit Card"
    val bankName = if (detectedName == genericLabel) bankDisplayName ?: detectedName else detectedName
    // Bank accounts: no bank-specific parser is verified against a real
    // statement yet, so the generic fallback never counts as support. Manual
    // import shows an honest error; the Gmail fetcher parks the file in the
    // attention queue, where "Retry import" picks it up once the real parser
    // lands. (The import picker already disables these banks up front.)
    if (kind == StatementKind.BANK && detectedName == genericLabel) {
        return PrepareOutcome.Failed(
            "This bank's statement layout isn't supported yet — " +
                "parsers are built bank-by-bank against real samples.",
        )
    }
    // Zero-spend months are valid: import them as empty statements so they
    // don't nag the fetch queue forever. Only the generic fallback (bank not
    // detected at all) is still a failure.
    if (txns.isEmpty() && detectedName == genericLabel) {
        return PrepareOutcome.Failed("No transactions recognized. This layout isn't supported yet.")
    }

    // Resolve the card: match by bank + auto-detected last digits, else create
    // a new one (person assigned later via the "whose card" prompt / manager).
    // Done after a successful parse so failures leave no orphan cards.
    // Bank accounts match on the account's last 4 digits instead of a card's.
    val now = System.currentTimeMillis()
    val last4 = if (kind == StatementKind.BANK) extractAccountLastDigits(fileName, text)
    else extractCardLastDigits(fileName, text)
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
                    bankName = bankDisplayName ?: bankId,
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
    return PrepareOutcome.Ok(
        PreparedImport(
            bankName = bankName,
            txns = txns,
            period = period,
            card = card,
            cardLabel = card?.let { cardDisplayLabel(it, bankDisplayName) } ?: "",
            needsPerson = card != null && card.personId == null,
        ),
    )
}

/**
 * Write a prepared import: statement row + deduped transactions.
 * Returns the number of duplicate transactions skipped.
 */
suspend fun commitPreparedImport(
    dao: FinanceDao,
    bankName: String,
    fileName: String,
    txns: List<ParsedTxn>,
    period: Pair<Long, Long>?,
    cardId: Long?,
): Int {
    val statementId = dao.insertStatement(
        ImportedStatement(
            bankName = bankName,
            fileName = fileName,
            importedAt = System.currentTimeMillis(),
            txnCount = txns.size.toLong(),
            periodStart = period?.first,
            periodEnd = period?.second,
            cardId = cardId,
        ),
    )
    var skipped = 0
    val rows = txns.mapNotNull { t ->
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
                bankName = bankName,
            )
        }
    }
    dao.insertTxns(rows)
    return skipped
}
