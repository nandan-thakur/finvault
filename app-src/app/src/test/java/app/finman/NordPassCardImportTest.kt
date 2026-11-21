package app.finman

import app.finman.import.parsePmExport
import org.junit.Assert.assertEquals
import org.junit.Test

/** Synthetic rows under the NordPass header the user supplied (no real data). */
class NordPassCardImportTest {
    private val header =
        "name,url,additional_urls,username,password,note,cardholdername,cardnumber,cvc,pin,expirydate," +
            "zipcode,folder,shared_folder,full_name,phone_number,email,address1,address2,city,country,state," +
            "type,custom_fields,apps,totp"

    private fun row(name: String, num: String, cvc: String, pin: String, exp: String) =
        "$name,,,,,note text,SYNTH HOLDER,$num,$cvc,$pin,$exp,,,,,,,,,,,,credit_card,,,"

    private fun import(vararg rows: String) =
        parsePmExport("nordpass.csv", (listOf(header) + rows).joinToString("\n").toByteArray())

    @Test fun cvcPinAndExpiryMapUnderSuppliedHeader() {
        val c = import(row("Synth card", "4111111111111111", "456", "7392", "07/29")).cards.single()
        assertEquals("456", c.cvv)
        assertEquals("7392", c.pin)
        assertEquals(7, c.expiryMonth)
        assertEquals(2029, c.expiryYear)
        assertEquals("4111111111111111", c.number)
    }

    @Test fun quotedAndSpacedValuesAndCrlf() {
        val csv = header + "\r\n" + "\"Synth, card\",,,,,\"line1\nline2\",SYNTH,\"4111 1111 1111 1111\",\" 789 \",\"1234\",\"12/2031\",,,,,,,,,,,,credit_card,,,\r\n"
        val c = parsePmExport("n.csv", csv.toByteArray()).cards.single()
        assertEquals("789", c.cvv)
        assertEquals("1234", c.pin)
        assertEquals(12, c.expiryMonth)
        assertEquals(2031, c.expiryYear)
    }

    @Test fun utf8BomBeforeHeaderStillImports() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + (header + "\n" + row("Synth", "4111111111111111", "456", "", "07/29")).toByteArray()
        val c = parsePmExport("n.csv", bytes).cards.single()
        assertEquals("456", c.cvv)
    }

    @Test fun otherExpiryShapes() {
        assertEquals(7 to 2029, import(row("a", "4111111111111111", "1", "", "2029-07")).cards.single().let { it.expiryMonth to it.expiryYear })
        assertEquals(7 to 2029, import(row("a", "4111111111111111", "1", "", "07-29")).cards.single().let { it.expiryMonth to it.expiryYear })
        assertEquals(7 to 2029, import(row("a", "4111111111111111", "1", "", "0729")).cards.single().let { it.expiryMonth to it.expiryYear })
    }
}
