package io.creies.keel.investments

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.formatInput
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.parsePasted
import io.creies.keel.core.format.percentOf
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.unitsFor
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.AssetPrice
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtInterest
import io.creies.keel.investments.domain.CdtReading
import io.creies.keel.investments.domain.CdtStatus
import io.creies.keel.investments.domain.CdtTerms
import io.creies.keel.investments.domain.HolderForm
import io.creies.keel.investments.domain.HolderReading
import io.creies.keel.investments.domain.Operation
import io.creies.keel.investments.domain.OperationForm
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.OperationReading
import io.creies.keel.investments.domain.Payout
import io.creies.keel.investments.domain.PriceSource
import io.creies.keel.investments.domain.formOf
import io.creies.keel.investments.domain.priceOn
import io.creies.keel.investments.domain.tidy
import io.creies.keel.transactions.account
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun plain(s: String) = s.replace('\u00a0', ' ')

/** The same cases as `web/src/investments/model.test.ts`, and those of the forms. */
class InvestmentsTest {
    private val prices = listOf(AssetPrice("2027-03-10", "100", PriceSource.Official))
    private fun detail(kind: AssetKind) = AssetDetail(
        Asset("a", "p", "Fund", kind, Currency.COP, version = 1, units = "0", stale = false, value = 0, cost = 0, unrealized = 0, realized = 0, dividends = 0, gain = 0),
        emptyList(), prices,
    )

    @Test
    fun `a price that is too old does not suggest units`() {
        assertEquals("100", priceOn(prices, "2027-03-12")?.price)
        assertNull(priceOn(prices, "2027-03-09"))
        assertNull(priceOn(prices, "2027-03-18"))
    }

    @Test
    fun `calculates like the server`() {
        assertEquals("42.63158077", unitsFor(100_000_00, "2345.678912"))
        assertEquals("2.345,67891212", formatInput("2345,678912123", places = 8))
        assertEquals("12.5", parseDecimal("12,50"))
        assertEquals("12", parseDecimal("12,"))
        assertNull(parseDecimal(",5"))
    }

    @Test
    fun `without units they come from the published price, only in a fund`() {
        val form = OperationForm("2027-03-11", "1.000")
        val fund = OperationReading(form, OperationKind.Buy, detail(AssetKind.Fund))
        assertEquals("10", fund.count)
        assertTrue(fund.isReady)
        assertEquals(Operation("o", 0, "2027-03-11", OperationKind.Buy, "10", 100_000, 0), fund.operation("o", 0))
        assertNotNull(OperationReading(form, OperationKind.Buy, detail(AssetKind.Stock)).unitsError)
        assertEquals("0", OperationReading(form, OperationKind.Dividend, detail(AssetKind.Stock)).count)
        // What was typed and cannot be read is never replaced by what was calculated.
        assertNotNull(OperationReading(form.copy(units = "x"), OperationKind.Buy, detail(AssetKind.Fund)).unitsError)
        assertNotNull(OperationReading(form.copy(fx = "0"), OperationKind.Buy, detail(AssetKind.Fund)).fxError)
    }

    @Test
    fun `a renewal starts where the previous one ended and lasts the same`() {
        val terms = CdtTerms(100_000, "9.5", "2027-01-01", "2027-07-01", "365", Payout.Maturity, "4")
        val c = Cdt("c", "p", "CDT", terms, 1, CdtStatus.Matured, 104_000, CdtInterest(4_200, 4_000), 104_000, emptyList(), received = emptyList())
        val form = formOf(c, renewing = true, account = null, today = "2027-07-05")
        assertEquals(listOf("2027-07-01", "2027-12-29", "1.040", "9,5"), listOf(form.opened, form.maturity, form.principal, form.annual))
        val holder = HolderReading(HolderForm(), emptyList())
        assertTrue(CdtReading(form, isNew = false, renewing = true, holder).isReady)
        assertNotNull(CdtReading(form.copy(principal = "2.000"), isNew = false, renewing = true, holder).capitalError)
        // For a new one, its account is needed too.
        assertFalse(CdtReading(form, isNew = true, renewing = false, holder).isReady)
        assertEquals(terms, CdtReading(formOf(c, renewing = false, account = null, today = "2027-07-05"), isNew = false, renewing = false, holder).terms())
    }

    @Test
    fun `the name of a fund is the one the user knows`() {
        assertEquals("ACCIONES GLOBALES", tidy("FONDO DE INVERSIÓN COLECTIVA ABIERTO CON PACTO DE PERMANENCIA ACCIONES GLOBALES"))
        assertEquals("Renta", tidy("Renta"))
    }

    @Test
    fun `units and prices are exact`() {
        assertEquals("7171.96", parseDecimal("7.171,96"))
        assertEquals("0.00000001", parseDecimal("0,00000001"))
        assertEquals("0", parseDecimal("0,0"))
        for (text in listOf("", "x", "1,123456789", "12345678901")) assertNull(text, parseDecimal(text))
        assertEquals("7.171,96", formatDecimal("7171.96"))
        assertEquals("100", formatDecimal("100"))
        assertEquals("3", unitsFor(30_000, "100"))
        assertEquals("0.33333333", unitsFor(100, "3"))
        assertEquals(10_000, priceOf(30_000, "3"))
        assertEquals(0, priceOf(30_000, "0"))
        assertEquals(listOf("4,3 %", "\u22120,5 %", ""), listOf(percentOf(43, 1000), percentOf(-5, 1000), percentOf(5, 0)).map(::plain))
        assertEquals("1.234,5678", formatInput("1234,5678", places = 8))
        assertEquals("1234,5678", parsePasted("1,234.5678", places = 8))
        assertEquals("1.234", parsePasted("1.234", places = 8))
    }
}
