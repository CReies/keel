package io.creies.keel.bank.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.symbol

private const val NUMBER = """\d[\d.,]*"""
private val DIGITS = Regex(NUMBER)

/** Those of the countries that can be chosen, as banks write them. Not all there are: `TOP 10` is not money. */
private val CODES = listOf(
    Currency.USD, Currency.COP, Currency.EUR, Currency.ARS, Currency.BOB, Currency.CLP, Currency.CRC, Currency.CUP, Currency.DOP, Currency.GTQ,
    Currency.HNL, Currency.MXN, Currency.NIO, Currency.PAB, Currency.PEN, Currency.PYG, Currency.UYU, Currency.VES,
)

/** They say which one it is wherever the person lives. */
private val CLEAR_SIGNS = listOf("US$" to Currency.USD, "RD$" to Currency.DOP, "C$" to Currency.NIO, "S/" to Currency.PEN, "₡" to Currency.CRC, "₲" to Currency.PYG, "€" to Currency.EUR)

/** One or two letters are only money for who has their accounts in it. */
private val OWN_SIGNS = mapOf(Currency.GTQ to "Q", Currency.HNL to "L", Currency.BOB to "Bs", Currency.VES to "Bs", Currency.PAB to "B/")

/** How a bank writes money, which depends on the main currency: `$` and `pesos` are of many countries. */
internal class BankMoney private constructor(private val main: Currency) {
    private val names = listOf(main.many.substringBefore(' ') to main, "dólares" to Currency.USD, "euros" to Currency.EUR)
    private val codes = (CODES + main).distinct().joinToString("|") { it.name }
    private val after = "(?:(?:$codes|${names.joinToString("|") { it.first }})\\b|€)"
    private val before = listOfNotNull(
        """(?<!\p{L})(?:$codes)\s*\$?""",
        """(?<!\p{L})(?:US\$|RD\$|C\$|S/\.?)""",
        OWN_SIGNS[main]?.let { """(?<!\p{L})(?-i:$it)\.?""" },
        """[€₡₲$]""",
    ).joinToString("|")

    /** To look for it among other words. */
    val pattern = """(?:(?:$before)\s*$NUMBER(?:\s*$after)?|$NUMBER\s*$after)"""

    fun currencyOf(money: String): Currency {
        val said = money.lowercase()
        CODES.find { it.name.lowercase() in said }?.let { return it }
        CLEAR_SIGNS.find { it.first.lowercase() in said }?.let { return it.second }
        names.find { it.first in said }?.let { return it.second }
        // Where the money of the country is not written with it, it is the dollar.
        return if ('$' in said && !main.symbol.endsWith('$')) Currency.USD else main
    }

    companion object {
        @Volatile
        private var last = BankMoney(Currency.COP)

        /** For who is in. It is only made again when they change their currency. */
        fun ofMain(): BankMoney = last.takeIf { it.main == mainCurrency() } ?: BankMoney(mainCurrency()).also { last = it }
    }
}

/** `12.345,67`, `12,345.67`, `1.250.000` or `45,900`: the last mark is the decimal one unless three digits follow it. */
fun centsOf(text: String): Long? {
    val number = DIGITS.find(text)?.value?.trimEnd('.', ',') ?: return null
    val mark = number.indexOfLast { it == '.' || it == ',' }
    val decimals = if (mark < 0) "" else number.substring(mark + 1)
    val isDecimal = decimals.length in 1..2 && number.count { it == number[mark] } == 1
    val whole = (if (isDecimal) number.take(mark) else number).filter(Char::isDigit).ifEmpty { "0" }
    if (whole.length > 13) return null
    return (whole.toLong() * 100 + if (isDecimal) decimals.padEnd(2, '0').toLong() else 0).takeIf { it > 0 }
}
