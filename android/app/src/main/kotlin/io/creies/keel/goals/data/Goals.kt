package io.creies.keel.goals.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.Currency
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalData
import io.creies.keel.goals.domain.GoalList
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.Purchase
import kotlinx.coroutines.flow.StateFlow

/** The goals, also kept on the phone. */
class Goals(store: Store, private val api: GoalsApi) {
    private val kept = Kept(store, "goals", GoalList.serializer(), api::goals)

    val all: StateFlow<GoalList?> = kept.value

    fun restore() = kept.restore()

    suspend fun refresh() {
        kept.refresh()
    }

    fun forget() = kept.forget()

    /** A new one with that [id] if there is no [g]. */
    suspend fun save(g: Goal?, id: String, currency: Currency, d: GoalData) = saw(if (g == null) api.addGoal(id, currency, d) else api.changeGoal(g, d))

    suspend fun share(g: Goal, shares: List<GoalShare>) = saw(api.shareGoal(g, shares))
    suspend fun close(id: String, date: String, purchase: Purchase?) = saw(api.closeGoal(id, date, purchase))
    suspend fun reopen(id: String) = saw(api.reopenGoal(id))

    suspend fun delete(g: Goal) {
        api.deleteGoal(g)
        kept.change { all -> all.copy(goals = all.goals - g, closed = all.closed - g) }
    }

    /** What Keel answered to a change. What the others have changes with it, and that is asked again afterwards. */
    private fun saw(g: Goal) {
        kept.change { all ->
            val isOpen = g.closing == null
            all.copy(goals = placed(all.goals, g, isOpen), closed = placed(all.closed, g, !isOpen))
        }
    }

    private fun placed(list: List<Goal>, g: Goal, belongs: Boolean) = when {
        !belongs -> list.filter { it.id != g.id }
        list.any { it.id == g.id } -> list.map { if (it.id == g.id) g else it }
        else -> list + g
    }
}
