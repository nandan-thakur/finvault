package app.finman.nfc

import android.nfc.tech.IsoDep

/**
 * Minimal EMV contactless reader.
 *
 * Flow: SELECT PPSE -> SELECT AID -> GET PROCESSING OPTIONS -> walk the AFL
 * reading records -> extract Track 2 Equivalent Data (tag 0x57) -> PAN + expiry.
 * Works with Visa / Mastercard / RuPay contactless cards.
 *
 * Note: contactless only ever exposes PAN + expiry — never the CVV. That's a
 * property of EMV, not a limitation of this code.
 */
object EmvReader {

    data class CardData(val pan: String, val expiryMonth: Int, val expiryYear: Int)

    /**
     * Reads the card. Throws on I/O failure; returns null when the card gives no PAN.
     * When [trace] is supplied, every APDU step and its status word is appended
     * (never any card data) so failures can be diagnosed from the UI.
     */
    fun readCard(isoDep: IsoDep, trace: MutableList<String>? = null): CardData? {
        fun log(s: String) {
            trace?.add(s)
        }
        isoDep.connect()
        try {
            isoDep.timeout = 5_000

            val ppse = transceive(isoDep, hex("00A404000E325041592E5359532E444446303100"))
            if (ppse == null || !isOk(ppse)) {
                log("PPSE select failed (SW=${sw(ppse)})")
                return null
            }
            val aids = findAllTags(stripSw(ppse), 0x4F)
            if (aids.isEmpty()) {
                log("PPSE ok, but no AID found")
                return null
            }
            log("PPSE ok, ${aids.size} AID(s)")

            for (aid in aids) {
                tryAid(isoDep, aid, ::log)?.let { return it }
            }
            log("No AID gave track 2")
            return null
        } finally {
            runCatching { isoDep.close() }
        }
    }

    private fun tryAid(
        isoDep: IsoDep,
        aid: ByteArray,
        log: (String) -> Unit,
    ): CardData? {
        log("Selecting AID ${aid.toHex()}")
        val selAid = transceive(isoDep, selectAid(aid))
        if (selAid == null || !isOk(selAid)) {
            log("AID select failed (SW=${sw(selAid)})")
            return null
        }
        val fci = stripSw(selAid)
        val pdol = findTag(fci, 0x9F38)

        // Try GPO with the card's PDOL; fall back to empty PDOL on failure.
        var gpo = gpoWithLeRetry(isoDep, pdol, log)
        if ((gpo == null || !isOk(gpo)) && pdol != null) {
            log("GPO with PDOL failed (SW=${sw(gpo)}), retrying empty PDOL")
            gpo = gpoWithLeRetry(isoDep, null, log)
        }
        if (gpo == null || !isOk(gpo)) {
            log("GPO failed (SW=${sw(gpo)})")
            return null
        }
        val gpoData = stripSw(gpo)

        // Some cards put track 2 straight in the GPO template.
        findTag(gpoData, 0x57)?.let {
            log("Track 2 found in GPO response")
            return parseTrack2(it)
        }

        val afl = getAfl(gpoData)
        if (afl == null) {
            log("No AFL in GPO response")
            return null
        }
        return readAflForTrack2(isoDep, afl, log)
    }

    /** GPO with 6Cxx handling: the card may demand a specific Le. */
    private fun gpoWithLeRetry(
        isoDep: IsoDep,
        pdol: ByteArray?,
        log: (String) -> Unit,
    ): ByteArray? {
        var cmd = buildGpo(pdol, 0x00)
        var resp = transceive(isoDep, cmd) ?: return null
        if (resp.size >= 2 && resp[resp.size - 2] == 0x6C.toByte()) {
            val le = resp[resp.size - 1].toInt() and 0xFF
            log("GPO asked for Le=$le, retrying")
            cmd = buildGpo(pdol, le)
            resp = transceive(isoDep, cmd) ?: return null
        }
        return resp
    }

    // ---------- APDU plumbing ----------

    private fun transceive(isoDep: IsoDep, cmd: ByteArray): ByteArray? =
        runCatching { isoDep.transceive(cmd) }.getOrNull()

    private fun isOk(resp: ByteArray): Boolean =
        resp.size >= 2 &&
            resp[resp.size - 2] == 0x90.toByte() &&
            resp[resp.size - 1] == 0x00.toByte()

    private fun stripSw(resp: ByteArray): ByteArray =
        if (resp.size >= 2) resp.copyOf(resp.size - 2) else ByteArray(0)

    private fun selectAid(aid: ByteArray): ByteArray {
        val lc = byteArrayOf(aid.size.toByte())
        return hex("00A40400") + lc + aid + hex("00")
    }

    // ---------- AFL / record reading ----------

    private fun getAfl(gpoData: ByteArray): ByteArray? {
        if (gpoData.isEmpty()) return null
        return when (gpoData[0].toInt() and 0xFF) {
            0x77 -> findTag(gpoData, 0x94) // template format
            0x80 -> if (gpoData.size > 4) gpoData.copyOfRange(4, gpoData.size) else null // primitive
            else -> null
        }
    }

    private fun readAflForTrack2(isoDep: IsoDep, afl: ByteArray, log: (String) -> Unit): CardData? {
        var i = 0
        var recordsRead = 0
        while (i + 4 <= afl.size) {
            val sfi = (afl[i].toInt() and 0xFF) shr 3
            val firstRec = afl[i + 1].toInt() and 0xFF
            val lastRec = afl[i + 2].toInt() and 0xFF
            for (rec in firstRec..lastRec) {
                if (sfi !in 1..30) continue
                val p2 = ((sfi shl 3) or 0x04).toByte()
                val cmd = byteArrayOf(0x00, 0xB2.toByte(), rec.toByte(), p2, 0x00)
                val resp = transceive(isoDep, cmd) ?: continue
                if (!isOk(resp)) continue
                recordsRead++
                findTag(stripSw(resp), 0x57)?.let {
                    log("Track 2 found in record SFI=$sfi rec=$rec")
                    return parseTrack2(it)
                }
            }
            i += 4
        }
        log("Read $recordsRead record(s), no track 2")
        return null
    }

    // ---------- TLV ----------

    /**
     * Linear BER-TLV scan for the first occurrence of [want] (single-byte tags
     * only here: 0x4F, 0x57, 0x94), recursing into constructed templates.
     */
    private fun findTag(data: ByteArray, want: Int): ByteArray? {
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val (tag, tagLen) = if (b0 and 0x1F == 0x1F) {
                if (i + 1 >= data.size) return null
                Pair((b0 shl 8) or (data[i + 1].toInt() and 0xFF), 2)
            } else {
                Pair(b0, 1)
            }
            var j = i + tagLen
            if (j >= data.size) return null
            val lb0 = data[j].toInt() and 0xFF
            val (len, lenLen) = if (lb0 and 0x80 == 0) {
                Pair(lb0, 1)
            } else {
                val n = lb0 and 0x7F
                if (n !in 1..2 || j + n >= data.size) return null
                var v = 0
                for (k in 1..n) v = (v shl 8) or (data[j + k].toInt() and 0xFF)
                Pair(v, 1 + n)
            }
            val vStart = j + lenLen
            val vEnd = (vStart + len).coerceAtMost(data.size)
            if (vEnd <= vStart) return null
            if (tag == want) return data.copyOfRange(vStart, vEnd)
            // Recurse into constructed objects (bit 6 set).
            if (b0 and 0x20 != 0) {
                findTag(data.copyOfRange(vStart, vEnd), want)?.let { return it }
            }
            i = vEnd
        }
        return null
    }

    // ---------- Track 2 ----------

    /**
     * Track 2 Equivalent Data (tag 0x57) is BCD/nibble-encoded per EMV:
     * each nibble is a digit, 0xD separates PAN from expiry (YYMM), 0xF pads.
     * Falls back to raw ASCII for non-compliant cards.
     */
    private fun parseTrack2(t2: ByteArray): CardData? {
        parseBcdTrack2(t2)?.let { return it }
        // Fallback: treat bytes as ASCII (old behaviour).
        val s = t2.toString(Charsets.US_ASCII)
        return parseTrack2String(s)
    }

    private fun parseBcdTrack2(t2: ByteArray): CardData? {
        val sb = StringBuilder(t2.size * 2)
        for (b in t2) {
            val hi = (b.toInt() ushr 4) and 0xF
            val lo = b.toInt() and 0xF
            for (n in intArrayOf(hi, lo)) {
                when {
                    n <= 9 -> sb.append('0' + n)
                    n == 0xD -> sb.append('D')
                    n == 0xF -> Unit // padding
                    else -> return null
                }
            }
        }
        return parseTrack2String(sb.toString())
    }

    private fun parseTrack2String(s: String): CardData? {
        val sep = s.indexOfFirst { it == 'D' || it == '=' }
        if (sep < 0) return null
        val pan = s.substring(0, sep).filter(Char::isDigit)
        if (pan.length !in 13..19) return null
        val rest = s.substring(sep + 1)
        if (rest.length < 4) return null
        val yy = rest.substring(0, 2).toIntOrNull() ?: return null
        val mm = rest.substring(2, 4).toIntOrNull() ?: return null
        if (mm !in 1..12) return null
        return CardData(pan = pan, expiryMonth = mm, expiryYear = 2000 + yy)
    }

    // ---------- GPO ----------

    /**
     * Builds GET PROCESSING OPTIONS. When the card's FCI advertises a PDOL
     * (tag 0x9F38), sends zero-filled PDOL data of the requested length;
     * otherwise falls back to the empty-PDOL command.
     */
    private fun buildGpo(pdol: ByteArray?, le: Int): ByteArray {
        if (pdol == null || pdol.isEmpty()) return hex("80A8000002830000") + byteArrayOf(le.toByte())
        var total = 0
        var i = 0
        while (i < pdol.size) {
            val b0 = pdol[i].toInt() and 0xFF
            i += if (b0 and 0x1F == 0x1F) 2 else 1 // tag
            if (i >= pdol.size) break
            total += pdol[i].toInt() and 0xFF // length byte
            i += 1
        }
        if (total <= 0 || total > 255) return hex("80A8000002830000") + byteArrayOf(le.toByte())
        val data = ByteArray(total) // zeros
        val inner = byteArrayOf(0x83.toByte(), total.toByte()) + data
        // Lc covers the data field only (83 len data) — the trailing Le is not counted.
        return hex("80A80000") + byteArrayOf(inner.size.toByte()) + inner + byteArrayOf(le.toByte())
    }

    /** Status word of a response as hex, or "no response". */
    private fun sw(resp: ByteArray?): String =
        if (resp == null || resp.size < 2) "no response"
        else "%02X%02X".format(resp[resp.size - 2], resp[resp.size - 1])

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02X".format(it) }

    /** Collects every occurrence of a single-byte tag, recursing into constructed templates. */
    private fun findAllTags(data: ByteArray, want: Int): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        collectTags(data, want, out)
        return out
    }

    private fun collectTags(data: ByteArray, want: Int, out: MutableList<ByteArray>) {
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val (tag, tagLen) = if (b0 and 0x1F == 0x1F) {
                if (i + 1 >= data.size) return
                Pair((b0 shl 8) or (data[i + 1].toInt() and 0xFF), 2)
            } else {
                Pair(b0, 1)
            }
            var j = i + tagLen
            if (j >= data.size) return
            val lb0 = data[j].toInt() and 0xFF
            val (len, lenLen) = if (lb0 and 0x80 == 0) {
                Pair(lb0, 1)
            } else {
                val n = lb0 and 0x7F
                if (n !in 1..2 || j + n >= data.size) return
                var v = 0
                for (k in 1..n) v = (v shl 8) or (data[j + k].toInt() and 0xFF)
                Pair(v, 1 + n)
            }
            val vStart = j + lenLen
            val vEnd = (vStart + len).coerceAtMost(data.size)
            if (vEnd <= vStart) return
            if (tag == want) out += data.copyOfRange(vStart, vEnd)
            if (b0 and 0x20 != 0) {
                collectTags(data.copyOfRange(vStart, vEnd), want, out)
            }
            i = vEnd
        }
    }

    // ---------- hex helpers ----------

    private fun hex(s: String): ByteArray {
        val clean = s.replace(" ", "")
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
