package io.creies.keel.importing.domain

internal fun FoundCategory.key(child: String = "") = "$kind\u0000$name\u0000$child"

/** The subcategories begin chosen and the rest do not: Keel already has its own main ones. */
fun choose(found: List<FoundCategory>, changed: Set<String>): List<ChosenCategory> =
    found.mapNotNull { c ->
        c.children.filter { !it.exists && c.key(it.name) !in changed }.map { it.name }.takeIf { it.isNotEmpty() }?.let { ChosenCategory(c.name, c.kind, it) }
    } + found.filter { !it.exists && it.children.isEmpty() && it.key() in changed }.map { ChosenCategory(it.name, it.kind, emptyList()) }
