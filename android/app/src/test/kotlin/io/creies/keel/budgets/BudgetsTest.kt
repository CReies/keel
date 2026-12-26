package io.creies.keel.budgets

import io.creies.keel.budgets.domain.AverageExpense
import io.creies.keel.budgets.domain.BudgetLine
import io.creies.keel.budgets.domain.averageOf
import io.creies.keel.budgets.domain.perDay
import io.creies.keel.budgets.domain.sortLines
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same cases as the model of budgets in the web. */
class BudgetsTest {
    private fun category(id: String, name: String, parent: String? = null) = Category(id, name, CategoryKind.Expense, parent, archived = false, system = false)
    private val categories = listOf(category("h", "Home"), category("l", "Light", "h"), category("a", "Water", "h"), category("c", "Food"))

    @Test
    fun `the average of a category includes its subcategories and not another currency`() {
        fun of(id: String?, monthly: Long, currency: Currency = Currency.COP) = AverageExpense(currency, id, monthly)
        val averages = listOf(of("h", 10), of("l", 20), of("a", 30), of("c", 40), of(null, 50), of("l", 60, Currency.USD))
        assertEquals(60, averageOf("h", Currency.COP, averages, categories))
        assertEquals(20, averageOf("l", Currency.COP, averages, categories))
        assertEquals(60, averageOf("h", Currency.USD, averages, categories))
    }

    @Test
    fun `each subcategory goes under its parent`() {
        fun line(id: String, inside: Boolean = false) = BudgetLine(id, 1, 0, inside)
        assertEquals(listOf("Food", "Home", "Light", "Water"), sortLines(listOf(line("l", true), line("h"), line("c"), line("a", true)), categories).map { it.name })
    }

    @Test
    fun `a day never offers more than what is left`() {
        assertEquals(listOf(3_333_300L, 0L, 0L), listOf(perDay(10_000_000, 3), perDay(-1, 3), perDay(100, 0)))
    }
}
