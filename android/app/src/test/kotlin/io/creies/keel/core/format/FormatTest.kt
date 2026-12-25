package io.creies.keel.core.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    private fun plain(s: String) = s.replace('\u00a0', ' ')

    @Test
    fun `formats pesos with thousands, and cents only if there are any`() {
        assertEquals("$ 1.250.000", plain(format(125_000_000)))
        assertEquals("−$ 0,24", plain(format(-24)))
        assertEquals("US$ 177,41", plain(format(17_741, Currency.USD)))
        assertEquals("+$ 1.000", plain(format(100_000, signed = true)))
        assertEquals("$ 0", plain(format(0, signed = true)))
    }

    @Test
    fun `tidies while typing`() {
        assertEquals("1.250.000", formatInput("1250000"))
        assertEquals("12", formatInput("0012"))
        assertEquals("0", formatInput("00"))
        assertEquals("12,34", formatInput("12,345"))
        assertEquals("0,5", formatInput(",5"))
        assertEquals("125", formatInput("1.25"))
        assertEquals("500", formatInput("-500"))
        assertEquals("-500", formatInput("-500", signed = true))
        assertEquals("", formatInput("abc"))
    }

    @Test
    fun `reads exact cents`() {
        assertEquals(125_000_000L, parseAmount("1.250.000"))
        assertEquals(10L, parseAmount("0,1"))
        assertEquals(1_200L, parseAmount("12,"))
        assertEquals(-5L, parseAmount("-0,05"))
        assertNull(parseAmount(""))
        assertNull(parseAmount("99.999.999.999.999.999"))
    }

    @Test
    fun `recognizes the decimal point when pasting`() {
        assertEquals("$ 1250,50", parsePasted("$ 1,250.50"))
        assertEquals("1.250.000", parsePasted("1.250.000"))
        assertEquals("1.250", parsePasted("1.250"))
    }

    @Test
    fun `round trip through the field`() {
        for (v in listOf(1L, 10, 100, 2_500_050, -2_500_050, 9_007_199_254_740_991)) assertEquals(v, parseAmount(toInput(v)))
    }

    @Test
    fun `converts at an official rate`() {
        assertEquals(400_000_00L, toPesos(100_00, "4000"))
        assertEquals(100_00L, fromPesos(400_000_00, "4000"))
        assertEquals(0L, fromPesos(400_000_00, "0"))
    }

    @Test
    fun `says what the assistant spent`() {
        assertEquals("0,00 USD", usd(0))
        assertEquals("menos de 0,01 USD", usd(9_999))
        assertEquals("1.250,50 USD", usd(1_250_500_000))
    }

    @Test
    fun `names the days`() {
        assertEquals("Hoy", dayName("2027-03-15", "2027-03-15"))
        assertEquals("Ayer", dayName("2027-02-28", "2027-03-01"))
        assertEquals("miércoles, 10 de marzo", dayName("2027-03-10", "2027-03-15"))
        assertEquals("31 de diciembre de 2026", dayName("2026-12-31", "2027-03-15"))
        assertEquals("1 sep 2026", shortDate("2026-09-01"))
        // 10 at night in Bogotá: the next day already in Greenwich.
        assertEquals("2027-03-15", dayOf(1_805_166_000))
        assertEquals("10:00 p. m.", timeOf(1_805_166_000))
    }

    @Test
    fun `identifiers start with the time`() {
        val id = newId(0x0190_0000_0001)
        assertTrue(id, Regex("01900000-0001-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}").matches(id))
        assertTrue(newId(1_000) < newId(2_000))
    }
}
