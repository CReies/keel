package io.creies.keel

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.budgets.domain.AverageExpense
import io.creies.keel.budgets.domain.BudgetLine
import io.creies.keel.budgets.domain.averageOf
import io.creies.keel.budgets.domain.perDay
import io.creies.keel.budgets.domain.sortLines
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.formatInput
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.parsePasted
import io.creies.keel.core.format.percentOf
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.unitsFor
import io.creies.keel.core.network.json
import io.creies.keel.goals.domain.GoalForm
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.GoalReading
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.goals.domain.Share
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.draftOf
import io.creies.keel.goals.domain.monthsText
import io.creies.keel.goals.domain.readShare
import io.creies.keel.goals.domain.readShares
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
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanMoney
import io.creies.keel.loans.domain.MoneyForm
import io.creies.keel.loans.domain.MoneyReading
import io.creies.keel.loans.domain.Source
import io.creies.keel.loans.domain.groupsOf
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.Entry
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun plain(s: String) = s.replace('\u00a0', ' ')

/** The same cases as the models of goals, budgets and investments in the web, and those of the app. */
class PlansTest {
    @Test
    fun `a share is read as an amount or as a percentage`() {
        assertEquals(Share.Fixed(125_000_050), readShare(ShareDraft(text = "1.250.000,5")).share)
        assertEquals(Share.Part("33.3333"), readShare(ShareDraft(true, "33,3333")).share)
        assertEquals(Share.Part("100"), readShare(ShareDraft(true, "100")).share)
        for (text in listOf("", " ", "0", "0,00")) readShare(ShareDraft(text = text)).let { assertTrue(it.isReadable && it.share == null) }
        for (text in listOf("100,1", "101", "1,23456", "x", "-5")) assertFalse(text, readShare(ShareDraft(true, text)).isReadable)
        assertFalse(readShare(ShareDraft(text = "-5")).isReadable)
    }

    @Test
    fun `what cannot be read stops everything, and what is empty is left out`() {
        assertEquals(listOf(GoalShare("a", Share.Fixed(1000))), readShares(mapOf("a" to ShareDraft(text = "10"), "b" to ShareDraft(true, ""))))
        assertNull(readShares(mapOf("a" to ShareDraft(text = "10"), "b" to ShareDraft(true, "200"))))
    }

    @Test
    fun `a saved share comes back to the form as it was`() {
        for (s in listOf(Share.Fixed(125_000_050), Share.Part("12.5"))) assertEquals(s, readShare(draftOf(s)).share)
    }

    @Test
    fun `what is sent has the shape of the API`() {
        val shares = listOf(GoalShare("a", Share.Fixed(5)), GoalShare("b", Share.Part("2.5")))
        assertEquals(
            """[{"account_id":"a","share":{"by":"amount","amount":5}},{"account_id":"b","share":{"by":"percent","percent":"2.5"}}]""",
            json.encodeToString(ListSerializer(GoalShare.serializer()), shares),
        )
        assertEquals("""{"source":"existing","transaction_id":"x"}""", json.encodeToString(Purchase.serializer(), Purchase.Existing("x")))
        assertEquals(
            """{"source":"new","transaction_id":"x","account_id":"a","charges_gmf":true,"repeated":false}""",
            json.encodeToString(LoanMoney.serializer(), LoanMoney.New("x", "a", chargesGmf = true, repeated = false)),
        )
    }

    @Test
    fun `months in words`() {
        assertEquals(listOf("0 meses", "0,5 meses", "1 mes", "2,5 meses", "12 meses"), listOf(0L, 5L, 10L, 25L, 120L).map(::monthsText))
    }

    @Test
    fun `an emergency fund proposes what its months cost until something is typed`() {
        val form = GoalForm(kind = GoalKind.Emergency, months = 3)
        val read = GoalReading(form, 1_000_033)
        assertEquals("30.001", read.target)
        assertTrue(read.isReady)
        assertEquals("Fondo de emergencia", read.data().name)
        assertEquals(3, read.data().months)
        assertEquals("5", GoalReading(form.copy(target = "5"), 1_000_033).target)
        assertNotNull(GoalReading(form, null).targetError)
        val saving = GoalReading(GoalForm(name = " Trip ", target = "100"), 1_000_033).data()
        assertEquals("Trip" to null, saving.name to saving.months)
        assertNotNull(GoalReading(GoalForm(target = "100"), null).nameError)
    }

    private fun category(id: String, name: String, parent: String? = null) = Category(id, name, CategoryKind.Expense, parent, archived = false, system = false)
    private val categories = listOf(category("h", "Home"), category("l", "Light", "h"), category("a", "Water", "h"), category("c", "Food"))

    @Test
    fun `the average of a category includes its subcategories and not another currency`() {
        fun of(id: String?, monthly: Long, currency: Currency = Currency.COP) = AverageExpense(currency, id, monthly)
        val averages = listOf(of("h", 10), of("l", 20), of("a", 30), of("c", 40), of(null, 50), of("l", 60, Currency.USD))
        assertEquals(60, averageOf("h", Currency.COP, averages, categories))
        assertEquals(20, averageOf("l", Currency.COP, averages, categories))
        assertEquals(60, averageOf("h", Currency.USD, averages, categories))
    }

    @Test
    fun `each subcategory goes under its parent`() {
        fun line(id: String, inside: Boolean = false) = BudgetLine(id, 1, 0, inside)
        assertEquals(listOf("Food", "Home", "Light", "Water"), sortLines(listOf(line("l", true), line("h"), line("c"), line("a", true)), categories).map { it.name })
    }

    @Test
    fun `a day never offers more than what is left`() {
        assertEquals(listOf(3_333_300L, 0L, 0L), listOf(perDay(10_000_000, 3), perDay(-1, 3), perDay(100, 0)))
    }

    private fun loan(name: String, direction: LoanDirection, owed: Long, repaid: Long = 0, currency: Currency = Currency.COP, archived: Boolean = false) =
        Loan(name, 1, name, direction, currency, archived, owed = owed, repaid = repaid, interest = 0, movements = emptyList(), untouched = true)

    @Test
    fun `loans are grouped by who owes and by currency`() {
        val list = listOf(
            loan("a", LoanDirection.Borrowed, 5), loan("b", LoanDirection.Lent, 5), loan("c", LoanDirection.Borrowed, 5, currency = Currency.USD), loan("d", LoanDirection.Borrowed, 0, archived = true),
        )
        assertEquals(listOf("Me deben", "Debo", "Debo en dólares"), groupsOf(list).map { it.title })
        // Paying more than what was owed does not lower what it was.
        assertEquals(30, loan("x", LoanDirection.Borrowed, -10, 30).total)
    }

    @Test
    fun `the money of a loan comes from an account or from a movement that already exists`() {
        fun account(id: String, kind: AccountKind, currency: Currency = Currency.COP) = Account(id, id, kind, currency = currency, chargesGmf = true, archived = false, balance = 0, value = 0)
        val accounts = listOf(account("card", AccountKind.Card), account("bank", AccountKind.Bank), account("usd", AccountKind.Bank, Currency.USD))
        val new = MoneyReading(MoneyForm(id = "m"), accounts, Currency.COP)
        assertEquals(listOf("bank"), new.options.map { it.id })
        assertEquals(LoanMoney.New("m", "bank", chargesGmf = true, repeated = false), new.money)
        assertNull(MoneyReading(MoneyForm(source = Source.None), accounts, Currency.COP).money)
        assertNotNull(MoneyReading(MoneyForm(source = Source.Existing), accounts, Currency.COP).error)
        val movement = Transaction("t", "2026-12-01", TransactionKind.Expense, "", "", emptyList(), 1, entries = listOf(Entry("bank", -700)))
        val existing = MoneyReading(MoneyForm(source = Source.Existing, movement = movement), accounts, Currency.COP)
        assertEquals(LoanMoney.Existing("t") to 700L, existing.money to existing.moved)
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
}
