package io.creies.keel.core.format

import io.creies.keel.region.CHILE
import io.creies.keel.region.InRegion
import io.creies.keel.region.MEXICO
import io.creies.keel.region.PERU
import io.creies.keel.region.SPAIN
import io.creies.keel.transactions.domain.taxOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The same cases as `web/src/shared/lib/money.test.ts`. */
class RegionFormatTest {
    @get:Rule val region = InRegion()

    private fun plain(s: String) = s.replace('\u00a0', ' ')

    @Test
    fun `each country writes its numbers`() {
        region.move(MEXICO)
        assertEquals("$ 1,250,000.50", plain(format(125_000_050)))
        assertEquals("1,250.5", formatInput("1250.5"))
        assertEquals(1_250_50L, parseAmount("1,250.5"))
        assertEquals("1250.50", parsePasted("1.250,50"))
        assertEquals("4.3 %", plain(percentOf(43, 1_000)))
        assertEquals("7171.96", parseDecimal("7,171.96"))
        region.move(SPAIN)
        assertEquals("€ 1 250 000,50", plain(format(125_000_050)))
        assertEquals(1_250_50L, parseAmount("1\u00a0250,5"))
        for (v in listOf(1L, -2_500_050, 9_007_199_254_740_991)) assertEquals(v, parseAmount(toInput(v)))
    }

    @Test
    fun `where there are no cents they are neither shown nor asked for`() {
        region.move(CHILE)
        assertEquals("$ 1.251", plain(format(1_250_50)))
        assertEquals("$ 0", plain(format(-49)))
        assertEquals("15.000", formatInput("15000,75", places = placesOf(Currency.CLP)))
        assertEquals(1_251_00L, roundIn(1_250_50, Currency.CLP))
        assertEquals(1_250_50L, roundIn(1_250_50, Currency.USD))
    }

    @Test
    fun `a sign alone is of the main currency, and the others say which one they are`() {
        assertEquals(listOf("$", "US$", "€", "MXN"), listOf(Currency.COP, Currency.USD, Currency.EUR, Currency.MXN).map { it.symbol })
        region.move(MEXICO)
        assertEquals(listOf("COP", "US$", "€", "$"), listOf(Currency.COP, Currency.USD, Currency.EUR, Currency.MXN).map { it.symbol })
    }

    @Test
    fun `the main one goes by its first name`() {
        assertEquals(listOf("pesos", "dólares", "pesos mexicanos"), listOf(Currency.COP, Currency.USD, Currency.MXN).map { it.inWords })
        assertEquals("Peso colombiano (COP)", Currency.COP.fullLabel)
        assertEquals("del dólar, el euro", "${Currency.USD.ofUnit}, ${Currency.EUR.theUnit}")
        assertEquals("de la libra", Currency.GBP.ofUnit.take(11))
        region.move(MEXICO)
        assertEquals(listOf("pesos colombianos", "pesos"), listOf(Currency.COP, Currency.MXN).map { it.inWords })
        assertEquals(listOf(Currency.MXN, Currency.USD, Currency.COP), sorted(listOf(Currency.COP, Currency.USD, Currency.MXN, Currency.USD)))
    }

    @Test
    fun `the day is the one of the zone`() {
        assertEquals("2027-03-15", dayOf(1_805_166_000))
        region.move(SPAIN)
        assertEquals("2027-03-16", dayOf(1_805_166_000))
    }

    @Test
    fun `the tax is the one of each person`() {
        assertTrue(isTaxed(Currency.COP))
        assertEquals("4x1000", taxName())
        region.move(PERU)
        assertFalse(isTaxed(Currency.COP))
        assertEquals("ITF", taxName())
        assertEquals(listOf(500_00L, 1), listOf(100_000_00L, 1_00).map(::taxOf))
        region.move(CHILE)
        assertFalse(isTaxed(Currency.CLP))
        assertEquals(0L, taxOf(100_000_00))
    }
}
