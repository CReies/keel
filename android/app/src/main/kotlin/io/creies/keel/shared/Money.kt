package io.creies.keel.shared

import io.creies.keel.api.Currency
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/** The most the server takes, which is also what the web can count exactly. */
private const val MAX_CENTS = 9_007_199_254_740_991L
private const val MINUS = '\u2212'
private const val NBSP = '\u00a0'

internal fun groupThousands(integer: String): String =
    integer.reversed().chunked(3).joinToString(".").reversed()

/** Cents to text: `$ 1.250.000`. Cents show up only if there are any. */
fun format(cents: Long, currency: Currency = Currency.COP, signed: Boolean = false): String {
    val v = abs(cents)
    val sign = if (cents < 0) "$MINUS" else if (signed && cents > 0) "+" else ""
    val rest = v % 100
    val decimals = if (rest != 0L) ",${rest.toString().padStart(2, '0')}" else ""
    return "$sign${currency.symbol}$NBSP${groupThousands((v / 100).toString())}$decimals"
}

/** For the axis of a chart: `4,5 M`. */
fun compact(cents: Long): String {
    val v = BigDecimal(abs(cents)).movePointLeft(2)
    val (size, unit) = when {
        v < BigDecimal(1_000) -> 0 to ""
        v < BigDecimal(1_000_000) -> 3 to "${NBSP}k"
        v < BigDecimal(1_000_000_000_000) -> 6 to "${NBSP}M"
        else -> 12 to "${NBSP}B"
    }
    val text = v.movePointLeft(size).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    return "${if (cents < 0) "$MINUS" else ""}${text.replace('.', ',')}$unit"
}

/** Tidies what is being typed: groups thousands and leaves one comma with its decimals. */
fun formatInput(text: String, signed: Boolean = false, places: Int = 2): String {
    val start = text.trimStart().firstOrNull()
    val sign = if (signed && (start == '-' || start == MINUS)) "-" else ""
    val parts = text.filter { it in '0'..'9' || it == ',' }.split(",")
    val clean = parts[0].trimStart('0').ifEmpty { if (parts[0].isEmpty()) "" else "0" }
    val decimals = if (parts.size > 1) "," + parts.drop(1).joinToString("").take(places) else ""
    return sign + groupThousands(clean.ifEmpty { if (decimals.isEmpty()) "" else "0" }) + decimals
}

private val PASTED_DECIMAL = Regex("""^[^\d-]*-?[\d,]*\d\.\d{1,2}$""")
/** Three decimals could be thousands: with more precision, only another length is clear. */
private val PASTED_EXACT = Regex("""^[^\d-]*-?[\d,]*\d\.(\d{1,2}|\d{4,8})$""")

/** A pasted amount may come with a decimal point: `1250.5` or `1,250.50`. */
fun parsePasted(text: String, places: Int = 2): String {
    val t = text.trim()
    return if ((if (places > 2) PASTED_EXACT else PASTED_DECIMAL).matches(t)) t.replace(",", "").replace(".", ",") else t
}

private val AMOUNT = Regex("""^(-?)(\d+)(?:,(\d{0,2}))?$""")

/** Text to cents, without going through decimals. `null` if empty or out of range. */
fun parseAmount(text: String): Long? {
    val m = AMOUNT.matchEntire(text.replace(".", "")) ?: return null
    val (sign, integer, decimals) = m.destructured
    val v = (integer + decimals.padEnd(2, '0')).toBigInteger()
    if (v > MAX_CENTS.toBigInteger()) return null
    return if (sign.isEmpty()) v.toLong() else -v.toLong()
}

/** Cents to the text shown in an editable field. */
fun toInput(cents: Long): String {
    val v = abs(cents)
    val decimals = if (v % 100 != 0L) ",${(v % 100).toString().padStart(2, '0')}" else ""
    return formatInput("${if (cents < 0) "-" else ""}${v / 100}$decimals", signed = true)
}

/** At an official rate, in pesos for each unit. Only a suggestion: what arrived is typed. */
fun toPesos(cents: Long, rate: String): Long =
    BigDecimal(cents).multiply(BigDecimal(rate)).setScale(0, RoundingMode.HALF_UP).toLong()

fun fromPesos(cents: Long, rate: String): Long {
    val r = BigDecimal(rate)
    return if (r.signum() == 0) 0 else BigDecimal(cents).divide(r, 0, RoundingMode.HALF_UP).toLong()
}

private val DOLLARS = Regex("""^(\d{1,6})(?:[.,](\d{0,6}))?$""")

/** What was typed, `0,10`, in millionths of a dollar. `null` if it cannot be read. */
fun parseUsd(text: String): Long? {
    val (integer, fraction) = DOLLARS.matchEntire(text.trim())?.destructured ?: return null
    return (integer + fraction.padEnd(6, '0')).toLong()
}

/** For filling a field. */
fun usdInput(micros: Long): String {
    val fraction = (micros % 1_000_000).toString().padStart(6, '0').trimEnd('0')
    return "${micros / 1_000_000}${if (fraction.isEmpty()) "" else ",${fraction.padEnd(2, '0')}"}"
}

/** Millionths of a dollar, as the user reads them. */
fun usd(micros: Long): String {
    if (micros in 1..9_999) return "menos de 0,01 USD"
    val cents = BigDecimal(micros).divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).toLong()
    return "${groupThousands((cents / 100).toString())},${(cents % 100).toString().padStart(2, '0')} USD"
}

fun pluralize(n: Int, one: String, many: String = one + "s"): String =
    "${groupThousands(n.toString())} ${if (n == 1) one else many}"
