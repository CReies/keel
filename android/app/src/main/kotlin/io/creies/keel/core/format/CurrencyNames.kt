package io.creies.keel.core.format

import java.text.Collator
import java.util.Locale

/** Those used without cents. An amount in one of them is still kept in cents. */
private val WHOLE = setOf(
    Currency.BIF, Currency.CLP, Currency.DJF, Currency.GNF, Currency.ISK, Currency.JPY, Currency.KMF, Currency.KRW, Currency.PYG,
    Currency.RWF, Currency.UGX, Currency.VND, Currency.VUV, Currency.XAF, Currency.XOF, Currency.XPF,
)
val Currency.hasCents get() = this !in WHOLE

/** How each one is written where it is the main one. The others go with their code. */
private val SIGNS = mapOf(
    Currency.ARS to "$", Currency.BOB to "Bs", Currency.BRL to "R$", Currency.CLP to "$", Currency.CNY to "¥", Currency.COP to "$",
    Currency.CRC to "₡", Currency.CUP to "$", Currency.DOP to "RD$", Currency.EUR to "€", Currency.GBP to "£", Currency.GTQ to "Q",
    Currency.HNL to "L", Currency.JPY to "¥", Currency.MXN to "$", Currency.NIO to "C$", Currency.PAB to "B/.", Currency.PEN to "S/",
    Currency.PYG to "₲", Currency.SVC to "₡", Currency.USD to "$", Currency.UYU to "$", Currency.VES to "Bs.", Currency.XAF to "FCFA",
)

/** Next to another main one, without being mistaken for it. */
private val BESIDE = mapOf(Currency.USD to "US$", Currency.EUR to "€", Currency.GBP to "£")

val Currency.symbol: String get() = (if (this == mainCurrency()) SIGNS else BESIDE)[this] ?: name

private fun first(name: String) = name.substringBefore(' ')

/** `pesos` is enough for the main one and for the usual ones, unless it is also what the main one is called. */
private val Currency.isKnownByOneWord: Boolean
    get() {
        val main = mainCurrency()
        return this == main || ((this == Currency.USD || this == Currency.EUR) && first(one) != first(main.one))
    }

/** `pesos`, `dólares`, `pesos mexicanos`. */
val Currency.inWords: String get() = if (isKnownByOneWord) first(many) else many

/** `Pesos`. */
val Currency.label: String get() = inWords.capital()

/** `dólar`, of each one. */
val Currency.unit: String get() = if (isKnownByOneWord) first(one) else one

/** `Peso colombiano (COP)`, to choose it among all. */
val Currency.fullLabel: String get() = "${one.capital()} ($name)"

/** They end in A and are still "el": `el lempira`. */
private val MASCULINE = setOf("lempira", "balboa", "kwacha")

/** `del dólar`, `de la libra esterlina`. */
val Currency.ofUnit: String get() = "${if (isFeminine) "de la" else "del"} $unit"

/** `el dólar`. */
val Currency.theUnit: String get() = "${if (isFeminine) "la" else "el"} $unit"

private val Currency.isFeminine get() = first(unit).let { it.endsWith('a') && it !in MASCULINE }

/** The main one, the usual ones and then the rest by name. */
fun sorted(currencies: Collection<Currency>): List<Currency> {
    val usual = listOf(mainCurrency(), Currency.USD, Currency.EUR)
    val (known, rest) = currencies.distinct().partition { it in usual }
    val inOrder = known.sortedBy(usual::indexOf)
    if (rest.size < 2) return inOrder + rest
    val collator = Collator.getInstance(Locale.forLanguageTag("es"))
    return inOrder + rest.sortedWith { a, b -> collator.compare(a.one, b.one) }
}
