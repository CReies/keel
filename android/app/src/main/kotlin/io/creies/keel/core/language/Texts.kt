package io.creies.keel.core.language

import android.icu.text.PluralRules

/** By the Spanish text, its translation. What is counted has a form for each case of the language. */
class Catalog(val texts: Map<String, String> = emptyMap(), val plurals: Map<String, Map<String, String>> = emptyMap())

/** The one everything is written in. Many texts are read once, so with another one the app starts again. */
var language: Language = Language.Es
    private set
private var catalog = Catalog()

fun speak(l: Language, c: Catalog) {
    language = l
    catalog = c
}

private val HOLE = Regex("""\{(\w+)\}""")

/** The text in the language of who reads, with its values in place. It is written in Spanish, and one that is missing stays that way. */
fun tr(text: String, vararg values: Pair<String, Any?>): String {
    val said = catalog.texts[text] ?: text
    if (values.isEmpty()) return said
    return HOLE.replace(said) { hole -> values.firstOrNull { it.first == hole.groupValues[1] }?.second?.toString() ?: hole.value }
}

/** `movimiento` or `movimientos`, as many as there are. */
fun plural(n: Int, one: String, many: String = one + "s"): String {
    val forms = catalog.plurals[one] ?: return if (n == 1) one else many
    return forms[PluralRules.forLocale(language.locale).select(n.toDouble())] ?: forms["other"] ?: many
}
