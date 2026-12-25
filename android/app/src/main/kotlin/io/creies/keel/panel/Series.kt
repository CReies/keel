package io.creies.keel.panel

import io.creies.keel.api.DayExpense
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.daysBetween

/** What had been spent at the end of each day of the period. */
fun accumulate(days: List<DayExpense>, from: String, to: String): List<Long> {
    val byDay = days.associate { it.date to it.total }
    var total = 0L
    return List(daysBetween(from, to) + 1) { i -> total += byDay[addDays(from, i.toLong())] ?: 0; total }
}
