package io.creies.keel.budgets

import io.creies.keel.api.AverageExpense
import io.creies.keel.api.BudgetLine
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.format.Currency
import java.text.Collator
import java.util.Locale

/** The same rules as `web/src/budgets/model.ts`. */

/** A year ahead is enough to prepare what is coming. */
const val AHEAD = 12L

/** What a category costs a month, with its subcategories. */
fun averageOf(category: String, currency: Currency, averages: List<AverageExpense>, categories: List<Category>): Long {
    val own = categories.filter { it.parentId == category }.mapTo(hashSetOf(category)) { it.id }
    return averages.filter { it.currency == currency && it.categoryId in own }.sumOf { it.monthly }
}

data class BudgetRow(val line: BudgetLine, val name: String)

/** Each main category followed by its subcategories, by name. */
fun sortLines(lines: List<BudgetLine>, categories: List<Category>): List<BudgetRow> {
    val known = categories.associateBy { it.id }
    fun nameOf(id: String?) = known[id]?.name ?: "?"
    val collator = Collator.getInstance(Locale.forLanguageTag("es"))
    val order = Comparator<String> { a, b -> collator.compare(a, b) }
    val rows = lines.map { BudgetRow(it, nameOf(it.categoryId)) }
    // What goes inside is placed by its main one, and right after it.
    return rows.sortedWith(
        compareBy<BudgetRow, String>(order) { if (it.line.inside) nameOf(known[it.line.categoryId]?.parentId) else it.name }
            .thenBy { it.line.inside }.thenBy(order) { it.name },
    )
}

/** What can be spent each day until the end of the month, without cents. */
fun perDay(left: Long, days: Int): Long = if (left > 0 && days > 0) left / days / 100 * 100 else 0
