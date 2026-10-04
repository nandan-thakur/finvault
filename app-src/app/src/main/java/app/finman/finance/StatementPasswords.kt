package app.finman.finance

/**
 * Statement PDF password derivation. Indian banks lock statements with
 * passwords derived from the holder's own details; each bank documents its
 * formula in the statement email. These specs encode the verified formulas
 * (2026-10-04, from the banks' own emails) so the app can generate the
 * candidate passwords instead of the user remembering each bank's rule.
 *
 * Nothing is stored: components are entered at import time, candidates are
 * tried immediately, and everything is discarded afterwards.
 *
 * Saved passwords: when the user unlocks a statement, the working password is
 * remembered per bank (in the encrypted vault database) so the next import of
 * the same bank's statement unlocks without asking again. Only the final
 * password is stored — never the name/DOB/mobile components.
 */

enum class PwField(val label: String, val hint: String) {
    NAME_ON_CARD("Name on card", "As printed, e.g. NANDAN THAKUR"),
    DOB("Date of birth", "DDMMYYYY, e.g. 30071995"),
    MOBILE("Registered mobile", "10-digit mobile number"),
    CARD_NO("Card number", "Full number or just the last digits"),
}

data class BankPwSpec(
    val id: String,
    val displayName: String,
    val fields: List<PwField>,
    val hint: String,
    /** Ordered candidates — most likely first. */
    val derive: (components: Map<PwField, String>) -> List<String>,
    /** False until a parser is built against a real statement of this bank. */
    val parserAvailable: Boolean = true,
)

/** First 4 letters of the name, stripped of spaces/punctuation/salutations. */
private fun name4(raw: String): String = raw.filter { it.isLetter() }.take(4)

private fun ddmm(dob: String): String = dob.filter { it.isDigit() }.take(4)
private fun ddmmyy(dob: String): String {
    val d = dob.filter { it.isDigit() }
    return d.take(4) + d.drop(6).take(2)
}
private fun ddmmyyyy(dob: String): String = dob.filter { it.isDigit() }.take(8)
private fun digits(raw: String): String = raw.filter { it.isDigit() }

val BANK_PW_SPECS: List<BankPwSpec> = listOf(
    BankPwSpec(
        id = "hsbc_cc", displayName = "HSBC Credit Card",
        fields = listOf(PwField.DOB, PwField.CARD_NO),
        hint = "DOB in DDMMYY + last 6 digits of the card",
        derive = { c -> listOf(ddmmyy(c[PwField.DOB].orEmpty()) + digits(c[PwField.CARD_NO].orEmpty()).takeLast(6)) },
    ),
    BankPwSpec(
        id = "sbi_card", displayName = "SBI Card",
        fields = listOf(PwField.DOB, PwField.CARD_NO),
        hint = "DOB in DDMMYYYY + last 4 digits of the card",
        derive = { c -> listOf(ddmmyyyy(c[PwField.DOB].orEmpty()) + digits(c[PwField.CARD_NO].orEmpty()).takeLast(4)) },
    ),
    BankPwSpec(
        id = "axis_cc", displayName = "Axis Credit Card",
        fields = listOf(PwField.NAME_ON_CARD, PwField.DOB, PwField.CARD_NO),
        hint = "First 4 letters of name (CAPS) + DOB in DDMM, or + last 4 of card",
        derive = { c ->
            val n = name4(c[PwField.NAME_ON_CARD].orEmpty()).uppercase()
            val d = ddmm(c[PwField.DOB].orEmpty())
            val l4 = digits(c[PwField.CARD_NO].orEmpty()).takeLast(4)
            listOf(n + d, n + l4).filter { it.length >= 8 }.distinct()
        },
    ),
    BankPwSpec(
        id = "hdfc_cc", displayName = "HDFC Credit Card",
        fields = listOf(PwField.NAME_ON_CARD, PwField.DOB, PwField.CARD_NO),
        hint = "First 4 letters of name + last 4 of card, or + DOB in DDMM",
        derive = { c ->
            val n = name4(c[PwField.NAME_ON_CARD].orEmpty())
            val d = ddmm(c[PwField.DOB].orEmpty())
            val l4 = digits(c[PwField.CARD_NO].orEmpty()).takeLast(4)
            listOf(n + l4, n.uppercase() + l4, n + d, n.uppercase() + d)
                .filter { it.length >= 8 }.distinct()
        },
    ),
    BankPwSpec(
        id = "icici_cc", displayName = "ICICI Credit Card",
        fields = listOf(PwField.NAME_ON_CARD, PwField.DOB),
        hint = "First 4 letters of name (lowercase) + DOB in DDMM",
        derive = { c ->
            val n = name4(c[PwField.NAME_ON_CARD].orEmpty())
            val d = ddmm(c[PwField.DOB].orEmpty())
            listOf(n.lowercase() + d, n + d).filter { it.length >= 8 }.distinct()
        },
    ),
    BankPwSpec(
        id = "indusind_cc", displayName = "IndusInd Credit Card",
        fields = listOf(PwField.NAME_ON_CARD, PwField.DOB),
        hint = "First 4 letters of name (lowercase) + DOB in DDMM",
        derive = { c ->
            val n = name4(c[PwField.NAME_ON_CARD].orEmpty())
            val d = ddmm(c[PwField.DOB].orEmpty())
            listOf(n.lowercase() + d, n + d).filter { it.length >= 8 }.distinct()
        },
    ),
    BankPwSpec(
        id = "sbi_bank", displayName = "SBI Bank Account",
        fields = listOf(PwField.MOBILE, PwField.DOB),
        hint = "Last 5 digits of registered mobile + DOB in DDMMYY",
        derive = { c ->
            listOf(digits(c[PwField.MOBILE].orEmpty()).takeLast(5) + ddmmyy(c[PwField.DOB].orEmpty()))
        },
        // Formula verified from the bank's email; parser still needs a real
        // statement sample before this is enabled.
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "dcb_bank", displayName = "DCB Bank Account",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "hdfc_bank", displayName = "HDFC Bank Account",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "icici_bank", displayName = "ICICI Bank Account",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "axis_bank", displayName = "Axis Bank Account",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "kotak_bank", displayName = "Kotak Bank Account",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    // Banks without a verified parser yet: listed in the import picker as
    // "coming soon" (disabled). Password formulas are NOT guessed — the user
    // enters the password manually once and FinMan remembers it per bank.
    BankPwSpec(
        id = "federal_cc", displayName = "Federal Bank Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "amex_cc", displayName = "American Express Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "au_cc", displayName = "AU Bank Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "bob_cc", displayName = "BOB Card (Bank of Baroda)",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "kotak_cc", displayName = "Kotak Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "yes_cc", displayName = "Yes Bank Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "idfc_cc", displayName = "IDFC First Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "rbl_cc", displayName = "RBL Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
    BankPwSpec(
        id = "stanc_cc", displayName = "Standard Chartered Credit Card",
        fields = emptyList(),
        hint = "Password format not confirmed yet — enter it manually once; FinMan will remember it for next time.",
        derive = { emptyList() },
        parserAvailable = false,
    ),
)

/** Credit-card specs only (excludes bank-account specs like SBI). */
val CC_BANK_SPECS: List<BankPwSpec> =
    BANK_PW_SPECS.filter { it.id.endsWith("_cc") || it.id == "sbi_card" }

/** Bank (savings/current) account specs only. */
val BANK_ACCT_SPECS: List<BankPwSpec> =
    BANK_PW_SPECS.filter { it.id.endsWith("_bank") }

/** Every known spec, credit cards first, then bank accounts. */
val ALL_BANK_SPECS: List<BankPwSpec> = CC_BANK_SPECS + BANK_ACCT_SPECS

/** Statement kind for a spec id: bank ids ending in `_bank` are accounts. */
fun kindOfBankId(bankId: String?): StatementKind =
    if (bankId != null && BANK_ACCT_SPECS.any { it.id == bankId }) StatementKind.BANK
    else StatementKind.CREDIT_CARD

/** Specs with a known password formula (usable by the password builder). */
val BUILDER_SPECS: List<BankPwSpec> =
    BANK_PW_SPECS.filter { it.fields.isNotEmpty() }

/** Candidates from every spec, for the "try everything" last resort. */
fun allPasswordCandidates(components: Map<PwField, String>): List<String> =
    BANK_PW_SPECS.flatMap { it.derive(components) }.distinct()
