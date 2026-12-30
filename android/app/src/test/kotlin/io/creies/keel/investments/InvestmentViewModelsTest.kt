package io.creies.keel.investments

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtChange
import io.creies.keel.investments.domain.CdtInterest
import io.creies.keel.investments.domain.CdtReceipt
import io.creies.keel.investments.domain.CdtStatus
import io.creies.keel.investments.domain.CdtTerms
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.investments.domain.Fund
import io.creies.keel.investments.domain.InvestmentAccount
import io.creies.keel.investments.domain.Operation
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.Payout
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.investments.ui.asset.AssetWriter
import io.creies.keel.investments.ui.asset.EditAssetViewModel
import io.creies.keel.investments.ui.asset.FundSearchViewModel
import io.creies.keel.investments.ui.asset.OperateViewModel
import io.creies.keel.investments.ui.asset.OperationWriter
import io.creies.keel.investments.ui.cdt.EditCdtViewModel
import io.creies.keel.investments.ui.cdt.ReceiveCdtViewModel
import io.creies.keel.investments.ui.prices.CorrectCashViewModel
import io.creies.keel.navigation.Place
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.asTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InvestmentViewModelsTest {
    @get:Rule
    val fake = FakeTools()
    private val terms = CdtTerms(100_000, "9.5", "2027-01-01", "2027-07-01", "365", Payout.Maturity, "4")
    private val cdt = Cdt("c", "p", "CDT", terms, 1, CdtStatus.Matured, 104_000, CdtInterest(4_200, 4_000), 104_000, emptyList(), received = emptyList())
    private val held = InvestmentAccount("p", "Broker", Currency.COP, value = 0, cash = 50_00, gain = 0, cdts = listOf(cdt), assets = emptyList())
    private val portfolio = MutableStateFlow<Portfolio?>(Portfolio(listOf(held), emptyList(), emptyList()))
    private val bank = account("bank", gmf = true)
    private val accounts = MutableStateFlow(listOf(bank))

    private fun detail(currency: Currency, vararg operations: Operation) = AssetDetail(
        Asset("a", "p", "Shares", AssetKind.Stock, currency, version = 7, units = "0", stale = false, value = 0, cost = 0, unrealized = 0, realized = 0, dividends = 0, gain = 0),
        operations.toList(), emptyList(),
    )

    @Test
    fun `the money of a new CDT comes from a bank only if its account is new too`() {
        val sent = mutableListOf<CdtChange>()
        fun add() {
            val model = EditCdtViewModel(Place.EditCdt("n", null, null, 0), portfolio, accounts, fake.tools, null) { sent += it }
            model.edit { copy(name = " New ", principal = "100", annual = "9,5", opened = "2027-01-01", maturity = "2027-07-01", holder = holder.copy(name = "Broker")) }
            model.save()
        }
        add()
        accounts.value = listOf(bank, account("p", kind = AccountKind.Investment))
        add()
        val (first, second) = sent.map { it as CdtChange.Add }
        assertEquals(listOf("New", "bank", "Broker"), listOf(first.name, first.funding?.accountId, first.holder.name))
        assertEquals("p", second.holder.accountId)
        assertNull(second.funding)
        assertEquals(listOf("CDT agregado", "CDT agregado"), fake.said)
    }

    @Test
    fun `renewing one and editing it are not the same`() {
        val sent = mutableListOf<CdtChange>()
        for (id in listOf("next", "c")) EditCdtViewModel(Place.EditCdt(id, "c", null, 0), portfolio, accounts, fake.tools, null) { sent += it }.save()
        val renewal = sent[0] as CdtChange.Renew
        assertEquals(listOf("next", 104_000L, minOf("2027-07-01", today())), listOf(renewal.id, renewal.amount, renewal.date))
        assertEquals(CdtChange.Edit(cdt, "CDT", terms), sent[1])
        assertEquals(listOf("CDT renovado", "CDT guardado"), fake.said)
    }

    @Test
    fun `the end of a CDT arrives at the first account until another is chosen`() {
        val sent = mutableListOf<CdtReceipt>()
        val forgotten = mutableListOf<String?>()
        val model = ReceiveCdtViewModel(Place.ReceiveCdt("c", null, 0), held, cdt, accounts, fake.tools, null, { _, _, d -> sent += d }, { _, payment -> forgotten += payment })
        model.save()
        model.edit { copy(hasChosen = true, account = null) }
        model.save()
        assertEquals(listOf("bank", null), sent.map { it.toAccountId })
        assertEquals(setOf(104_000L), sent.map { it.amount }.toSet())
        fake.undo("CDT terminado")
        assertEquals(listOf<String?>(null), forgotten)
    }

    @Test
    fun `an operation is asked its rate again only with another day`() {
        val asked = mutableListOf<String>()
        val old = Operation("o", 3, "2027-01-05", OperationKind.Buy, "2", 100_00, 0)
        val sent = mutableListOf<Operation>()
        val deleted = mutableListOf<Pair<String, Long>>()
        val writer = OperationWriter({ _, o -> sent += o }, { _, id, version -> deleted += id to version }) { currency, date ->
            asked += date
            if (date == "2027-01-07") throw ApiError("offline", "")
            ExchangeRate(currency, date, "4000")
        }
        val assets = MutableStateFlow(mapOf("a" to detail(Currency.USD, old)))
        val model = OperateViewModel(Place.Operate("a", OperationKind.Buy, "o", 0), assets.value.getValue("a"), assets, fake.tools, null, writer)
        model.setDate("2027-01-05")
        model.setDate("2027-01-06")
        assertEquals("2027-01-06", model.state.value.read.rate?.date)
        model.setDate("2027-01-07")
        assertNull(model.state.value.read.rate)
        assertEquals(listOf("2027-01-05", "2027-01-06", "2027-01-07"), asked)
        model.save()
        assertEquals("o" to 3L, sent.single().let { it.id to it.version })
        model.delete(old)
        assertEquals(listOf("o" to 3L), deleted)
        fake.undo("Compra: eliminado")
        assertEquals(old.copy(version = 0), sent.last())
    }

    @Test
    fun `an asset is saved even if the prices of its fund cannot be asked`() {
        val names = mutableListOf<String>()
        var asked = 0
        val writer = AssetWriter({ _, _, d -> names += "${d.name} ${d.fund}" }, { _, _ -> error("new") }) {
            asked++
            throw ApiError("offline", "")
        }
        val model = EditAssetViewModel(Place.EditAsset("n", isNew = true, null, 0), MutableStateFlow(emptyMap()), accounts, fake.tools, null, writer)
        fake.watch(model.submit)
        model.edit { copy(name = "Fund", fund = "1", holder = holder.copy(name = "Broker")) }
        model.save()
        model.edit { copy(kind = AssetKind.Stock) }
        model.save()
        assertEquals(listOf("Fund 1", "Fund null"), names)
        assertEquals(1, asked)
        assertEquals(listOf("Saved", "Saved"), fake.ends)
    }

    @Test
    fun `a new one starts as what was asked for`() {
        val writer = AssetWriter({ _, _, _ -> }, { _, _ -> }) {}
        fun kindOf(place: Place.EditAsset) = EditAssetViewModel(place, MutableStateFlow(emptyMap()), accounts, fake.tools, null, writer).state.value.form.kind
        assertEquals(AssetKind.Fund, kindOf(Place.EditAsset("n", isNew = true, null, 0)))
        assertEquals(AssetKind.Stock, kindOf(Place.EditAsset("n", isNew = true, null, 0, AssetKind.Stock)))
    }

    @Test
    fun `a fund is looked for once the typing stops`() {
        val asked = mutableListOf<String>()
        val model = FundSearchViewModel(null) { text ->
            asked += text
            listOf(Fund("1", text, "", "", "1", "2027-01-01"))
        }
        for (text in listOf("a", "ac", "acc", "acci", "acci ")) model.type(text)
        assertNull(model.state.value.found)
        fake.advanceUntilIdle()
        assertEquals(listOf("acci"), asked)
        assertEquals("acci ", model.state.value.text)
        assertEquals(1, model.state.value.found?.size)
        model.type("ac")
        assertTrue(!model.state.value.isLongEnough && model.state.value.found == null)
    }

    @Test
    fun `the cash is corrected with the difference, once`() {
        val sent = mutableListOf<TransactionInput>()
        val model = CorrectCashViewModel(
            held, portfolio, fake.tools, null,
            {
                sent += it
                asTransaction(it)
            },
            { _, _ -> },
        )
        assertEquals(0L, model.state.value.read.difference)
        model.edit { copy(text = "80") }
        model.save()
        model.save()
        assertEquals(listOf(30_00L, 30_00L), sent.map { it.amount })
        assertEquals(1, sent.map { it.id }.distinct().size)
    }
}
