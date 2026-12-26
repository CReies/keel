package io.creies.keel.goals.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalList
import kotlinx.coroutines.flow.StateFlow

/** The goals, also kept on the phone. */
class Goals(store: Store, api: GoalsApi) {
    private val kept = Kept(store, "goals", GoalList.serializer(), api::goals)

    val all: StateFlow<GoalList?> = kept.value

    fun restore() = kept.restore()

    suspend fun refresh() {
        kept.refresh()
    }

    fun forget() = kept.forget()

    /** What Keel answered to a change. What the others have changes with it, and that is asked again afterwards. */
    fun saw(g: Goal) = kept.change { all ->
        val isOpen = g.closing == null
        all.copy(goals = placed(all.goals, g, isOpen), closed = placed(all.closed, g, !isOpen))
    }

    private fun placed(list: List<Goal>, g: Goal, belongs: Boolean) = when {
        !belongs -> list.filter { it.id != g.id }
        list.any { it.id == g.id } -> list.map { if (it.id == g.id) g else it }
        else -> list + g
    }

    fun forget(g: Goal) = kept.change { all -> all.copy(goals = all.goals - g, closed = all.closed - g) }
}
