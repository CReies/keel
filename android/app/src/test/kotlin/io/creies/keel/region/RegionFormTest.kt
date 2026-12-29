package io.creies.keel.region

import io.creies.keel.core.format.COLOMBIA
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.TransactionTax
import io.creies.keel.region.domain.CountryOption
import io.creies.keel.region.domain.RegionReading
import io.creies.keel.region.domain.allZones
import io.creies.keel.region.domain.countryName
import io.creies.keel.region.domain.formOf
import io.creies.keel.region.domain.of
import io.creies.keel.region.domain.proposalText
import io.creies.keel.region.domain.summaryOf
import io.creies.keel.region.domain.zoneName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The same cases as `web/src/features/region/model/region.test.ts`. */
class RegionFormTest {
    @get:Rule val region = InRegion()

    private val colombia = COLOMBIA.region
    private val countries = listOf(colombia, MEXICO, CHILE, PERU).map { CountryOption(it, listOf(it.zone)) }

    @Test
    fun `choosing a country fills in the rest`() {
        val form = formOf(colombia)
        assertEquals("0,4", form.percent)
        assertEquals(MEXICO, RegionReading(form.of("MX", countries)).region())
        assertEquals(colombia, RegionReading(form).region())
    }

    @Test
    fun `out of the list what there was stays, without the tax`() {
        val other = RegionReading(formOf(colombia).of(null, countries)).region()
        assertEquals(colombia.copy(country = null, tax = null), other)
    }

    @Test
    fun `the tax needs a name and a percentage`() {
        val form = formOf(colombia)
        assertEquals("Escribe cómo se llama.", RegionReading(form.copy(taxName = " ")).nameError)
        for (wrong in listOf("", "0", "101", "x")) assertEquals("Escribe un porcentaje, como 0,4.", RegionReading(form.copy(percent = wrong)).percentError)
        assertTrue(RegionReading(form.copy(taxed = false, taxName = "", percent = "")).isReady)
        assertFalse(RegionReading(form.copy(percent = "")).isReady)
        assertEquals(TransactionTax("Sello", "1.2"), RegionReading(form.copy(taxName = " Sello ", percent = "1,2")).region().tax)
    }

    @Test
    fun `names places in Spanish`() {
        assertEquals(listOf("México", "Estados Unidos", "Otro país"), listOf("MX", "US", null).map(::countryName))
        assertEquals(listOf("Bogotá", "Santo Domingo", "Buenos Aires"), listOf("America/Bogota", "America/Santo_Domingo", "America/Argentina/Buenos_Aires").map(::zoneName))
        assertTrue("America/Bogota" in allZones())
        assertNull(allZones().find { it.startsWith("Etc/GMT") })
    }

    @Test
    fun `sums up where someone is`() {
        assertEquals("Colombia, pesos", summaryOf(colombia))
        assertEquals("Chile, peso chileno, con la hora de Santiago.", proposalText(CHILE))
        assertEquals("Dólar estadounidense, con la hora de Lima.", proposalText(PERU.copy(country = null, currency = Currency.USD)))
    }
}
