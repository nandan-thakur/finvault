package app.finman.finance

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Best-effort on-device statement parsers. Indian bank statement layouts vary
 * widely, so these are explicitly BETA: the import screen always shows what
 * was parsed before anything is saved, and a bad import can be deleted.
 *
 * Sign detection strategy:
 * - Card statements mark Dr/Cr explicitly → use the marker.
 * - Savings statements usually print a running balance column. The sign is
 *   inferred from the balance delta (balance_after - balance_before):
 *   +amount = credit, -amount = debit. Falls back to the Cr marker.
 */
data class ParsedTxn(
    val dateMillis: Long,
    val description: String,
    val amountPaise: Long, // signed: negative = money out
)

interface StatementParser {
    val bankName: String
    fun detect(text: String): Boolean
    fun parse(text: String): List<ParsedTxn>
}

private val DATE_LEAD = Regex("""^(\d{1,2}[/-]\d{1,2}[/-]\d{2,4})\s+(.*)$""")
private val AMOUNT_TOKEN = Regex("""\d[\d,]*\.\d{2}""")
private val CR_MARKER = Regex("""\bcr\b""", RegexOption.IGNORE_CASE)

private val DATE_FORMATS = listOf(
    DateTimeFormatter.ofPattern("d/M/yy"),
    DateTimeFormatter.ofPattern("d/M/yyyy"),
    DateTimeFormatter.ofPattern("d-M-yy"),
    DateTimeFormatter.ofPattern("d-M-yyyy"),
    DateTimeFormatter.ofPattern("d MMM yy", java.util.Locale.ENGLISH),
    DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH),
)

private fun parseDate(raw: String): LocalDate? {
    val cleaned = raw.trim()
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

private data class LineParts(
    val date: LocalDate,
    val description: String,
    val amounts: List<BigDecimal>,
    val raw: String,
)

private fun splitLine(line: String): LineParts? {
    val m = DATE_LEAD.matchEntire(line.trim()) ?: return null
    val date = parseDate(m.groupValues[1]) ?: return null
    val rest = m.groupValues[2]
    val amounts = AMOUNT_TOKEN.findAll(rest).mapNotNull { parseAmount(it.value) }.toList()
    if (amounts.isEmpty()) return null
    val description = AMOUNT_TOKEN.replace(rest, " ").replace(Regex("""\s+"""), " ").trim()
    return LineParts(date, description, amounts, rest)
}

private fun signedByMarker(parts: LineParts, amount: BigDecimal): BigDecimal =
    if (CR_MARKER.containsMatchIn(parts.raw)) amount else amount.negate()

/** Shared engine: balance-delta sign inference with marker fallback. */
private fun parseLines(lines: List<String>): List<ParsedTxn> {
    val zone = ZoneId.systemDefault()
    val out = mutableListOf<ParsedTxn>()
    var prevBalance: BigDecimal? = null
    for (line in lines) {
        val parts = splitLine(line) ?: continue
        val amounts = parts.amounts
        val (amount, balance) = when {
            amounts.size >= 2 -> amounts[amounts.size - 2] to amounts.last()
            else -> amounts[0] to null
        }
        val signed = if (balance != null && prevBalance != null) {
            val delta = balance.subtract(prevBalance)
            when {
                delta.compareTo(amount) == 0 -> amount
                delta.compareTo(amount.negate()) == 0 -> amount.negate()
                else -> signedByMarker(parts, amount)
            }
        } else {
            signedByMarker(parts, amount)
        }
        if (balance != null) prevBalance = balance
        val millis = parts.date.atStartOfDay(zone).toInstant().toEpochMilli()
        val paise = signed.multiply(BigDecimal(100)).longValueExact()
        if (paise != 0L) {
            out += ParsedTxn(millis, parts.description.take(120), paise)
        }
    }
    return out
}

class HdfcParser : StatementParser {
    override val bankName = "HDFC"
    override fun detect(text: String): Boolean =
        text.contains("HDFC BANK", ignoreCase = true) || text.contains("HDFC", ignoreCase = true)

    override fun parse(text: String): List<ParsedTxn> = parseLines(text.lines())
}

class IciciParser : StatementParser {
    override val bankName = "ICICI"
    override fun detect(text: String): Boolean =
        text.contains("ICICI BANK", ignoreCase = true)

    override fun parse(text: String): List<ParsedTxn> = parseLines(text.lines())
}

class SbiParser : StatementParser {
    override val bankName = "SBI"
    override fun detect(text: String): Boolean =
        text.contains("STATE BANK OF INDIA", ignoreCase = true)

    override fun parse(text: String): List<ParsedTxn> = parseLines(text.lines())
}

class AxisParser : StatementParser {
    override val bankName = "Axis"
    override fun detect(text: String): Boolean =
        text.contains("AXIS BANK", ignoreCase = true)

    override fun parse(text: String): List<ParsedTxn> = parseLines(text.lines())
}

/** Last resort: any date-led lines with amounts. Bank name "Unknown". */
class GenericParser : StatementParser {
    override val bankName = "Unknown"
    override fun detect(text: String): Boolean = true
    override fun parse(text: String): List<ParsedTxn> = parseLines(text.lines())
}

val STATEMENT_PARSERS: List<StatementParser> =
    listOf(HdfcParser(), IciciParser(), SbiParser(), AxisParser(), GenericParser())

fun detectParser(text: String): StatementParser =
    STATEMENT_PARSERS.first { it.detect(text) }
/** Hash for dedupe: date + abs amount + normalized description. */
fun txnHash(dateMillis: Long, amountPaise: Long, description: String): String {
    val norm = description.lowercase().replace(Regex("""[^a-z0-9]"""), "")
    return "$dateMillis|${kotlin.math.abs(amountPaise)}|$norm".hashCode().toString(16)
}
