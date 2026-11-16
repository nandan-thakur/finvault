package app.finman.util

/**
 * Payment-card network detection, Luhn validation and display formatting.
 *
 * Fresh implementation for the Vault (do NOT confuse with the archived
 * statement→StatementCard matching in `disabled-money/finance/CardIdentity.kt`,
 * which is unrelated). Detection uses the issuing-network BIN ranges only;
 * it never contacts a network and never identifies the issuing bank.
 */
enum class CardNetwork(val displayName: String) {
    AMEX("Amex"),
    VISA("Visa"),
    MASTERCARD("Mastercard"),
    RUPAY("RuPay"),
    DISCOVER("Discover"),
    DINERS("Diners"),
    UNKNOWN("Card"),
}

/**
 * Detects the network from the leading digits (BIN). [number] may contain
 * spaces or dashes; they are stripped first. Unknown / too-short input
 * returns [CardNetwork.UNKNOWN].
 *
 * Ranges used:
 * - Amex 34, 37 (15 digits)
 * - Visa 4
 * - Mastercard 51–55, 2221–2720
 * - RuPay 60, 65, 81, 82, 508, 353, 356
 * - Discover 6011, 644–649, 65
 * - Diners 300–305, 36, 38, 39
 *
 * Note: 65 is claimed by both RuPay and Discover, and 60 is a RuPay
 * prefix that also contains Discover 6011 — so 6011 / 644–649 are checked
 * before RuPay, and a bare 65 is attributed to RuPay (the domestic case
 * for this app).
 */
fun detectNetwork(number: String): CardNetwork {
    val digits = number.filter(Char::isDigit)
    if (digits.length < 2) return CardNetwork.UNKNOWN
    return when {
        digits.startsWith("34") || digits.startsWith("37") -> CardNetwork.AMEX
        digits.startsWith("4") -> CardNetwork.VISA
        digits.length >= 2 && digits.take(2).toInt() in 51..55 -> CardNetwork.MASTERCARD
        digits.length >= 4 && digits.take(4).toInt() in 2221..2720 -> CardNetwork.MASTERCARD
        // Discover 6011 / 644–649 BEFORE RuPay: 60 is also a RuPay prefix.
        digits.startsWith("6011") ||
            (digits.length >= 3 && digits.take(3).toInt() in 644..649) -> CardNetwork.DISCOVER
        digits.startsWith("60") || digits.startsWith("65") ||
            digits.startsWith("81") || digits.startsWith("82") ||
            digits.startsWith("508") || digits.startsWith("353") ||
            digits.startsWith("356") -> CardNetwork.RUPAY
        (digits.length >= 3 && digits.take(3).toInt() in 300..305) ||
            digits.startsWith("36") || digits.startsWith("38") ||
            digits.startsWith("39") -> CardNetwork.DINERS
        else -> CardNetwork.UNKNOWN
    }
}

/** Standard Luhn check. Non-digits are stripped; empty input is invalid. */
fun luhnValid(number: String): Boolean {
    val digits = number.filter(Char::isDigit)
    if (digits.isEmpty()) return false
    var sum = 0
    var alternate = false
    for (i in digits.length - 1 downTo 0) {
        var d = digits[i] - '0'
        if (alternate) {
            d *= 2
            if (d > 9) d -= 9
        }
        sum += d
        alternate = !alternate
    }
    return sum % 10 == 0
}

/** Groups a PAN into blocks of 4 for display, e.g. "4111111111111111" -> "4111 1111 1111 1111". */
fun formatCardNumber(number: String): String =
    number.filter(Char::isDigit).chunked(4).joinToString(" ")
