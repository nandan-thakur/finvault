package app.finman.ui.fresh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for the "password last updated" date helpers used by
 * BankEditScreenFresh: strict DD/MM/YYYY parsing and round-trip formatting.
 * These pin the semantics the form relies on: a user-editable date that
 * defaults to today and only accepts real calendar dates.
 */
class BankDateFormatTest {

    @Test
    fun parse_acceptsRealDates_andFormatsBack() {
        val t = parseBankDate("15/03/2026")
        assertEquals("15/03/2026", formatBankDate(t!!))
        assertEquals("01/01/2000", formatBankDate(parseBankDate("01/01/2000")!!))
        // Leap day on a leap year is real.
        assertEquals("29/02/2024", formatBankDate(parseBankDate("29/02/2024")!!))
    }

    @Test
    fun parse_rejectsImpossibleDates() {
        // Strict (non-lenient) parsing: no month 13, no 31 Feb, no leap day
        // on a non-leap year.
        assertNull(parseBankDate("13/13/2026"))
        assertNull(parseBankDate("31/02/2026"))
        assertNull(parseBankDate("29/02/2025"))
        assertNull(parseBankDate("00/01/2026"))
    }

    @Test
    fun parse_rejectsGarbage_andWrongShapes() {
        assertNull(parseBankDate(""))
        assertNull(parseBankDate("not a date"))
        assertNull(parseBankDate("2026-03-15"))
        assertNull(parseBankDate("3/15/2026"))
        assertNull(parseBankDate("15032026"))
    }

    @Test
    fun parse_trimsWhitespace() {
        assertEquals("15/03/2026", formatBankDate(parseBankDate("  15/03/2026  ")!!))
    }
}
