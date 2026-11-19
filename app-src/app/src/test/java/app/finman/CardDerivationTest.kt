package app.finman

import app.finman.data.CardEntry
import app.finman.ui.fresh.cardBank
import app.finman.ui.fresh.cardOwner
import app.finman.ui.fresh.cardType
import app.finman.ui.fresh.networkLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Derived card attributes: rows saved before the v12 owner/bank/cardType/
 * network columns (all empty strings) must display through the label/holder
 * heuristics exactly as before; once the user edits and stores real values,
 * the stored values win. All card numbers below are synthetic test PANs.
 */
class CardDerivationTest {

    private fun card(
        label: String,
        holder: String,
        number: String = "4111111111111111",
        owner: String = "",
        bank: String = "",
        cardType: String = "",
        network: String = "",
    ) = CardEntry(
        label = label,
        holderName = holder,
        number = number,
        expiryMonth = 7,
        expiryYear = 2029,
        cvv = "123",
        owner = owner,
        bank = bank,
        cardType = cardType,
        network = network,
    )

    @Test
    fun legacyRow_fallsBackToHeuristics() {
        val c = card(label = "HDFC Regalia", holder = "NANDAN THAKUR")
        assertEquals("HDFC", cardBank(c))
        assertEquals("NANDAN THAKUR", cardOwner(c))
        assertEquals("Visa", networkLabel(c))
        assertEquals("Credit", cardType(c))
    }

    @Test
    fun legacyRow_debitLabel_detectsDebit() {
        val c = card(label = "SBI Debit Card", holder = "NANDAN THAKUR")
        assertEquals("Debit", cardType(c))
        assertEquals("SBI", cardBank(c))
    }

    @Test
    fun legacyRow_unknownBank_readsOther_andOwnerDefaultsToMe() {
        val c = card(label = "Pocket card", holder = "")
        assertEquals("Other", cardBank(c))
        assertEquals("Me", cardOwner(c))
        assertEquals("Card", networkLabel(card(label = "Pocket card", holder = "", number = "")))
    }

    @Test
    fun editedRow_storedValuesWin() {
        val c = card(
            label = "HDFC Regalia",
            holder = "NANDAN THAKUR",
            owner = "Spouse",
            bank = "Custom Bank",
            cardType = "Debit",
            network = "RuPay",
        )
        assertEquals("Spouse", cardOwner(c))
        assertEquals("Custom Bank", cardBank(c))
        assertEquals("Debit", cardType(c))
        assertEquals("RuPay", networkLabel(c))
    }
}
