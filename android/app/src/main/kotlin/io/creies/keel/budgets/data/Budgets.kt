package io.creies.keel.budgets.data

import io.creies.keel.budgets.domain.BudgetInput
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import kotlinx.coroutines.flow.StateFlow

/** The budgets that were seen. Only this month stays on the phone. */
class Budgets(store: Store, private val api: BudgetsApi) {
    private val kept = KeptEach(store, "budgets", BudgetMonth.serializer(), { it == monthOffset(today(), 0) }) { api.budgets(it) }

    /** By the first day of their month. */
    val months: StateFlow<Map<String, BudgetMonth>> = kept.value

    fun restore() = kept.restore()
    suspend fun refresh(month: String = monthOffset(today(), 0)) = kept.refresh(month)
    fun forget() = kept.forget()

    /** From [month] on. Without a limit it is taken away. */
    suspend fun set(month: String, d: BudgetInput) {
        kept.put(month, api.budget(d))
    }
}
