package app.finman.nfc

import android.nfc.tech.IsoDep
import com.github.devnied.emvnfccard.exception.CommunicationException
import com.github.devnied.emvnfccard.model.enums.CountryCodeEnum
import com.github.devnied.emvnfccard.parser.EmvTemplate
import com.github.devnied.emvnfccard.parser.IProvider
import java.io.IOException
import java.util.Calendar

/**
 * Contactless card reader built on the open-source EMV-NFC-Paycard-Enrollment
 * library (devnied, Apache 2.0). PPSE/AID selection, GPO with proper PDOL
 * construction, AFL record walking and TLV parsing are all handled there —
 * no hand-rolled APDUs.
 *
 * Read-only by design: the library never sends GENERATE AC, VERIFY or
 * INTERNAL AUTHENTICATE.
 *
 * Note: contactless only ever exposes PAN + expiry — never the CVV. That's a
 * property of EMV, not a limitation of this code.
 */
object EmvReader {

    data class CardData(val pan: String, val expiryMonth: Int, val expiryYear: Int)

    /**
     * Reads the card. Returns null when the card gives no PAN/expiry or the
     * read fails. When [trace] is supplied, progress and failures are appended
     * (never any card data) so the UI can show what happened.
     */
    fun readCard(isoDep: IsoDep, trace: MutableList<String>? = null): CardData? {
        fun log(s: String) {
            trace?.add(s)
        }
        try {
            isoDep.timeout = 5_000
            isoDep.connect()
        } catch (e: IOException) {
            log("Couldn't connect to the card")
            return null
        }
        try {
            log("Reading card…")
            val template = EmvTemplate.Builder()
                .setProvider(IsoDepProvider(isoDep))
                .setConfig(
                    EmvTemplate.Config()
                        .setContactLess(true)
                        .setReadAllAids(true)
                        .setReadTransactions(false) // we only need PAN + expiry
                        .setReadAt(true)
                        .setTerminalCountryCode(CountryCodeEnum.IN),
                )
                .build()
            val card = template.readEmvCard()
            val pan = card.cardNumber?.filter(Char::isDigit).orEmpty()
            if (pan.length !in 13..19) {
                log("Card answered but gave no card number")
                return null
            }
            val expiry = card.expireDate
            if (expiry == null) {
                log("Card answered but gave no expiry date")
                return null
            }
            val cal = Calendar.getInstance().apply { time = expiry }
            log("Read card ending ${pan.takeLast(4)}")
            return CardData(
                pan = pan,
                expiryMonth = cal.get(Calendar.MONTH) + 1,
                expiryYear = cal.get(Calendar.YEAR),
            )
        } catch (e: Exception) {
            log("Read failed (${e.javaClass.simpleName})")
            return null
        } finally {
            runCatching { isoDep.close() }
        }
    }

    private class IsoDepProvider(private val isoDep: IsoDep) : IProvider {
        override fun transceive(pCommand: ByteArray): ByteArray {
            try {
                return isoDep.transceive(pCommand)
            } catch (e: IOException) {
                throw CommunicationException(e.message)
            }
        }

        override fun getAt(): ByteArray? =
            isoDep.historicalBytes ?: isoDep.hiLayerResponse
    }
}
