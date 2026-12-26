package io.creies.keel.budgets.data

import io.creies.keel.budgets.domain.BudgetInput
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.core.network.Http

class BudgetsApi(private val http: Http) {
    suspend fun budgets(month: String) = http.get(BudgetMonth.serializer(), "/budgets?month=$month")

    suspend fun budget(d: BudgetInput) = http.write(BudgetMonth.serializer(), "PUT", "/budgets", BudgetInput.serializer(), d)
}
