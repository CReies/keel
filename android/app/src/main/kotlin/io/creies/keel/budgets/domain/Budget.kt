package io.creies.keel.budgets.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.panel.domain.DateRange
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BudgetLine(
    @SerialName("category_id") val categoryId: String,
    val limit: Long,
    /** With its subcategories. */
    val spent: Long,
    /** Part of the budget of its parent: it does not add to the total. */
    val inside: Boolean,
)

@Serializable
data class CurrencyBudget(
    val currency: Currency,
    val lines: List<BudgetLine>,
    val limit: Long,
    val spent: Long,
    /** Spent in categories without a budget. */
    val outside: Long,
)

@Serializable
data class AverageExpense(val currency: Currency, @SerialName("category_id") val categoryId: String? = null, val monthly: Long)

@Serializable
data class BudgetMonth(
    val period: DateRange,
    /** Days left in the month, with today. Zero if it already ended. */
    @SerialName("days_left") val daysLeft: Int,
    val currencies: List<CurrencyBudget>,
    /** What is spent in each category, to know where to start. */
    val averages: List<AverageExpense>,
)

@Serializable
data class BudgetInput(
    @SerialName("category_id") val categoryId: String,
    val currency: Currency,
    /** Any day of the month from which it applies. The earlier ones keep theirs. */
    val from: String,
    /** Empty: from then on there is no budget. */
    val amount: Long?,
)
