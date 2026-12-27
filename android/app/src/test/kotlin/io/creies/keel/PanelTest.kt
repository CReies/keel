package io.creies.keel

import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.design.charts.scaleOf
import io.creies.keel.core.format.compact
import io.creies.keel.panel.domain.CategoryExpense
import io.creies.keel.panel.domain.DateRange
import io.creies.keel.panel.domain.DayExpense
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.accumulate
import io.creies.keel.panel.domain.breakdown
import io.creies.keel.panel.domain.dotsOf
import io.creies.keel.panel.domain.percentText
import io.creies.keel.panel.domain.percents
import io.creies.keel.panel.domain.ringOf
import io.creies.keel.panel.domain.slicesOf
import io.creies.keel.panel.domain.spread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the tests in `web/src/dashboard`. */
class PanelTest {
    private fun category(id: String, parent: String? = null) = Category(id, id.uppercase(), CategoryKind.Expense, parent, archived = false, system = false)
    private val categories = listOf(category("daily"), category("market", "daily"), category("taxi", "daily"), category("games"), category("arcade", "games"), category("home"))
    private fun spent(id: String?, total: Long, previous: Long = 0) = CategoryExpense(id, total, previous)

    @Test
    fun `moves by whole periods and names them`() {
        val today = "2027-03-15"
        val march = Period.monthOf(today)
        assertEquals("2027-03-01" to "2027-03-31", march.from to march.to)
        assertEquals("2026-12-31", Period.monthOf("2027-01-31").step(-1).to)
        assertEquals(Period.yearOf("2026-06-01"), Period.yearOf(today).step(-1))
        assertEquals("2027-12-31", Period.yearOf(today).to)
        assertEquals(listOf("marzo", "diciembre de 2026", "2027"), listOf(march, march.step(-3), Period.yearOf(today)).map { it.title(today) })
        assertEquals("febrero", march.pair(DateRange("2027-02-01", "2027-02-15")))
        assertEquals("2026", Period.yearOf(today).pair(DateRange("2026-01-01", "2026-03-15")))
    }

    @Test
    fun `accumulates every day, with and without expenses`() {
        val days = listOf(DayExpense("2027-02-28", 5), DayExpense("2027-03-02", 7))
        assertEquals(listOf(0L, 5, 5, 12, 12), accumulate(days, "2027-02-27", "2027-03-03"))
    }

    @Test
    fun `the scale holds every value with round marks`() {
        assertEquals(listOf(0L, 500_000_00, 1_000_000_00, 1_500_000_00), scaleOf(listOf(0, 1_234_000_00)).marks)
        val big = 9_007_199_254_740_991
        for (values in listOf(listOf(0L), listOf(5L), listOf(-300L, 200L), listOf(1_000_000_000_000_000, 1_000_000_000_000_001), listOf(-big, big), listOf(100L, 100L))) {
            for (zero in listOf(true, false)) {
                val s = scaleOf(values, zero)
                values.forEach { assertTrue("$it", s.heightOf(it) in 0f..1f) }
                assertTrue("${s.ticks}", s.ticks.size in 2..7)
            }
        }
    }

    @Test
    fun `the marks of the axis are short`() {
        val nbsp = '\u00a0'
        assertEquals(
            listOf("0", "950", "1,5${nbsp}k", "500${nbsp}k", "4,5${nbsp}M", "\u22122500${nbsp}M", "1${nbsp}B"),
            listOf(0L, 950_00, 1_500_00, 500_000_00, 4_500_000_00, -2_500_000_000_00, 1_000_000_000_000_00).map(::compact),
        )
    }

    @Test
    fun `the points always add up to 100`() {
        assertEquals(listOf(34, 33, 33), percents(listOf(1, 1, 1)))
        assertEquals(listOf(100, 0), percents(listOf(99_999, 1)))
        assertEquals(listOf(0, 0), percents(listOf(0, 0)))
        for (n in 1 until 40) assertEquals(100, percents(List(n) { (it * 7919L) % 1000 + 1 }).sum())
        assertEquals("<1\u00a0%", percentText(0))
    }

    @Test
    fun `adds each subcategory to its main one, and nothing is lost`() {
        val expenses = listOf(spent("market", 500, 100), spent("daily", 100), spent("arcade", 300), spent("taxi", 0, 80), spent(null, 100), spent("home", 0, 900))
        val b = breakdown(expenses, categories)
        assertEquals(listOf("daily", "games", null), b.parts.map { it.id })
        assertEquals(listOf(600L, 300, 100), b.parts.map { it.total })
        assertEquals(listOf(180L, 0, 0), b.parts.map { it.previous })
        assertEquals(listOf(60, 30, 10), b.parts.map { it.percent })
        assertEquals(listOf(true, true, false), b.parts.map { it.opens })
        assertEquals(1000L, b.spent)
        val inside = breakdown(expenses, categories, "daily")
        assertEquals(listOf("MARKET", "DAILY (general)"), inside.parts.map { it.name })
        assertEquals(listOf(false, true), inside.parts.map { it.direct })
        assertEquals(600L, inside.spent)
    }

    @Test
    fun `a category given back more than spent stays out of the percentages`() {
        val b = breakdown(listOf(spent("market", 400), spent("home", -100), spent("arcade", 100)), categories)
        assertEquals(listOf(80, 20), b.parts.map { it.percent })
        assertEquals(listOf("home"), b.refunds.map { it.id })
        assertEquals(300L, breakdown(listOf(spent("market", 400), spent("taxi", -100)), categories).parts.single().total)
    }

    @Test
    fun `the pie has few slices and says the same`() {
        val many = List(9) { category("c$it") }
        val b = breakdown(many.mapIndexed { i, c -> spent(c.id, 100L - i, i.toLong()) }, many)
        val slices = slicesOf(b)
        assertEquals(6, slices.size)
        assertEquals("Otras (4)", slices.last().name)
        assertNull(slices.last().hue)
        assertEquals(b.spent, slices.sumOf { it.total })
        assertEquals(100, slices.sumOf { it.percent })
        assertEquals(1f, slices.last().to, 0.0001f)
        assertEquals(6, slices.map { it.hue }.toSet().size)
        assertTrue(slicesOf(breakdown(emptyList(), many)).isEmpty())
    }

    @Test
    fun `the ring and the dots leave nothing out`() {
        val slices = slicesOf(breakdown(listOf(spent("market", 9_960), spent("games", 30), spent("home", 10)), categories))
        val dots = dotsOf(slices)
        assertEquals(48, dots.size)
        assertEquals(listOf(0, 1, 2), dots.distinct())
        for (s in slices) ringOf(s).let { assertTrue(it.width in 0.05f..0.34f && it.from < it.to && it.to - it.from <= s.to - s.from) }
        // Neither do they cover each other.
        val ring = slices.spread()
        for (s in ring) assertTrue((s.to - s.from) * 2 * Math.PI * 0.83 > ringOf(s).width)
        assertEquals(1f, ring.last().to, 0.001f)
        val alone = ringOf(slices.first(), alone = true)
        assertEquals(1f, alone.to - alone.from, 0f)
    }

    @Test
    fun `a category keeps its color when the amounts change`() {
        fun hues(vararg e: Pair<String, Long>) = slicesOf(breakdown(e.map { spent(it.first, it.second) }, categories)).associate { it.key to it.hue }
        val before = hues("market" to 5, "games" to 9, "home" to 1)
        assertEquals(before, hues("market" to 9, "games" to 1, "home" to 5))
        assertEquals(before - "daily", hues("games" to 1, "home" to 5))
    }
}
