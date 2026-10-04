package app.finman.finance

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * On-device statement parsers. Indian statement layouts vary per bank, so each
 * bank gets its own parser written against a real statement layout (verified
 * 2026-10-04 against sample PDFs). Nothing leaves the phone: PdfBox-Android
 * extracts text, these Kotlin engines parse it, and the user previews
 * everything before save.
 *
 * Phase 1: CREDIT_CARD statements (HSBC / SBI Card / Axis / HDFC / ICICI /
 * IndusInd, all verified against real samples + generic fallback).
 * Phase 2: BANK (savings/current) statements — see STATEMENT_PLAN.md.
 *
 * Sign convention: negative = money out (spends), positive = money in
 * (payments, refunds, cashback).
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
    DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH),
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH),
    DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH),
)

private val MONTHS = mapOf(
    "JAN" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4, "MAY" to 5, "JUN" to 6,
    "JUL" to 7, "AUG" to 8, "SEP" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12,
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
        // Strip both Western (12,345.00) and Indian (1,96,000.00) grouping.
        BigDecimal(raw.replace(",", ""))
    } catch (_: Exception) {
        null
    }

private fun millisOf(date: LocalDate): Long =
    date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun paiseOf(amount: BigDecimal, credit: Boolean): Long =
    (if (credit) amount else amount.negate()).multiply(BigDecimal(100)).longValueExact()

private fun cleanDescription(raw: String): String =
    AMOUNT_TOKEN.replace(raw, " ").replace(Regex("""\s+"""), " ").trim().take(120)

// ---------- HSBC ----------

/**
 * HSBC credit card. Rows: `12JUL MERCHANT ... 165.00` / `13JUL CASHBACK CREDIT 952.00 CR`.
 * Date has no year — taken from the statement period ("13 JUL 2026  To 12 AUG 2026").
 * One statement can list several cards; rows for all of them are parsed.
 */
class HsbcCcParser : StatementParser {
    override val bankName = "HSBC Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("HSBC", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))

    private val row = Regex("""^(\d{2})(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)\s+(.+?)\s+([\d,]+\.\d{2})\s*(CR)?$""", RegexOption.IGNORE_CASE)
    private val periodEnd = Regex("""To\s+(\d{2})\s+([A-Za-z]{3})\s+(\d{4})""")

    override fun parse(text: String): List<ParsedTxn> {
        val pe = periodEnd.find(text)
        val endMonth = pe?.let { MONTHS[it.groupValues[2].uppercase()] } ?: LocalDate.now().monthValue
        val endYear = pe?.groupValues?.get(3)?.toIntOrNull() ?: LocalDate.now().year
        val out = mutableListOf<ParsedTxn>()
        for (line in text.lines()) {
            val m = row.matchEntire(line.trim()) ?: continue
            val month = MONTHS[m.groupValues[2].uppercase()] ?: continue
            val year = if (month > endMonth) endYear - 1 else endYear
            val amount = parseAmount(m.groupValues[4]) ?: continue
            val desc = cleanDescription(m.groupValues[3])
            if (desc.isEmpty()) continue
            val paise = paiseOf(amount, credit = m.groupValues[5].isNotEmpty())
            if (paise != 0L) out += ParsedTxn(millisOf(LocalDate.of(year, month, m.groupValues[1].toInt())), desc, paise)
        }
        return out
    }
}

// ---------- SBI Card ----------

/**
 * SBI Card. Rows: `03 Jul 26 CARD CASHBACK CREDIT 252.00 C` — trailing
 * `C` = credit (money in), `D` = debit (money out).
 */
class SbiCardParser : StatementParser {
    override val bankName = "SBI Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("SBI Card", ignoreCase = true) || text.contains("SBICARD", ignoreCase = true)

    private val dateLine = Regex("""^\d{2}\s+[A-Za-z]{3}\s+\d{2}$""")
    private val amountLine = Regex("""^[\d,]+\.\d{2}$""")
    private val cdLine = Regex("""^[CD]$""")
    private val headerLine = Regex("""^TRANSACTIONS FOR\b.*""", RegexOption.IGNORE_CASE)
    // Older single-line shape, kept as a fallback.
    private val singleRow = Regex("""^(\d{2}\s+[A-Za-z]{3}\s+\d{2})\s+(.+?)\s+([\d,]+\.\d{2})\s+([CD])$""")

    override fun parse(text: String): List<ParsedTxn> =
        parseMultiLine(text.lines().map { it.trim() }).ifEmpty {
            parseSingleLine(text.lines())
        }

    /**
     * Real layout (verified 2026-10-04 against an actual statement):
     * a date line starts a record, description lines follow, then an amount
     * line and a C/D line. Several amount+C/D pairs can share one date
     * (e.g. annual fee + its GST line).
     */
    private fun parseMultiLine(lines: List<String>): List<ParsedTxn> {
        val out = mutableListOf<ParsedTxn>()
        var date: java.time.LocalDate? = null
        val desc = StringBuilder()
        var amount: java.math.BigDecimal? = null
        fun flush(credit: Boolean) {
            val d = date
            val a = amount
            val s = cleanDescription(desc.toString())
            if (d != null && a != null && s.isNotEmpty()) {
                val paise = paiseOf(a, credit)
                if (paise != 0L) out += ParsedTxn(millisOf(d), s, paise)
            }
            desc.clear()
            amount = null
        }
        for (line in lines) {
            when {
                dateLine.matches(line) -> {
                    parseDate(line)?.let { date = it }
                    desc.clear()
                    amount = null
                }
                amountLine.matches(line) -> amount = parseAmount(line)
                cdLine.matches(line) -> flush(credit = line == "C")
                headerLine.matches(line) -> { /* section header, not a txn */ }
                line.isNotEmpty() && date != null && amount == null ->
                    desc.append(if (desc.isEmpty()) "" else " ").append(line)
                // stray lines (footers, headers before the first date) are ignored
            }
        }
        return out
    }

    private fun parseSingleLine(lines: List<String>): List<ParsedTxn> {
        val out = mutableListOf<ParsedTxn>()
        for (line in lines) {
            val m = singleRow.matchEntire(line.trim()) ?: continue
            val date = parseDate(m.groupValues[1]) ?: continue
            val amount = parseAmount(m.groupValues[3]) ?: continue
            val desc = cleanDescription(m.groupValues[2])
            if (desc.isEmpty()) continue
            val paise = paiseOf(amount, credit = m.groupValues[4] == "C")
            if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
        }
        return out
    }
}

// ---------- Axis ----------

/**
 * Axis credit card. Two table shapes seen in the wild:
 * - Flipkart Axis VISA: PDF text extraction emits the table column-major —
 *   a DATE block, then a TRANSACTION DETAILS block, then an AMOUNT block
 *   (after a `CASHBACK EARNED` line). Rows are rebuilt by zipping the three
 *   blocks by index.
 * - My Zone: row-major inside the transaction table — a date line starts a
 *   record, description lines accumulate, `<amount> Dr|Cr` ends it.
 * Amounts carry `Dr` (debit) / `Cr` (credit).
 */
class AxisCcParser : StatementParser {
    override val bankName = "Axis Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("AXIS", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))

    private val dateLine = Regex("""^\d{2}/\d{2}/\d{4}$""")
    private val cardLine = Regex("""^\d{6}\*{6}\d{4}$""")
    private val amountLine = Regex("""^([\d,]+\.\d{2})\s+(Dr|Cr)$""")

    private fun block(lines: List<String>, start: String, end: String): List<String> {
        val si = lines.indexOfFirst { it == start }
        if (si < 0) return emptyList()
        val ei = lines.withIndex().indexOfFirst { (i, l) -> l == end && i > si }
        if (ei < 0) return emptyList()
        return lines.subList(si + 1, ei)
    }

    override fun parse(text: String): List<ParsedTxn> {
        val lines = text.lines().map { it.trim() }
        return parseColumnMajor(lines).ifEmpty { parseRowMajor(lines) }
    }

    private fun parseColumnMajor(lines: List<String>): List<ParsedTxn> {
        val dates = block(lines, "DATE", "TRANSACTION DETAILS")
            .filter { dateLine.matches(it) }
        val descs = block(lines, "TRANSACTION DETAILS", "MERCHANT CATEGORY")
            .filter { it.isNotEmpty() && !cardLine.matches(it) }
        val amounts = mutableListOf<Pair<BigDecimal, Boolean>>()
        val ai = lines.withIndex().indexOfFirst { (_, l) -> l == "CASHBACK EARNED" }
        if (ai >= 0) {
            for (l in lines.subList(ai + 1, lines.size)) {
                if (l.isEmpty()) continue
                val m = amountLine.matchEntire(l) ?: break
                val a = parseAmount(m.groupValues[1]) ?: break
                amounts += a to (m.groupValues[2] == "Cr")
            }
        }
        val n = minOf(dates.size, descs.size, amounts.size)
        if (n == 0) return emptyList()
        val out = mutableListOf<ParsedTxn>()
        for (i in 0 until n) {
            val date = parseDate(dates[i]) ?: continue
            val desc = descs[i].take(120)
            if (desc.isEmpty()) continue
            val (amount, credit) = amounts[i]
            val paise = paiseOf(amount, credit)
            if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
        }
        return out
    }

    /** Row-major fallback (My Zone card): records run date → desc… → amount
     * inside the transaction table (after `AMOUNT (Rs.)`, before the end
     * marker). Card header lines (`Card No:`, masked number, `Name`, holder)
     * are skipped. */
    private fun parseRowMajor(lines: List<String>): List<ParsedTxn> {
        val si = lines.indexOfFirst { it == "AMOUNT (Rs.)" }
        if (si < 0) return emptyList()
        val ei = lines.withIndex().indexOfFirst { (i, l) -> i > si && l.startsWith("**** End of Statement") }
        val region = if (ei < 0) lines.subList(si + 1, lines.size) else lines.subList(si + 1, ei)
        val out = mutableListOf<ParsedTxn>()
        var curDate: String? = null
        val curDesc = StringBuilder()
        for (l in region) {
            if (l.isEmpty()) continue
            when {
                dateLine.matches(l) -> {
                    // A new date abandons any amount-less record before it.
                    curDate = l
                    curDesc.clear()
                }
                curDate != null && amountLine.matchEntire(l) != null -> {
                    val m = amountLine.matchEntire(l)!!
                    val date = parseDate(curDate!!)
                    val desc = cleanDescription(curDesc.toString())
                    val amount = parseAmount(m.groupValues[1])
                    if (date != null && desc.isNotEmpty() && amount != null) {
                        val paise = paiseOf(amount, m.groupValues[2] == "Cr")
                        if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
                    }
                    curDate = null
                    curDesc.clear()
                }
                curDate != null && (cardLine.matches(l) || l == "Card No:" || l == "Name") -> Unit
                curDate != null -> {
                    if (curDesc.isNotEmpty()) curDesc.append(' ')
                    curDesc.append(l)
                }
                // Outside a record: card header lines — ignore.
            }
        }
        return out
    }
}

// ---------- HDFC ----------

/**
 * HDFC credit card. Rows look like:
 *   `04/09/2026| 08:02 BPPY CC PAYMENT ... (Ref# ...) +  C 47,572.00 l`  (credit)
 *   `11/09/2026| 12:40 YOUTUBEGOOGLEMUMBAI + 4  C 299.00 l`              (debit)
 * The `+` before the ₹ (`C`) amount marks a credit; `+ <digits>` is reward
 * points on a debit. Payment rows can wrap across lines, so continuation lines
 * are joined first.
 */
class HdfcCcParser : StatementParser {
    override val bankName = "HDFC Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("HDFC", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))

    private val rowStart = Regex("""^\d{2}/\d{2}/\d{4}\|""")
    private val row = Regex("""^(\d{2}/\d{2}/\d{4})\|\s*\d{2}:\d{2}\s+(.+?)\s+\+\s+(?:(\d+)\s+)?C\s+([\d,]+\.\d{2})""")

    override fun parse(text: String): List<ParsedTxn> {
        val records = mutableListOf<String>()
        val cur = StringBuilder()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (rowStart.containsMatchIn(line)) {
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
            val m = row.find(rec) ?: continue
            val date = parseDate(m.groupValues[1]) ?: continue
            val amount = parseAmount(m.groupValues[4]) ?: continue
            val desc = cleanDescription(m.groupValues[2])
            if (desc.isEmpty()) continue
            // No reward-points group => the bare "+" is the credit marker.
            val paise = paiseOf(amount, credit = m.groupValues[3].isEmpty())
            if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
        }
        return out
    }
}

// ---------- ICICI ----------

/**
 * ICICI credit card. Two row shapes seen in the wild:
 * - Amazon: `02/09/2026 14098290487 AMAZON PAY ...` / `IN` / `35 704.00`
 *   (date+serial+desc on one line, then `<points> <amount> [CR]`).
 * - MakeMyTrip co-brand: date, serial, description, points and amount each on
 *   their own line (`03/05/2026` / `13342935304` / `BBPS Payment received` /
 *   `0` / `9,096.63 CR`).
 * A date line (alone or with serial+desc) starts a record; an amount line
 * (`<points> <amount> [CR]` or just `<amount> [CR]`) ends it. Trailing `CR` =
 * credit (money in).
 */
class IciciCcParser : StatementParser {
    override val bankName = "ICICI Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean =
        text.contains("ICICI", ignoreCase = true) &&
            (text.contains("credit card", ignoreCase = true) || text.contains("card statement", ignoreCase = true))

    private val rowStart = Regex("""^(\d{2}/\d{2}/\d{4})\s+\d+\s+(.+)$""")
    private val dateOnly = Regex("""^(\d{2}/\d{2}/\d{4})$""")
    private val amountLine = Regex("""^(-?\d+)\s+([\d,]+\.\d{2})(\s+CR)?$""")
    private val amountOnly = Regex("""^([\d,]+\.\d{2})(\s+CR)?$""")
    private val serialLike = Regex("""^[\dX*]{6,}$""")
    /** Trailing `[<points> ]<amount> [CR]` — points are optional (MMT layout). */
    private val trailingAmount = Regex("""(?:(\d+)\s+)?(-?[\d,]+\.\d{2})(\s+CR)?\s*$""", RegexOption.IGNORE_CASE)

    private fun emit(dateRaw: String, descRaw: String, out: MutableList<ParsedTxn>) {
        val m = trailingAmount.find(descRaw.trim()) ?: return
        val credit = m.groupValues[3].trim().equals("CR", ignoreCase = true)
        val amount = parseAmount(m.groupValues[2]) ?: return
        val desc = cleanDescription(descRaw.substring(0, m.range.first).trim())
        if (desc.isEmpty()) return
        val date = parseDate(dateRaw) ?: return
        val paise = paiseOf(amount, credit)
        if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
    }

    override fun parse(text: String): List<ParsedTxn> {
        val out = mutableListOf<ParsedTxn>()
        var curDate: String? = null
        val curDesc = StringBuilder()
        fun flush() {
            if (curDate != null && curDesc.isNotEmpty()) emit(curDate!!, curDesc.toString(), out)
            curDate = null
            curDesc.clear()
        }
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val start = rowStart.matchEntire(line)
            if (start != null) {
                flush()
                curDate = start.groupValues[1]
                curDesc.append(start.groupValues[2])
                continue
            }
            if (dateOnly.matchEntire(line) != null) {
                flush()
                curDate = line
                continue
            }
            if (curDate != null) {
                when {
                    amountLine.matchEntire(line) != null ||
                        amountOnly.matchEntire(line) != null -> {
                        curDesc.append(' ').append(line)
                        flush()
                    }
                    serialLike.matches(line) -> Unit // serial / masked card numbers
                    else -> curDesc.append(' ').append(line)
                }
            }
        }
        flush()
        return out
    }
}

// ---------- IndusInd ----------

/**
 * IndusInd credit card. Transaction sections ("Payment Details for ..." /
 * "Purchases & Cash Transactions for ...") print one row per line:
 *   27/04/2026 BBPS PAYMENT 0 4.00 CR
 *   27/04/2026 BOOKMYSHOW COM GURGAON IN CINEMA 5 451.54 DR
 * i.e. DD/MM/YYYY, description, merchant category, reward points (integer,
 * sometimes absent), amount, then DR (spend) or CR (payment/refund).
 * Layout verified 2026-10-04 against a real IndusInd Tiger co-brand statement.
 */
class IndusIndCcParser : StatementParser {
    override val bankName = "IndusInd Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean = text.contains("IndusInd", ignoreCase = true)

    private val row = Regex("""^(\d{2}/\d{2}/\d{4})\s+(.+?)(?:\s+([\d,]+))?\s+([\d,]+\.\d{2})\s+(DR|CR)$""")

    override fun parse(text: String): List<ParsedTxn> {
        val out = mutableListOf<ParsedTxn>()
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val m = row.matchEntire(line) ?: continue
            val date = parseDate(m.groupValues[1]) ?: continue
            val description = cleanDescription(m.groupValues[2])
            if (description.isEmpty()) continue
            val amount = parseAmount(m.groupValues[4]) ?: continue
            val credit = m.groupValues[5].equals("CR", ignoreCase = true)
            val paise = paiseOf(amount, credit)
            if (paise != 0L) out += ParsedTxn(millisOf(date), description, paise)
        }
        return out
    }
}

// ---------- Generic fallback ----------

/**
 * Generic credit-card engine. Card statements print transaction tables whose
 * rows are frequently split across several PDF text lines (date on one line,
 * merchant on the next). So: a date-led line starts a record and following
 * non-date lines are joined to it until the next date-led line. The last
 * amount token on the joined record is the transaction amount.
 */
private val DATE_LEAD = Regex("""^(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{2,4}|\d{4}-\d{2}-\d{2})\s+(.*)$""")

private fun parseCcLines(lines: List<String>): List<ParsedTxn> {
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
        val description = cleanDescription(rest)
        if (description.isEmpty()) continue
        val paise = signed.multiply(BigDecimal(100)).longValueExact()
        if (paise != 0L) out += ParsedTxn(millisOf(date), description, paise)
    }
    return out
}

/**
 * Bank-statement engine (phase 2). Savings statements usually print a running
 * balance column; the sign is inferred from the balance delta with a Cr-marker
 * fallback.
 */
private fun parseBankLines(lines: List<String>): List<ParsedTxn> {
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
        val paise = signed.multiply(BigDecimal(100)).longValueExact()
        if (paise != 0L) out += ParsedTxn(millisOf(date), cleanDescription(rest), paise)
    }
    return out
}

/** Last resort for credit-card statements: any date-led rows with amounts. */
class GenericCcParser : StatementParser {
    override val bankName = "Credit Card"
    override val kind = StatementKind.CREDIT_CARD
    override fun detect(text: String): Boolean = true
    override fun parse(text: String): List<ParsedTxn> = parseCcLines(text.lines())
}

val CC_PARSERS: List<StatementParser> = listOf(
    HsbcCcParser(), SbiCardParser(), AxisCcParser(),
    HdfcCcParser(), IciciCcParser(), IndusIndCcParser(),
    GenericCcParser(),
)

fun detectCcParser(text: String): StatementParser =
    CC_PARSERS.first { it.detect(text) }

/**
 * Parse with fallback: if the detected bank parser finds nothing (e.g. an
 * unseen layout variant), try the generic engine before giving up.
 */
fun parseCcStatement(text: String): Triple<String, List<ParsedTxn>, Pair<Long, Long>?> {
    val parser = detectCcParser(text)
    val txns = parser.parse(text)
    val period = extractStatementPeriod(text)
    if (txns.isNotEmpty() || parser is GenericCcParser) return Triple(parser.bankName, txns, period)
    return Triple("Credit Card", GenericCcParser().parse(text), period)
}

// ---------- Bank (savings/current) account statements ----------
//
// Phase 2. Unlike credit cards, no bank-account parser is verified against a
// real statement yet, so nothing here claims support: parseBankStatement
// reports the generic label unless a bank-specific parser (written against a
// real sample) detects the layout. Callers treat the generic label as
// "not supported yet" — manual import shows an honest error, and the Gmail
// fetcher parks the file in the attention queue for a later retry.
//
// Sign convention: Dr/debit (or a leading minus / parentheses) = money out
// (negative); Cr/credit = money in (positive). The generic engine below only
// parses rows with an EXPLICIT marker — a row without one is skipped, never
// guessed.

private val DR_MARKER = Regex("""\b(dr|debit)\b""", RegexOption.IGNORE_CASE)
private val BANK_CR_MARKER = Regex("""\b(cr|credit)\b""", RegexOption.IGNORE_CASE)
private val SIGNED_AMOUNT = Regex("""\(?\s*[-+]\s*[\d,]+\.\d{2}\s*\)?""")

/** Summary lines that look like transactions but aren't. */
private val BANK_BLOCKLIST = listOf(
    "opening balance", "closing balance", "total", "balance b/f", "balance c/f",
    "balance carried", "balance brought", "statement period",
)

/**
 * Conservative fallback engine: date-led rows with an explicit Dr/Cr marker
 * or an explicit sign. Bank-specific parsers override this once verified.
 */
class GenericBankParser : StatementParser {
    override val bankName = "Bank Account"
    override val kind = StatementKind.BANK

    override fun detect(text: String): Boolean =
        text.lines().count { isExplicitBankRow(it) } >= 3

    override fun parse(text: String): List<ParsedTxn> =
        text.lines().mapNotNull { parseExplicitBankRow(it) }
}

private fun isExplicitBankRow(line: String): Boolean {
    val t = line.trim()
    if (DATE_LEAD.matchEntire(t) == null) return false
    val lower = t.lowercase()
    if (BANK_BLOCKLIST.any { it in lower }) return false
    if (AMOUNT_TOKEN.find(t) == null) return false
    return DR_MARKER.containsMatchIn(t) || BANK_CR_MARKER.containsMatchIn(t) ||
        SIGNED_AMOUNT.containsMatchIn(t)
}

private fun parseExplicitBankRow(line: String): ParsedTxn? {
    val t = line.trim()
    val dateMatch = DATE_LEAD.matchEntire(t) ?: return null
    val date = parseDate(dateMatch.groupValues[1]) ?: return null
    val rest = dateMatch.groupValues[2]
    if (BANK_BLOCKLIST.any { it in rest.lowercase() }) return null

    // Decide debit vs credit from explicit markers only.
    val hasDr = DR_MARKER.containsMatchIn(rest)
    val hasCr = BANK_CR_MARKER.containsMatchIn(rest)
    val signedMatch = SIGNED_AMOUNT.find(rest)
    val (amount, isCredit) = when {
        hasDr && !hasCr -> {
            // The transaction amount is the one next to the marker; any
            // further amounts are running-balance columns and are ignored.
            val marker = DR_MARKER.find(rest)!!
            val before = AMOUNT_TOKEN.findAll(rest.substring(0, marker.range.first))
                .mapNotNull { parseAmount(it.value) }.toList()
            val after = AMOUNT_TOKEN.findAll(rest.substring(marker.range.last + 1))
                .mapNotNull { parseAmount(it.value) }.toList()
            val amt = when {
                before.isNotEmpty() && after.isEmpty() -> before.last()
                after.isNotEmpty() && before.isEmpty() -> after.first()
                else -> return null // ambiguous — don't guess
            }
            amt to false
        }
        hasCr && !hasDr -> {
            val marker = BANK_CR_MARKER.find(rest)!!
            val before = AMOUNT_TOKEN.findAll(rest.substring(0, marker.range.first))
                .mapNotNull { parseAmount(it.value) }.toList()
            val after = AMOUNT_TOKEN.findAll(rest.substring(marker.range.last + 1))
                .mapNotNull { parseAmount(it.value) }.toList()
            val amt = when {
                before.isNotEmpty() && after.isEmpty() -> before.last()
                after.isNotEmpty() && before.isEmpty() -> after.first()
                else -> return null // ambiguous — don't guess
            }
            amt to true
        }
        !hasDr && !hasCr && signedMatch != null -> {
            val raw = signedMatch.value
            val amt = AMOUNT_TOKEN.find(raw)?.value?.let { parseAmount(it) } ?: return null
            val negative = raw.trimStart().startsWith("-") || raw.trimStart().startsWith("(")
            amt to !negative
        }
        else -> return null // no usable explicit marker — don't guess
    }
    val description = cleanDescription(rest)
    if (description.isEmpty()) return null
    val paise = paiseOf(amount.abs(), isCredit)
    if (paise == 0L) return null
    return ParsedTxn(millisOf(date), description, paise)
}

/**
 * SBI savings/current account statement (verified 2026-10-04 against real
 * monthly e-statements). The TRANSACTION DETAILS table prints one cell per
 * line:
 *
 *     Date / Transaction Reference / Ref.No./Chq.No. / Credit / Debit / Balance
 *     25-06-26
 *     INTEREST CREDIT
 *     -
 *     24.00        <- Credit
 *     0            <- Debit
 *     2235.79      <- Balance
 *
 * Parsing is scoped to the table (between the header and the
 * "*All dates are in DD-MM-YY format" / "TRANSACTION OVERVIEW" footer) so
 * dates from the FD summary pages can never leak in as transactions.
 * A record is only emitted when the trailing three amount columns are all
 * present; anything else is skipped, never guessed.
 */
class SbiBankParser : StatementParser {
    override val bankName = "SBI Bank Account"
    override val kind = StatementKind.BANK
    override fun detect(text: String): Boolean =
        "TRANSACTION DETAILS" in text &&
            ("SAVING ACCOUNT" in text || "CURRENT ACCOUNT" in text)

    private val dateLine = Regex("""^\d{2}-\d{2}-\d{2}$""")
    private val amountOrDash = Regex("""^([\d,]+(\.\d{1,2})?|-)$""")
    private val refNoLine = Regex("""^(-|\d{1,12})$""")

    override fun parse(text: String): List<ParsedTxn> {
        val lines = text.lines().map { it.trim() }
        // Table window: after the column headers, before the footer.
        val start = lines.indexOfFirst { it == "TRANSACTION DETAILS" }
        if (start < 0) return emptyList()
        val headerEnd = lines.withIndex().indexOfFirst { (i, l) ->
            i > start && l == "Balance"
        }.let { if (it < 0) return emptyList() else it }
        var end = lines.withIndex().indexOfFirst { (i, l) ->
            i > headerEnd && (l.startsWith("*All dates are in DD-MM-YY") || l == "TRANSACTION OVERVIEW")
        }
        if (end < 0) end = lines.size
        val body = lines.subList(headerEnd + 1, end).filter { it != "null" && it.isNotEmpty() }

        val out = mutableListOf<ParsedTxn>()
        var i = 0
        while (i < body.size) {
            if (!dateLine.matches(body[i])) { i++; continue }
            val date = parseDate(body[i])
            // Collect until the next date line.
            val chunk = mutableListOf<String>()
            var j = i + 1
            while (j < body.size && !dateLine.matches(body[j])) { chunk += body[j]; j++ }
            i = j
            if (date == null || chunk.size < 4) continue
            // Trailing three cells are always Credit / Debit / Balance.
            val tail = chunk.takeLast(3)
            if (tail.any { !amountOrDash.matches(it) }) continue
            val credit = parseAmount(tail[0].takeIf { it != "-" } ?: "0")
            val debit = parseAmount(tail[1].takeIf { it != "-" } ?: "0")
            val middle = chunk.dropLast(3)
            // Last middle cell is the ref/cheque number ("-" or digits).
            val descLines = if (middle.isNotEmpty() && refNoLine.matches(middle.last())) {
                middle.dropLast(1)
            } else middle
            val desc = cleanDescription(descLines.joinToString(" "))
            if (desc.isEmpty()) continue
            val signed = when {
                credit != null && credit > BigDecimal.ZERO -> credit
                debit != null && debit > BigDecimal.ZERO -> debit.negate()
                else -> continue
            }
            val paise = signed.multiply(BigDecimal(100)).longValueExact()
            if (paise != 0L) out += ParsedTxn(millisOf(date), desc, paise)
        }
        return out
    }
}

val BANK_PARSERS: List<StatementParser> = listOf(
    SbiBankParser(),
    // DcbBankParser(), ... — added once verified against real samples.
    GenericBankParser(),
)

fun detectBankParser(text: String): StatementParser? =
    BANK_PARSERS.firstOrNull { it.detect(text) }

/**
 * Parse a bank-account statement. Returns the generic "Bank Account" label
 * when no bank-specific parser recognized the layout — callers must treat
 * that as unsupported rather than importing it.
 */
fun parseBankStatement(text: String): Triple<String, List<ParsedTxn>, Pair<Long, Long>?> {
    val parser = detectBankParser(text) ?: GenericBankParser()
    val txns = parser.parse(text)
    val period = extractStatementPeriod(text)
    return Triple(parser.bankName, txns, period)
}

/** Hash for dedupe: date + abs amount + normalized description. */
fun txnHash(dateMillis: Long, amountPaise: Long, description: String): String {
    val norm = description.lowercase().replace(Regex("""[^a-z0-9]"""), "")
    return "$dateMillis|${kotlin.math.abs(amountPaise)}|$norm".hashCode().toString(16)
}

private val PERIOD_SLASH = Regex("""(\d{2}/\d{2}/\d{4})\s+[Tt]o\s+(\d{2}/\d{2}/\d{4})""")
private val PERIOD_DMON = Regex("""(\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4})\s+[Tt]o\s+(\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4})""")

/**
 * Statement (billing-cycle) period, e.g. "23/04/2026 To 22/05/2026" or
 * "13 JUL 2026 To 12 AUG 2026". Returns (startInclusive, endExclusive) millis,
 * or null when the layout doesn't print one. A match on a line mentioning
 * "period" is preferred; otherwise the first date-To-date pair wins.
 */
fun extractStatementPeriod(text: String): Pair<Long, Long>? {
    var fallback: Pair<String, String>? = null
    for (line in text.lines()) {
        val m = PERIOD_SLASH.find(line) ?: PERIOD_DMON.find(line) ?: continue
        val p = m.groupValues[1] to m.groupValues[2]
        if ("period" in line.lowercase()) {
            fallback = p
            break
        }
        if (fallback == null) fallback = p
    }
    // Bank statements that print "Opening Balance on <date>" /
    // "Closing Balance on <date>" instead of a period line (SBI).
    if (fallback == null) {
        val open = PERIOD_OPEN_BAL.find(text)?.groupValues?.get(1)
        val close = PERIOD_CLOSE_BAL.find(text)?.groupValues?.get(1)
        if (open != null && close != null) fallback = open to close
    }
    val (s, e) = fallback ?: return null
    val start = parseDate(s) ?: return null
    val end = parseDate(e) ?: return null
    val zone = ZoneId.systemDefault()
    return start.atStartOfDay(zone).toInstant().toEpochMilli() to
        end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

private val PERIOD_OPEN_BAL = Regex("""Opening Balance on (\d{2}-\d{2}-\d{2})""")
private val PERIOD_CLOSE_BAL = Regex("""Closing Balance on (\d{2}-\d{2}-\d{2})""")
