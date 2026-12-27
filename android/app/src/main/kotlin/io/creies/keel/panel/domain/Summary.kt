package io.creies.keel.panel.domain

import io.creies.keel.core.format.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The panel.

@Serializable
data class DateRange(val from: String, val to: String)

@Serializable
data class CategoryExpense(@SerialName("category_id") val categoryId: String? = null, val total: Long, val previous: Long)

@Serializable
data class DayExpense(val date: String, val total: Long)

@Serializable
data class CurrencySummary(
    val currency: Currency,
    val income: Long,
    val expenses: Long,
    @SerialName("previous_expenses") val previousExpenses: Long,
    val categories: List<CategoryExpense>,
    val days: List<DayExpense>,
    @SerialName("previous_days") val previousDays: List<DayExpense>,
)

/** Of a period still in progress, both sides reach the same day. */
@Serializable
data class Summary(val today: String, val period: DateRange, val previous: DateRange, val currencies: List<CurrencySummary>)

@Serializable
data class MonthTrend(val from: String, val to: String, val income: Long, val expenses: Long, val worth: Long)

/** Up to twelve months, from the first one with transactions. */
@Serializable
data class CurrencyTrend(val currency: Currency, val months: List<MonthTrend>)
