package io.creies.keel.core.format

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/** Units, prices and rates travel as exact text, `2345.678912`, and are never turned into floating point. */
const val PLACES = 8

private val TYPED = Regex("""^(\d{1,10})(?:\.(\d{0,8}))?$""")

private fun plain(v: BigDecimal) = if (v.signum() == 0) "0" else v.stripTrailingZeros().toPlainString()

/** What was typed, `7.171,96`, as the text the server understands. `null` if it cannot be read. */
fun parseDecimal(text: String): String? {
    val (integer, fraction) = TYPED.matchEntire(plainNumber(text))?.destructured ?: return null
    return plain(BigDecimal("$integer.${fraction}0"))
}

/** For reading and for filling a field. */
fun formatDecimal(text: String): String {
    val parts = text.split(".")
    return groupThousands(parts[0]) + parts.getOrNull(1)?.let { "${here.region.numbers.decimal}$it" }.orEmpty()
}

/** Units an amount buys at a price. */
fun unitsFor(cents: Long, price: String): String = plain(BigDecimal(cents).movePointLeft(2).divide(BigDecimal(price), PLACES, RoundingMode.HALF_UP))

/** Price of each unit, with two decimals: only informative. */
fun priceOf(cents: Long, units: String): Long = BigDecimal(units).let { if (it.signum() == 0) 0 else BigDecimal(cents).divide(it, 0, RoundingMode.HALF_UP).toLong() }

/** `4,3 %` of what was put in. Empty if nothing was. */
fun percentOf(gain: Long, base: Long): String {
    if (base <= 0) return ""
    val tenths = BigDecimal(gain).multiply(BigDecimal(1000)).divide(BigDecimal(base), 0, RoundingMode.HALF_UP).toLong()
    val size = kotlin.math.abs(tenths)
    return "${if (tenths < 0) "\u2212" else ""}${localDecimals("${size / 10}.${size % 10}")}\u00a0%"
}
