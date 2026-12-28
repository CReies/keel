package io.creies.keel.investments.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetInput
import io.creies.keel.investments.domain.AssetQuote
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtChange
import io.creies.keel.investments.domain.CdtReceipt
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.investments.domain.Holder
import io.creies.keel.investments.domain.Operation
import io.creies.keel.investments.domain.Portfolio
import kotlinx.coroutines.flow.StateFlow

/** What is invested and the detail of each asset that was opened, also kept on the phone. */
class Investments(store: Store, private val api: InvestmentsApi, private val rates: RatesApi) {
    private val keptPortfolio = Kept(store, "investments", Portfolio.serializer(), api::investments)
    private val keptAssets = KeptEach(store, "asset", AssetDetail.serializer()) { api.asset(it) }

    val portfolio: StateFlow<Portfolio?> = keptPortfolio.value
    val assets: StateFlow<Map<String, AssetDetail>> = keptAssets.value

    fun restore() {
        keptPortfolio.restore()
        keptAssets.restore()
    }

    suspend fun refresh() {
        refreshPortfolio()
        // The detail of each one is kept from when it was opened.
        val known = portfolio.value?.accounts.orEmpty().flatMap { it.assets }.mapTo(HashSet()) { it.id }
        keptAssets.keepOnly { it in known }
    }

    suspend fun refreshPortfolio() {
        keptPortfolio.refresh()
    }

    suspend fun refreshAsset(id: String) = keptAssets.refresh(id)

    fun forget() {
        keptPortfolio.forget()
        keptAssets.forget()
    }

    suspend fun save(change: CdtChange) = saw(
        when (change) {
            is CdtChange.Add -> api.addCdt(change.id, change.holder, change.name, change.terms, change.funding)
            is CdtChange.Renew -> api.renewCdt(change.before, change.id, change.date, change.amount, change.name, change.terms)
            is CdtChange.Edit -> api.changeCdt(change.before, change.name, change.terms)
        },
    )

    /** The interest of a date or, without one, the end. */
    suspend fun receive(cdt: String, payment: String?, d: CdtReceipt) = saw(api.receive(cdt, payment, d))
    suspend fun forgetReceipt(cdt: String, payment: String?) = saw(api.forgetReceipt(cdt, payment))

    suspend fun delete(c: Cdt) {
        api.deleteCdt(c)
        keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(cdts = a.cdts.filter { it.id != c.id }) }) }
    }

    suspend fun add(id: String, holder: Holder, d: AssetInput) = saw(api.addAsset(id, holder, d))
    suspend fun change(a: Asset, d: AssetInput) = saw(api.changeAsset(a, d))
    suspend fun operate(asset: String, o: Operation) = saw(api.operate(asset, o))
    suspend fun deleteOperation(asset: String, id: String, version: Long) = saw(api.deleteOperation(asset, id, version))
    suspend fun setPrice(asset: String, date: String, price: String) = saw(api.setPrice(asset, date, price))
    suspend fun deletePrice(asset: String, date: String) = saw(api.deletePrice(asset, date))

    suspend fun delete(d: Asset) {
        api.deleteAsset(d)
        keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(assets = a.assets.filter { it.id != d.id }) }) }
    }

    /** Asks the public sources again. Whether all of them answered. */
    suspend fun refreshPrices() = api.refreshPrices()

    suspend fun funds(text: String) = api.funds(text)

    /** It saves nothing: only to see if the code is the right one. */
    suspend fun tryQuote(q: AssetQuote, currency: Currency) = api.tryQuote(q, currency)

    /** The official one of that day. */
    suspend fun rate(currency: Currency, date: String): ExchangeRate? = rates.rates(date).find { it.currency == currency }

    suspend fun setRate(currency: Currency, date: String, rate: String) {
        rates.setRate(currency, date, rate)
        refreshPortfolio()
    }

    // What Keel answered to a change.

    /** An account may be new, or its cash another: only what is already there is changed, and the rest is asked. */
    private suspend fun saw(c: Cdt) {
        keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(cdts = a.cdts.map { if (it.id == c.id) c else it }) }) }
        refreshQuietly()
    }

    private suspend fun saw(d: AssetDetail) {
        keptAssets.put(d.asset.id, d)
        refreshQuietly()
    }

    /** What was saved stays saved, even if the rest cannot be asked right now. */
    private suspend fun refreshQuietly() {
        try {
            refreshPortfolio()
        } catch (_: ApiError) {
        }
    }
}
