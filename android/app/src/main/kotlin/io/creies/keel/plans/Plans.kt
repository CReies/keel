package io.creies.keel.plans

import io.creies.keel.api.Client
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalList
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.loans.domain.Loan
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** The goals, the budgets, the loans and the investments. All of it stays on the phone, to see it without a connection. */
class Plans(store: Store, private val client: Client) {
    private val keptGoals = Kept(store, "goals", GoalList.serializer()) { client.goals.goals() }
    private val keptLoans = Kept(store, "loans", ListSerializer(Loan.serializer())) { client.loans.loans() }
    private val keptBudgets = KeptEach(store, "budgets", BudgetMonth.serializer(), { it == monthOffset(today(), 0) }) { client.budgets.budgets(it) }

    private val keptPortfolio = Kept(store, "investments", Portfolio.serializer()) { client.investments.investments() }
    private val keptAssets = KeptEach(store, "asset", AssetDetail.serializer()) { client.investments.asset(it) }

    val goals: StateFlow<GoalList?> = keptGoals.value
    val loans: StateFlow<List<Loan>?> = keptLoans.value

    /** By the first day of their month. */
    val budgets: StateFlow<Map<String, BudgetMonth>> = keptBudgets.value

    val portfolio: StateFlow<Portfolio?> = keptPortfolio.value
    val assets: StateFlow<Map<String, AssetDetail>> = keptAssets.value

    fun restore() {
        keptGoals.restore()
        keptLoans.restore()
        keptBudgets.restore()
        keptPortfolio.restore()
        keptAssets.restore()
    }

    /** What is seen without a connection. One at a time, like the rest. */
    suspend fun refresh() {
        refreshGoals()
        refreshLoans()
        refreshBudgets(monthOffset(today(), 0))
        refreshPortfolio()
        // The detail of each one is kept from when it was opened.
        val known = portfolio.value?.accounts.orEmpty().flatMap { it.assets }.mapTo(HashSet()) { it.id }
        keptAssets.keepOnly { it in known }
    }

    suspend fun refreshGoals() {
        keptGoals.refresh()
    }

    suspend fun refreshLoans() {
        keptLoans.refresh()
    }

    suspend fun refreshBudgets(month: String) = keptBudgets.refresh(month)

    suspend fun refreshPortfolio() {
        keptPortfolio.refresh()
    }

    suspend fun refreshAsset(id: String) = keptAssets.refresh(id)

    // What Keel answered to a change.

    /** What the others have changes with it, and that is asked again afterwards. */
    fun saw(g: Goal) = keptGoals.change { all ->
        val isOpen = g.closing == null
        all.copy(goals = placed(all.goals, g, isOpen), closed = placed(all.closed, g, !isOpen))
    }

    private fun placed(list: List<Goal>, g: Goal, belongs: Boolean) = when {
        !belongs -> list.filter { it.id != g.id }
        list.any { it.id == g.id } -> list.map { if (it.id == g.id) g else it }
        else -> list + g
    }

    fun forget(g: Goal) = keptGoals.change { all -> all.copy(goals = all.goals - g, closed = all.closed - g) }

    fun saw(l: Loan) = keptLoans.change { all -> if (all.any { it.id == l.id }) all.map { if (it.id == l.id) l else it } else all + l }

    fun forget(l: Loan) = keptLoans.change { all -> all.filter { it.id != l.id } }

    fun saw(month: String, b: BudgetMonth) = keptBudgets.put(month, b)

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

    fun forget() {
        keptGoals.forget()
        keptLoans.forget()
        keptBudgets.forget()
        keptPortfolio.forget()
        keptAssets.forget()
    }
}
