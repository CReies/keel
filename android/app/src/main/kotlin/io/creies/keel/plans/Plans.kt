package io.creies.keel.plans

import io.creies.keel.api.BudgetMonth
import io.creies.keel.api.Client
import io.creies.keel.api.Goal
import io.creies.keel.api.GoalList
import io.creies.keel.api.Loan
import io.creies.keel.offline.Kept
import io.creies.keel.offline.KeptEach
import io.creies.keel.offline.Store
import io.creies.keel.shared.monthOffset
import io.creies.keel.shared.today
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** The goals, the budgets and the loans. All of it stays on the phone, to see it without a connection. */
class Plans(store: Store, private val client: Client) {
    private val keptGoals = Kept(store, "goals", GoalList.serializer()) { client.goals() }
    private val keptLoans = Kept(store, "loans", ListSerializer(Loan.serializer())) { client.loans() }
    private val keptBudgets = KeptEach(store, "budgets", BudgetMonth.serializer(), { it == monthOffset(today(), 0) }) { client.budgets(it) }

    val goals: StateFlow<GoalList?> = keptGoals.value
    val loans: StateFlow<List<Loan>?> = keptLoans.value

    /** By the first day of their month. */
    val budgets: StateFlow<Map<String, BudgetMonth>> = keptBudgets.value

    fun restore() {
        keptGoals.restore()
        keptLoans.restore()
        keptBudgets.restore()
    }

    /** What is seen without a connection. One at a time, like the rest. */
    suspend fun refresh() {
        refreshGoals()
        refreshLoans()
        refreshBudgets(monthOffset(today(), 0))
    }

    suspend fun refreshGoals() {
        keptGoals.refresh()
    }

    suspend fun refreshLoans() {
        keptLoans.refresh()
    }

    suspend fun refreshBudgets(month: String) = keptBudgets.refresh(month)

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

    fun forget() {
        keptGoals.forget()
        keptLoans.forget()
        keptBudgets.forget()
    }
}
