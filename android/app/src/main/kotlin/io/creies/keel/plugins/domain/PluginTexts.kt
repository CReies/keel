package io.creies.keel.plugins.domain

/** The same ones as `web/src/features/plugins/model/plugins.ts`. */

private val COUNT = listOf("", "", " los dos", " los tres", " los cuatro", " los cinco")

/** «Instalar los tres» */
fun installAll(n: Int) = "Instalar${COUNT.getOrNull(n) ?: " todos"}"

/** Where it came from, before or after installing it. */
fun originOf(version: String, author: String, source: PluginSource) =
    "Versión $version, ${if (source == PluginSource.Official) "de la lista oficial. Revisado." else "desde un archivo."} Hecho por $author."

/** What it is for, without repeating its own name: «Cuenta de ahorros. Versión 1.0.0» */
fun Plugin.summary(update: String? = null) =
    listOf(description.removeSuffix("."), if (update == null) "Versión $version" else "Hay una versión nueva, la $update").filter { it.isNotEmpty() }.joinToString(". ")

/** The newer version of a plugin, if there is one. */
fun List<OfferedPlugin>.updateOf(plugin: Plugin) = find { it.id == plugin.id && it.update }?.version
