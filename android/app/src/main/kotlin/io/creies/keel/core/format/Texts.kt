package io.creies.keel.core.format

/** «Nequi, Nu y Rappi», «Nu e Itaú» */
fun List<String>.listed(): String {
    if (size < 2) return firstOrNull().orEmpty()
    val and = if (Regex("h?i(?!e)", RegexOption.IGNORE_CASE).matchesAt(last(), 0)) "e" else "y"
    return "${dropLast(1).joinToString(", ")} $and ${last()}"
}

fun String.capital() = replaceFirstChar { it.uppercase() }

fun pluralize(n: Int, one: String, many: String = one + "s"): String =
    "${groupThousands(n.toString())} ${if (n == 1) one else many}"
