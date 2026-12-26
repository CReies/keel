package io.creies.keel.investments.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.Portfolio
import kotlinx.coroutines.flow.StateFlow

/** What is invested and the detail of each asset that was opened, also kept on the phone. */
class Investments(store: Store, api: InvestmentsApi) {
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

    // What Keel answered to a change.

    /** An account may be new, or its cash another: only what is already there is changed, and the rest is asked. */
    suspend fun saw(c: Cdt) {
        keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(cdts = a.cdts.map { if (it.id == c.id) c else it }) }) }
        refreshQuietly()
    }

    suspend fun saw(d: AssetDetail) {
        keptAssets.put(d.asset.id, d)
        refreshQuietly()
    }

    fun forget(c: Cdt) = keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(cdts = a.cdts.filter { it.id != c.id }) }) }

    fun forget(d: Asset) = keptPortfolio.change { p -> p.copy(accounts = p.accounts.map { a -> a.copy(assets = a.assets.filter { it.id != d.id }) }) }

    /** What was saved stays saved, even if the rest cannot be asked right now. */
    private suspend fun refreshQuietly() {
        try {
            refreshPortfolio()
        } catch (_: ApiError) {
        }
    }
}
