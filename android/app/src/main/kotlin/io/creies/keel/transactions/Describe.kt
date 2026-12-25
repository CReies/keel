package io.creies.keel.transactions

import io.creies.keel.api.Account
import io.creies.keel.api.Category
import io.creies.keel.api.EntryRole
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionKind
import io.creies.keel.core.format.Currency
import kotlin.math.abs

/** How a transaction is read in a list. */
data class Line(
    val title: String,
    val category: String,
    val account: String,
    val amount: Long,
    val currency: Currency,
    /** Transfers neither add nor subtract: they go unsigned. */
    val signed: Boolean,
    val kind: TransactionKind,
    /** Empty if it has none or is divided among several. */
    val categoryId: String?,
) {
    val detail get() = if (title == category) account else "$category, $account"
}

fun describe(m: Transaction, accounts: Map<String, Account>, categories: Map<String, Category>): Line {
    val main = m.entries.filter { it.role == EntryRole.Main }
    val first = main.firstOrNull()
    val source = accounts[first?.accountId]
    val currency = source?.currency ?: Currency.COP
    if (m.kind == TransactionKind.Transfer) {
        val target = accounts[main.getOrNull(1)?.accountId]
        return Line(
            title = m.description.ifEmpty { "Transferencia" },
            category = if (m.entries.any { it.role == EntryRole.Gmf }) "Transferencia con 4x1000" else "Transferencia",
            account = "${source?.name ?: "?"} a ${target?.name ?: "?"}",
            amount = abs(first?.amount ?: 0),
            currency = currency,
            signed = false,
            kind = m.kind,
            categoryId = null,
        )
    }
    val total = m.entries.sumOf { it.amount }
    val name = when {
        !m.kind.hasCategory -> m.kind.label
        main.size > 1 -> "Dividido en ${main.size}"
        else -> categories[first?.categoryId]?.name ?: "Sin categoría"
    }
    val category = if (m.kind == TransactionKind.Expense && total > 0) "$name (devolución)" else name
    return Line(m.description.ifEmpty { category }, category, source?.name.orEmpty(), total, currency, signed = true, m.kind, first?.categoryId?.takeIf { main.size == 1 })
}

/** The main ones in order, each followed by its subcategories. */
fun inOrder(categories: List<Category>): List<Category> {
    val children = categories.groupBy { it.parentId }
    return children[null].orEmpty().flatMap { listOf(it) + children[it.id].orEmpty() }
}
