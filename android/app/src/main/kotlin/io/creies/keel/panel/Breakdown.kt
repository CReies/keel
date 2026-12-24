package io.creies.keel.panel

import io.creies.keel.api.Category
import io.creies.keel.api.CategoryExpense
import kotlin.math.floor

/** Expenses of a main category with its subcategories, or of a single one. The same rules as `web/src/dashboard/breakdown.ts`. */
data class Part(
    /** Empty for what has no category. */
    val id: String?,
    val name: String,
    val total: Long,
    val previous: Long,
    /** Of what was spent, in whole points: together they are 100. Zero if it is less than half a point. */
    val percent: Int,
    /** Something was spent in its subcategories: there is more to see inside. */
    val opens: Boolean,
    /** What is in the category itself, seen from inside. */
    val direct: Boolean,
    /** Its place among its siblings, which does not depend on what was spent. */
    val place: Int,
)

class Breakdown(
    /** From most to least. */
    val parts: List<Part>,
    /** More was given back than spent: they fit in no pie and have no percentage. */
    val refunds: List<Part>,
) {
    /** What the parts add up to. With the refunds, everything spent. */
    val spent = parts.sumOf { it.total }
}

/** Whole points that add up to exactly 100: the ones left go to the largest remainders. */
fun percents(values: List<Long>): List<Int> {
    val total = values.sum()
    if (total <= 0) return values.map { 0 }
    val exact = values.map { it.toDouble() / total * 100 }
    val points = exact.map { floor(it).toInt() }.toMutableList()
    val order = exact.indices.sortedWith(compareByDescending<Int> { exact[it] - points[it] }.thenBy { it })
    for (i in order.take(100 - points.sum())) points[i]++
    return points
}

fun percentText(percent: Int) = if (percent > 0) "$percent\u00a0%" else "<1\u00a0%"

/** The first place is for what has no siblings: no category, or the category itself. */
fun placeOf(category: Category?, categories: List<Category>): Int =
    if (category == null) 0 else 1 + categories.filter { it.kind == category.kind && it.parentId == category.parentId }.indexOfFirst { it.id == category.id }

/** By main category or, inside one, by its subcategories. */
fun breakdown(expenses: List<CategoryExpense>, categories: List<Category>, inside: String? = null): Breakdown {
    val known = categories.associateBy { it.id }
    val groups = LinkedHashMap<String?, Part>()
    for (e in expenses) {
        val group = known[e.categoryId]?.parentId ?: e.categoryId
        if (inside != null && group != inside) continue
        val id = if (inside == null) group else e.categoryId
        val direct = inside != null && id == inside
        val category = known[id]
        val name = if (id == null) "Sin categoría" else category?.name ?: "Otra categoría"
        val own = groups[id] ?: Part(id, if (direct) "$name (general)" else name, 0, 0, 0, opens = false, direct, placeOf(category, categories))
        groups[id] = own.copy(
            total = own.total + e.total,
            previous = own.previous + e.previous,
            opens = own.opens || (inside == null && id != e.categoryId && e.total != 0L),
        )
    }
    val all = groups.values.filter { it.total != 0L }.sortedByDescending { it.total }
    val (positive, refunds) = all.partition { it.total > 0 }
    val points = percents(positive.map { it.total })
    return Breakdown(positive.mapIndexed { i, p -> p.copy(percent = points[i]) }, refunds)
}

private const val SLICES = 6
const val HUES = 8

data class Slice(
    val key: String,
    val name: String,
    val total: Long,
    val previous: Long,
    val percent: Int,
    /** Empty for the rest, which has a neutral color. */
    val hue: Int?,
    /** One, or the ones grouped together. */
    val parts: List<Part>,
    /** Where it begins and ends, as a fraction of the pie. */
    val from: Float,
    val to: Float,
)

/** Few slices: from the sixth on, they go together if there are more. */
fun slicesOf(b: Breakdown): List<Slice> {
    val shown = if (b.parts.size > SLICES) b.parts.take(SLICES - 1) else b.parts
    val rest = b.parts.drop(shown.size)
    // Each category keeps its color from one period to another, unless another one on screen has it.
    val hues = HashMap<Part, Int>()
    for (p in shown.sortedBy { it.place }) {
        var hue = p.place % HUES
        while (hue in hues.values) hue = (hue + 1) % HUES
        hues[p] = hue
    }
    var end = 0.0
    fun slice(key: String, name: String, hue: Int?, list: List<Part>): Slice {
        val total = list.sumOf { it.total }
        val from = end
        end += total.toDouble() / b.spent
        return Slice(key, name, total, list.sumOf { it.previous }, list.sumOf { it.percent }, hue, list, from.toFloat(), end.toFloat())
    }
    val slices = shown.map { slice(it.id ?: "none", it.name, hues.getValue(it), listOf(it)) }
    return if (rest.isEmpty()) slices else slices + slice("rest", "Otras (${rest.size})", null, rest)
}
