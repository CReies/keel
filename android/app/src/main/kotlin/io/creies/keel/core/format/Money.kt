package io.creies.keel.core.format

import io.creies.keel.core.language.tr
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/** The most the server takes, which is also what the web can count exactly. */
private const val MAX_CENTS = 9_007_199_254_740_991L
private const val MINUS = '\u2212'
private const val NBSP = '\u00a0'

internal fun groupThousands(integer: String): String =
    integer.reversed().chunked(3).joinToString("${here.region.numbers.thousands}").reversed()

/** What was typed without its thousands and with a point for the decimals. */
internal fun plainNumber(text: String): String = here.region.numbers.let { text.replace("${it.thousands}", "").replace(it.decimal, '.') }

/** `4,5`, of what was calculated with a point. */
fun localDecimals(text: String): String = text.replace('.', here.region.numbers.decimal)

fun placesOf(currency: Currency): Int = if (currency.hasCents) 2 else 0

/** The closest amount that can be paid in this currency. */
fun roundIn(cents: Long, currency: Currency): Long =
    if (currency.hasCents) cents else BigDecimal(cents).setScale(-2, RoundingMode.HALF_UP).toLong()

/** Cents to text: `$ 1.250.000`. Cents show up only if there are any. */
fun format(cents: Long, currency: Currency = mainCurrency(), signed: Boolean = false): String {
    val rounded = roundIn(cents, currency)
    val v = abs(rounded)
    val sign = if (rounded < 0) "$MINUS" else if (signed && rounded > 0) "+" else ""
    val rest = v % 100
    val decimals = if (rest != 0L) "${here.region.numbers.decimal}${rest.toString().padStart(2, '0')}" else ""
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
    return "${if (cents < 0) "$MINUS" else ""}${localDecimals(text)}$unit"
}

/** Tidies what is being typed: groups thousands and leaves one separator with its decimals. */
fun formatInput(text: String, signed: Boolean = false, places: Int = 2): String {
    val start = text.trimStart().firstOrNull()
    val sign = if (signed && (start == '-' || start == MINUS)) "-" else ""
    val mark = here.region.numbers.decimal
    val parts = text.filter { it in '0'..'9' || it == mark }.split(mark)
    val clean = parts[0].trimStart('0').ifEmpty { if (parts[0].isEmpty()) "" else "0" }
    val decimals = if (parts.size > 1 && places > 0) mark + parts.drop(1).joinToString("").take(places) else ""
    return sign + groupThousands(clean.ifEmpty { if (decimals.isEmpty()) "" else "0" }) + decimals
}

/** A pasted amount may come with the other separator: `1250.5` or `1,250.50` where the comma is for the decimals. */
fun parsePasted(text: String, places: Int = 2): String {
    val t = text.trim()
    val own = here.region.numbers.decimal
    val other = if (own == ',') '.' else ','
    // Three decimals could be thousands: with more precision, only another length is clear.
    val decimals = if (places > 2) """(\d{1,2}|\d{4,8})""" else """\d{1,2}"""
    return if (Regex("""^[^\d-]*-?[\d$own]*\d[$other]$decimals$""").matches(t)) t.replace("$own", "").replace(other, own) else t
}

private val AMOUNT = Regex("""^(-?)(\d+)(?:\.(\d{0,2}))?$""")

/** Text to cents, without going through decimals. `null` if empty or out of range. */
fun parseAmount(text: String): Long? {
    val m = AMOUNT.matchEntire(plainNumber(text)) ?: return null
    val (sign, integer, decimals) = m.destructured
    val v = (integer + decimals.padEnd(2, '0')).toBigInteger()
    if (v > MAX_CENTS.toBigInteger()) return null
    return if (sign.isEmpty()) v.toLong() else -v.toLong()
}

/** Cents to the text shown in an editable field. */
fun toInput(cents: Long): String {
    val v = abs(cents)
    val decimals = if (v % 100 != 0L) "${here.region.numbers.decimal}${(v % 100).toString().padStart(2, '0')}" else ""
    return formatInput("${if (cents < 0) "-" else ""}${v / 100}$decimals", signed = true)
}

/** At an official rate, in the main currency for each unit. Only a suggestion: what arrived is typed. */
fun toMain(cents: Long, rate: String): Long =
    BigDecimal(cents).multiply(BigDecimal(rate)).setScale(0, RoundingMode.HALF_UP).toLong()

fun fromMain(cents: Long, rate: String): Long {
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
    return "${micros / 1_000_000}${if (fraction.isEmpty()) "" else "${here.region.numbers.decimal}${fraction.padEnd(2, '0')}"}"
}

/** Millionths of a dollar, as the user reads them. */
fun usd(micros: Long): String {
    if (micros in 1..9_999) return tr("menos de {number} USD", "number" to localDecimals("0.01"))
    val cents = BigDecimal(micros).divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).toLong()
    return "${groupThousands((cents / 100).toString())}${here.region.numbers.decimal}${(cents % 100).toString().padStart(2, '0')} USD"
}
