package io.creies.keel.schedules.domain

import io.creies.keel.core.format.monthOffset
import kotlin.math.abs

/** Whether a date belongs to a month, both as `2027-01-05`. */
fun inMonth(date: String, month: String) = date.take(7) == month.take(7)

/**
 * What the grid of a month shows: its own days, and those of the months beside it that fill its first and last week.
 * `of` says what each month has.
 */
fun gridDays(month: String, of: (String) -> Map<String, DayThings>): Map<String, DayThings> {
    val visible = weeksOf(month).flatten().toSet()
    return listOf(-1L, 0L, 1L).map { monthOffset(month, it) }
        .flatMap { m -> of(m).entries.filter { inMonth(it.key, m) && it.key in visible } }
        .associate { it.key to it.value }
}

/** How many months a finger asks for, from how far it went: up or to the left is the next one. */
fun monthStep(x: Float, y: Float, enough: Float): Long {
    val far = if (abs(x) > abs(y)) x else y
    return if (abs(far) < enough) 0 else if (far < 0) 1 else -1
}
