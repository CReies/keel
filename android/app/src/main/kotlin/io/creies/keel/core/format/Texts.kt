package io.creies.keel.core.format

fun String.capital() = replaceFirstChar { it.uppercase() }

fun pluralize(n: Int, one: String, many: String = one + "s"): String =
    "${groupThousands(n.toString())} ${if (n == 1) one else many}"
