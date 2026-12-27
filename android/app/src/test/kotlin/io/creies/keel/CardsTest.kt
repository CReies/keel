package io.creies.keel

import io.creies.keel.cards.domain.Bill
import io.creies.keel.cards.domain.Breakdown
import io.creies.keel.cards.domain.CardCutoff
import io.creies.keel.cards.domain.CardProgress
import io.creies.keel.cards.domain.CardRates
import io.creies.keel.cards.domain.CardSettings
import io.creies.keel.cards.domain.CardStatus
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.CardTerms
import io.creies.keel.cards.domain.CardView
import io.creies.keel.cards.domain.DatedRate
import io.creies.keel.cards.domain.DueRule
import io.creies.keel.cards.domain.LaterCutoff
import io.creies.keel.cards.domain.MissingRate
import io.creies.keel.cards.domain.PaymentRule
import io.creies.keel.cards.domain.PendingPurchase
import io.creies.keel.cards.domain.RateForm
import io.creies.keel.cards.domain.SettingsForm
import io.creies.keel.cards.domain.SettingsReading
import io.creies.keel.cards.domain.breakdownLines
import io.creies.keel.cards.domain.cutsOf
import io.creies.keel.cards.domain.formOf
import io.creies.keel.cards.domain.missingText
import io.creies.keel.cards.domain.percentLeft
import io.creies.keel.cards.domain.rateText
import io.creies.keel.cards.domain.totalsOf
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.json
import io.creies.keel.installments.domain.currentViews
import io.creies.keel.installments.domain.installmentsOf
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun card(name: String, limit: Long, available: Long, minimum: Long = 0, due: String? = null, currency: Currency = Currency.COP) =
    CardSummary(name, name, currency, limit - available, CardStatus("1234", limit, available, minimum, due, false, "2027-01-10"))

private val NOTHING = Breakdown(0, 0, 0, 0, 0, 0, 0, 0)
private fun bill(cutoff: String, minimum: Long) = Bill(cutoff, cutoff, minimum, minimum, NOTHING)

/** The same cases as `web/src/cards/model.test.ts`, and those of the app. */
class CardsTest {
    @Test
    fun `reads both cached purchases and the new details from the server`() {
        val fields = """"transaction_id":"a","description":"Chair","date":"2027-01-05","amount":1200,"installments":12,"installments_left":4,"installment":100,"pending":400"""
        val old = json.decodeFromString(PendingPurchase.serializer(), "{$fields}")
        assertEquals(0L, old.interest)
        assertEquals(0L, old.billed)
        assertNull(old.ends)
        assertFalse(old.withInterest)
        val fresh = json.decodeFromString(PendingPurchase.serializer(), """{$fields,"with_interest":true,"interest":7,"billed":100,"ends":"2027-12-10"}""")
        assertEquals(old.copy(withInterest = true, interest = 7, billed = 100, ends = "2027-12-10"), fresh)
    }

    @Test
    fun `groups upcoming installments and unpaid balances separately per currency`() {
        val p = PendingPurchase("p", "Chair", "2027-01-05", 1200, 12, 4, 100, 400, interest = 9)
        fun view(currency: Currency, vararg purchases: PendingPurchase) = CardView(
            card(currency.name, 2000, 0, currency = currency),
            detail = CardProgress(emptyList(), bill("next", 50), emptyList(), purchases.toList()),
        )
        val cop = view(Currency.COP, p, p.copy(transactionId = "single", installments = 1), p.copy(transactionId = "last", installmentsLeft = 0, billed = 100, pending = 100))
        val usd = view(Currency.USD, p.copy(installment = 7, pending = 28))
        val l = Loan("a", 1, "Desk", LoanDirection.Borrowed, Currency.COP, false, owed = 1000, repaid = 0, interest = 0, movements = emptyList(), untouched = false, installment = 250)
        val loans = listOf(l, l.copy(installment = null, owed = 30), l.copy(owed = 90), l.copy(archived = true), l.copy(owed = 0), l.copy(direction = LoanDirection.Lent))
        val groups = installmentsOf(listOf(cop, usd), loans)
        assertEquals(listOf(Currency.COP, Currency.USD), groups.map { it.currency })
        assertEquals(listOf(440L, 7L), groups.map { it.monthly })
        assertEquals(listOf(1620L, 28L), groups.map { it.pending })
        assertEquals(listOf("p", "last"), groups.first().purchases.map { it.purchase.transactionId })
        assertEquals(3, groups.first().loans.size)
        assertEquals(30L, installmentsOf(emptyList(), listOf(loans[1])).single().pending)
        assertTrue(installmentsOf(emptyList(), loans.drop(3)).isEmpty())
    }

    @Test
    fun `ignores removed and unconfigured cards but waits for missing details`() {
        val card = card("active", 800, 120)
        val unknown = CardSummary("new", "New", Currency.COP, 20)
        val view = CardView(card, detail = CardProgress(emptyList(), bill("next", 50), emptyList(), emptyList()))
        assertNull(currentViews(listOf(card), emptyMap()))
        assertNull(currentViews(listOf(card), mapOf("active" to CardView(card))))
        assertEquals(listOf(view), currentViews(listOf(card, unknown), mapOf("active" to view, "old" to view, "new" to view)))
    }

    @Test
    fun `adds up the limits of every card, without mixing currencies`() {
        val unknown = CardSummary("x", "x", Currency.COP, 500)
        val list = listOf(card("a", 800, 565, 155, "2027-03-20"), card("b", 500, 451, 48, "2027-03-12"), unknown, card("c", 90, 90, currency = Currency.USD))
        val (cop, usd) = totalsOf(list)
        assertEquals(listOf(1300L, 1016L, 203L), listOf(cop.limit, cop.available, cop.minimum))
        assertEquals("2027-03-12", cop.due)
        assertEquals(listOf(unknown), cop.pending)
        assertEquals(90L, usd.limit)
        assertNull(usd.due)
    }

    @Test
    fun `the percentage left never claims full or empty when it is not`() {
        assertEquals(listOf(99, 1, 100, 0, 0), listOf(percentLeft(999, 1000), percentLeft(1, 1000), percentLeft(1000, 1000), percentLeft(0, 1000), percentLeft(5, 0)))
    }

    @Test
    fun `the breakdown adds up to the minimum and hides what is zero`() {
        val lines = breakdownLines(Breakdown(single = 850, installments = 700, advances = 0, interest = 5, lateInterest = 0, fees = 0, previous = 0, credit = 55))
        assertEquals(listOf(850L, 700L, 5L, -55L), lines.map { it.second })
        assertEquals(1500L, lines.sumOf { it.second })
    }

    @Test
    fun `says which rates are missing`() {
        assertNull(missingText(emptyList()))
        assertTrue(missingText(listOf(MissingRate.Purchase, MissingRate.Late))!!.contains("la tasa de compras y la tasa de mora"))
        assertEquals("25,5\u00a0% EA", rateText("25.5"))
    }

    @Test
    fun `the chart goes from the oldest cutoff to the last one, with what the bank charged`() {
        val progress = CardProgress(
            closed = List(20) { CardCutoff(bill("closed %02d".format(it), it.toLong()), unrecorded = 0) },
            next = bill("next", 50), later = listOf(LaterCutoff("later", 40, 2)), purchases = emptyList(),
        )
        val cuts = cutsOf(progress)
        assertEquals(14, cuts.size)
        assertEquals("closed 11", cuts.first().cutoff)
        assertEquals(listOf("closed 00", "next", "later"), cuts.takeLast(3).map { it.cutoff })
        assertEquals(50L, cuts[12].minimum)
    }

    @Test
    fun `configuring keeps the rules of the bank that are not shown`() {
        val terms = CardTerms(15, false, PaymentRule(DueRule.DaysAfter, 20), 12_000_00, "daily", true, true, "oldest_purchase", true, 50)
        val rates = CardRates(purchase = listOf(DatedRate("2026-05-01", "26.1"), DatedRate("2000-01-01", "25.5")), advance = listOf(DatedRate("2000-01-01", "28")))
        val before = CardSettings(3, 5_000_000_00, "1234", terms, rates)
        val form = formOf(before)
        assertEquals(listOf("25,5", "26,1"), form.purchase.map { it.annual })
        // Without touching anything, the same goes back.
        val same = SettingsReading(form, before).input()
        assertEquals(before.copy(rates = rates.copy(purchase = rates.purchase.asReversed())), same)
        val changed = SettingsReading(form.copy(cutoff = "31", fee = "", limit = "6.000.000"), before).input()
        assertEquals(terms.copy(cutoffDay = 31, monthlyFee = 0), changed.terms)
        assertEquals(6_000_000_00L, changed.limit)
        assertEquals(3L, changed.version)
    }

    @Test
    fun `a new card says what is missing`() {
        val empty = SettingsReading(SettingsForm(), null)
        assertFalse(empty.isReady)
        assertNotNull(empty.limitError)
        val form = SettingsForm(limit = "1.000", cutoff = "15", payment = "40", purchase = listOf(RateForm("2000-01-01", "mucho")))
        assertNotNull(SettingsReading(form, null).paymentError)
        val after = form.copy(rule = DueRule.DaysAfter)
        assertNull(SettingsReading(after, null).paymentError)
        assertFalse(SettingsReading(after, null).isReady)
        assertFalse(SettingsReading(after.copy(purchase = emptyList(), last4 = "12"), null).isReady)
        val ready = SettingsReading(after.copy(purchase = emptyList()), null)
        assertTrue(ready.isReady)
        assertEquals(CardTerms(15, true, PaymentRule(DueRule.DaysAfter, 40)), ready.input().terms)
        assertEquals(0L, ready.input().version)
    }

    @Test
    fun `reads what the server answers and sends the terms whole`() {
        val view = json.decodeFromString(CardView.serializer(), """{"summary":{"account_id":"c","name":"Card","currency":"COP","debt":0,"status":null},"settings":null,"detail":null}""")
        assertNull(view.summary.status)
        val sent = json.encodeToString(CardTerms.serializer(), CardTerms(15, payment = PaymentRule(DueRule.DayOfMonth, 5)))
        listOf("cutoff_day", "includes_cutoff_day", "monthly_fee", "interest_method", "excess", "alternative_percent", "\"day_of_month\"").forEach { assertTrue(it, sent.contains(it)) }
    }
}
