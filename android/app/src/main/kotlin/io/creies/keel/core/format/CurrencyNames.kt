package io.creies.keel.core.format

import io.creies.keel.core.language.Language
import io.creies.keel.core.language.language
import java.text.Collator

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

/** Out of Spanish, the name that the phone gives it. */
private val Currency.foreign: String?
    get() = if (language == Language.Es) null else runCatching { java.util.Currency.getInstance(name).getDisplayName(language.locale) }.getOrDefault(name)

/** `peso colombiano`. */
val Currency.official: String get() = foreign ?: one

/** `pesos` is enough for the main one and for the usual ones, unless it is also what the main one is called. */
private val Currency.isKnownByOneWord: Boolean
    get() {
        val main = mainCurrency()
        return this == main || ((this == Currency.USD || this == Currency.EUR) && first(one) != first(main.one))
    }

/** `pesos`, `dólares`, `pesos mexicanos`. The phone only knows the name of one: in other languages, its code. */
val Currency.inWords: String get() = if (language != Language.Es) name else if (isKnownByOneWord) first(many) else many

/** `Pesos`. */
val Currency.label: String get() = inWords.capital()

/** `dólar`, of each one. */
val Currency.unit: String get() = foreign ?: if (isKnownByOneWord) first(one) else one

/** `Peso colombiano (COP)`, to choose it among all. */
val Currency.fullLabel: String get() = "${official.capital()} ($name)"

/** They end in A and are still "el": `el lempira`. */
private val MASCULINE = setOf("lempira", "balboa", "kwacha")

/** `del dólar`, `de la libra esterlina`. Other languages have cases and genders of their own: there, its code. */
val Currency.ofUnit: String get() = if (language == Language.Es) "${if (isFeminine) "de la" else "del"} $unit" else name

/** `el dólar`. */
val Currency.theUnit: String get() = if (language == Language.Es) "${if (isFeminine) "la" else "el"} $unit" else name

private val Currency.isFeminine get() = first(unit).let { it.endsWith('a') && it !in MASCULINE }

/** The main one, the usual ones and then the rest by name. */
fun sorted(currencies: Collection<Currency>): List<Currency> {
    val usual = listOf(mainCurrency(), Currency.USD, Currency.EUR)
    val (known, rest) = currencies.distinct().partition { it in usual }
    val inOrder = known.sortedBy(usual::indexOf)
    if (rest.size < 2) return inOrder + rest
    val collator = Collator.getInstance(language.locale)
    return inOrder + rest.sortedWith { a, b -> collator.compare(a.official, b.official) }
}
