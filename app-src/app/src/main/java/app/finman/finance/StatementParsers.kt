package app.finman.finance

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Best-effort on-device statement parsers. Indian statement layouts vary
 * widely, so these are explicitly BETA: the import screen always shows what
 * was parsed before anything is saved, and a bad import can be deleted.
 *
 * Phase 1: CREDIT_CARD statements (HDFC / ICICI / SBI Card / Axis + generic).
 * Phase 2: BANK (savings/current) statements — see STATEMENT_PLAN.md.
 *
 * Sign convention: negative = money out (spends), positive = money in
 * (payments, refunds — usually marked "Cr" on card statements).
 */
enum class StatementKind { CREDIT_CARD, BANK }

data class ParsedTxn(
    val dateMillis: Long,
    val description: String,
    val amountPaise: Long, // signed: negative = money out
)

interface StatementParser {
    val bankName: String
    val kind: StatementKind
    fun detect(text: String): Boolean
    fun parse(text: String): List<ParsedTxn>
}

private val DATE_LEAD = Regex("""^(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{2,4}|\d{4}-\d{2}-\d{2})\s+(.*)$""")
private val AMOUNT_TOKEN = Regex("""\d[\d,]*\.\d{2}""")
private val CR_MARKER = Regex("""\bcr\b""", RegexOption.IGNORE_CASE)

/** Summary lines that look like transactions but aren't. */
private val CC_BLOCKLIST = listOf(
    "total amount due", "minimum amount due", "payment due date",
    "statement date", "credit limit", "available credit", "available cash",
    "reward points", "closing balance", "opening balance",
)

private val DATE_FORMATS = listOf(
    DateTimeFormatter.ofPattern("d/M/yy"),
    DateTimeFormatter.ofPattern("d/M/yyyy"),
    DateTimeFormatter.ofPattern("d-M-yy"),
    DateTimeFormatter.ofPattern("d-M-yyyy"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd"),
    DateTimeFormatter.ofPattern("d MMM yy", java.util.Locale.ENGLISH),
    DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH),
    DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH),
)

private fun parseDate(raw: String): LocalDate? {
    val cleaned = raw.trim().replace(Regex("""\s+"""), " ")
    for (f in DATE_FORMATS) {
        try {
            var d = LocalDate.parse(cleaned, f)
            // Two-digit years: assume 2000s for sane statement dates.
            if (d.year < 100) d = d.withYear(2000 + d.year)
            if (d.year in 1990..2100) return d
        } catch (_: Exception) { }
    }
    return null
}

private fun parseAmount(raw: String): BigDecimal? =
    try {
        BigDecimal(raw.replace(",", ""))
    } catch (_: Exception) {
        null
    }

/**
 * Credit-card engine. Card statements print transaction tables whose rows are
 * frequently split across several PDF text lines (date on one line, merchant
 * on the next). So: a date-led line starts a record and following non-date
 * lines are joined to it until the next date-led line. The last amount token
 * on the joined record is the transaction amount.
 */
private fun parseCcLines(lines: List<String>): List<ParsedTxn> {
    val zone = ZoneId.systemDefault()
    val records = mutableListOf<String>()
    val cur = StringBuilder()
    for (rawLine in lines) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        if (DATE_LEAD.matchEntire(line) != null) {
            if (cur.isNotEmpty()) records += cur.toString()
            cur.clear()
            cur.append(line)
        } else if (cur.isNotEmpty()) {
            cur.append(' ').append(line)
        }
    }
    if (cur.isNotEmpty()) records += cur.toString()

    val out = mutableListOf<ParsedTxn>()
    for (rec in records) {
        val m = DATE_LEAD.matchEntire(rec) ?: continue
        val date = parseDate(m.groupValues[1]) ?: continue
        val rest = m.groupValues[2]
        val lower = rest.lowercase()
        if (CC_BLOCKLIST.any { it in lower }) continue
        val amounts = AMOUNT_TOKEN.findAll(rest).mapNotNull { parseAmount(it.value) }.toList()
        if (amounts.isEmpty()) continue
        val amount = amounts.last()
        val signed = if (CR_MARKER.containsMatchIn(rest)) amount else amount.negate()
        val description = AMOUNT_TOKEN.replace(rest, " ").replace(Regex("""\s+"""), " ").trim()
            .take(120)
        if (description.isEmpty()) continue
        val millis = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val paise = signed.multiply(BigDecimal(100)).longValueExact()
        if (paise != 0L) out += ParsedTxn(millis, description, paise)
    }
    return out
}

/**
 * Bank-statement engine (phase 2). Savings statements usually print a running
 * balance column; the sign is inferred from the balance delta with a Cr-marker
 * fallback.
 */
private fun parseBankLines(lines: List<String>): List<ParsedTxn> {
    val zone = ZoneId.systemDefault()
    val out = mutableListOf<ParsedTxn>()
    var prevBalance: BigDecimal? = null
    for (rawLine in lines) {
        val line = rawLine.trim()
        val m = DATE_LEAD.matchEntire(line) ?: continue
        val date = parseDate(m.groupValues[1]) ?: continue
        val rest = m.groupValues[2]
        val amounts = AMOUNT_TOKEN.findAll(rest).mapNotNull { parseAmount(it.value) }.toList()
        if (amounts.isEmpty()) continue
        val (amount, balance) = when {
            amounts.size >= 2 -> amounts[amounts.size - 2] to amounts.last()
            else -> amounts[0] to null
        }
        val signed = if (balance != null && prevBalance != null) {
            val delta = balance.subtract(prevBalance)
            when {
                delta.compareTo(amount) == 0 -> amount
                delta.compareTo(amount.negate()) == 0 -> amount.negate()
                else -> if (CR_MARKER.containsMatchIn(rest)) amount else amount.negate()
            }
        } else {
            if (CR_MARKER.containsMatchIn(rest)) amount else amount.negate()
        }
        if (balance != null) prevBalance = balance
        val millis = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val paise = signed.multiply(BigDecimal(100)).longValueExact()
        if (paise != 0L) {
            val description = AMOUNT_TOKEN.replace(rest, " ").replace(Regex("""\s+"""), " ")
                .trim().take(120)
            out += ParsedTxn(millis, description, paise)
        }
    }
    return out
}

// ---------- Credit-card parsers (phase 1) ----------

class HdfcCcParser : StatementParser {
    override val bankName = "HDFC Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("HDFC", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

class IciciCcParser : StatementParser {
    override val bankName = "ICICI Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("ICICI", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

class SbiCardParser : StatementParser {
    override val bankName = "SBI Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("SBI Card", ignoreCase = true) ||
            text.contains("SBICARD", ignoreCase = true)
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

class AxisCcParser : StatementParser {
    override val bankName = "Axis Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("AXIS", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

/** Last resort for credit-card statements: any date-led rows with amounts. */
class GenericCcParser : StatementParser {
    override val bankName = "Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean = true
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

val CC_PARSERS: List<StatementParser> =
    listOf(HdfcCcParser(), IciciCcParser(), SbiCardParser(), AxisCcParser(), GenericCcParser())

fun detectCcParser(text: String): StatementParser =
    CC_PARSERS.first { it.detect(text) }

/** Hash for dedupe: date + abs amount + normalized description. */
fun txnHash(dateMillis: Long, amountPaise: Long, description: String): String {
    val norm = description.lowercase().replace(Regex("""[^a-z0-9]"""), "")
    return "$dateMillis|${kotlin.math.abs(amountPaise)}|$norm".hashCode().toString(16)
}
