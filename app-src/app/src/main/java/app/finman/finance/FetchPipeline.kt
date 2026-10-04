package app.finman.finance

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import app.finman.data.FetchAttention
import app.finman.data.FinanceDao
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * Gmail statement fetch pipeline (manual, foreground).
 *
 * For each configured sender: search the selected email-received range,
 * download PDF attachments, then run each through the shared import pipeline
 * (unlock with saved card passwords → parse → match/create card → save).
 * Anything that can't be imported unattended lands in the "needs attention"
 * queue (PDF kept in the app-private fetch dir) instead of failing silently.
 */
data class FetchProgress(
    val banksTotal: Int,
    val banksDone: Int,
    val currentLabel: String,
    val imported: Int,
    val alreadyHad: Int,
    val attention: Int,
)

data class FetchResult(
    val imported: Int,
    val alreadyHad: Int,
    val attention: Int,
    val newCards: Int,
    val errors: List<String>,
)

fun fetchDir(context: Context): File = File(context.filesDir, "fetch").apply { mkdirs() }

/** Attachments banks bundle with statements that are never statements
 * themselves (HSBC's "Most Important Terms & Conditions", etc.). Skipped
 * quietly instead of landing in the attention queue. */
private fun isNonStatementAttachment(filename: String): Boolean {
    val lower = filename.lowercase()
    return "terms" in lower || "condition" in lower || "mitc" in lower
}

suspend fun fetchStatements(
    context: Context,
    dao: FinanceDao,
    account: GoogleSignInAccount,
    from: LocalDate,
    to: LocalDate,
    onProgress: (FetchProgress) -> Unit,
): FetchResult {
    val senders = dao.getSenders().filter { it.sender.isNotBlank() }
    if (senders.isEmpty()) {
        return FetchResult(0, 0, 0, 0, listOf("No sender addresses configured — add them in Settings → Statements → Gmail."))
    }
    var imported = 0
    var alreadyHad = 0
    var attention = 0
    var newCards = 0
    val errors = mutableListOf<String>()
    var banksDone = 0

    fun progress(currentLabel: String) = onProgress(
        FetchProgress(senders.size, banksDone, currentLabel, imported, alreadyHad, attention),
    )

    for (sender in senders) {
        val spec = ALL_BANK_SPECS.find { it.id == sender.bankId }
        if (spec == null) {
            banksDone++
            continue
        }
        val kind = kindOfBankId(sender.bankId)
        progress(spec.displayName)
        val messages = try {
            GmailFetch.search(context, account, sender.sender, from, to)
        } catch (e: Exception) {
            errors += "${spec.displayName}: ${e.message ?: "search failed"}"
            banksDone++
            continue
        }
        for (msg in messages) {
            val attachments = try {
                GmailFetch.pdfAttachments(context, account, msg)
            } catch (e: Exception) {
                errors += "${spec.displayName}: couldn't list attachments (${e.message})"
                continue
            }
            for (att in attachments) {
                if (isNonStatementAttachment(att.filename)) continue
                progress("${spec.displayName} · ${att.filename.take(28)}")
                val storedName = "${UUID.randomUUID()}.pdf"
                val file = File(fetchDir(context), storedName)
                try {
                    file.writeBytes(GmailFetch.download(context, account, att))
                } catch (e: Exception) {
                    errors += "${att.filename}: download failed (${e.message})"
                    continue
                }
                when (
                    val outcome = try {
                        prepareStatementImport(
                            dao, context, att.filename, sender.bankId, spec.displayName,
                            typedPassword = null, savePassword = true, kind = kind,
                        ) { file.inputStream() }
                    } catch (e: Exception) {
                        PrepareOutcome.Failed(e.message ?: "unexpected error")
                    }
                ) {
                    is PrepareOutcome.Ok -> {
                        val p = outcome.prepared
                        // Learn the card's product name from the email subject.
                        if (p.card != null && p.card.nickname.isNullOrBlank()) {
                            GmailFetch.nicknameFromSubject(sender.bankId, att.subject)?.let { nick ->
                                dao.updateCard(p.card.copy(nickname = nick))
                            }
                        }
                        if (p.needsPerson) newCards++
                        val allDupes = p.txns.isNotEmpty() &&
                            p.txns.all { dao.hashExists(txnHash(it.dateMillis, it.amountPaise, it.description)) > 0 }
                        // Zero-spend months import as empty statements; don't
                        // re-insert them on re-fetch.
                        val alreadyImported = if (p.txns.isEmpty()) {
                            dao.statementExists(p.bankName, att.filename) > 0
                        } else allDupes
                        if (alreadyImported) {
                            alreadyHad++
                            file.delete()
                        } else {
                            commitPreparedImport(
                                dao, p.bankName, att.filename, p.txns, p.period, p.card?.id,
                            )
                            imported++
                        }
                    }
                    is PrepareOutcome.Locked -> {
                        dao.insertAttention(
                            FetchAttention(
                                bankId = sender.bankId,
                                bankName = spec.displayName,
                                fileName = att.filename,
                                storedName = storedName,
                                subject = att.subject,
                                // "unlock_nosaved": first fetch, nothing to try yet.
                                reason = if (outcome.triedSaved) "unlock" else "unlock_nosaved",
                                receivedAt = System.currentTimeMillis(),
                            ),
                        )
                        attention++
                    }
                    is PrepareOutcome.Failed -> {
                        dao.insertAttention(
                            FetchAttention(
                                bankId = sender.bankId,
                                bankName = spec.displayName,
                                fileName = att.filename,
                                storedName = storedName,
                                subject = att.subject,
                                reason = "parse",
                                receivedAt = System.currentTimeMillis(),
                            ),
                        )
                        attention++
                    }
                }
            }
        }
        banksDone++
    }
    progress("Done")
    return FetchResult(imported, alreadyHad, attention, newCards, errors)
}

/** Delete a queue item and its stored PDF. */
suspend fun dismissAttention(context: Context, dao: FinanceDao, item: FetchAttention) {
    File(fetchDir(context), item.storedName).delete()
    dao.deleteAttention(item.id)
}
