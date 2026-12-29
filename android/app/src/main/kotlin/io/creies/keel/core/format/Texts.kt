package io.creies.keel.core.format

import io.creies.keel.core.language.Language
import io.creies.keel.core.language.language
import io.creies.keel.core.language.plural
import io.creies.keel.core.language.tr

/** «Nequi, Nu y Rappi», «Nu e Itaú» */
fun List<String>.listed(): String {
    if (size < 2) return firstOrNull().orEmpty()
    if (language != Language.Es) return tr("{names} y {last}", "names" to dropLast(1).joinToString(", "), "last" to last())
    val and = if (Regex("h?i(?!e)", RegexOption.IGNORE_CASE).matchesAt(last(), 0)) "e" else "y"
    return "${dropLast(1).joinToString(", ")} $and ${last()}"
}

fun String.capital() = replaceFirstChar { it.uppercase() }

/** A name of a button or a kind, inside a sentence. German keeps its capitals. */
fun String.inside() = if (language == Language.De) this else lowercase()

fun pluralize(n: Int, one: String, many: String = one + "s"): String =
    "${groupThousands(n.toString())} ${plural(n, one, many)}"
