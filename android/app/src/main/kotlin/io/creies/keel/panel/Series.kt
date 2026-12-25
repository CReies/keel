package io.creies.keel.panel

import io.creies.keel.api.DayExpense
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.daysBetween
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToLong

/** What had been spent at the end of each day of the period. */
fun accumulate(days: List<DayExpense>, from: String, to: String): List<Long> {
    val byDay = days.associate { it.date to it.total }
    var total = 0L
    return List(daysBetween(from, to) + 1) { i -> total += byDay[addDays(from, i.toLong())] ?: 0; total }
}

class Scale(val ticks: List<Double>) {
    val min get() = ticks.first()
    val max get() = ticks.last()

    /** From the top, from 0 to 1. */
    fun heightOf(value: Number): Float = ((max - value.toDouble()) / (max - min)).toFloat()
    val marks get() = ticks.map { it.roundToLong() }
}

/** Round marks that hold every value, in cents. With `fromZero`, bars start where they should. */
fun scaleOf(values: List<Long>, fromZero: Boolean = true): Scale {
    var low = values.min().toDouble()
    var high = values.max().toDouble()
    if (fromZero) {
        low = minOf(low, 0.0)
        high = maxOf(high, 0.0)
    }
    if (low == high) {
        val around = max(100.0, abs(high) * 0.1)
        if (!fromZero || low != 0.0) low -= around
        high += around
    }
    val rough = (high - low) / 3
    // Exact: a power computed with decimals may fall just short.
    val power = BigDecimal.ONE.scaleByPowerOfTen(floor(log10(rough)).toInt()).toDouble()
    val size = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * power }.firstOrNull { it >= rough } ?: (10 * power)
    val first = floor(low / size).toLong()
    val last = ceil(high / size).toLong()
    return Scale((first..last).map { it * size })
}
