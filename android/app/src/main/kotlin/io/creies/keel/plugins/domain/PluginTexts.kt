package io.creies.keel.plugins.domain

import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.format.listed

/** The same ones as `web/src/features/plugins/model/plugins.ts`. */

private val COUNT = listOf("", "", " los dos", " los tres", " los cuatro", " los cinco")

/** «Instalar los tres» */
fun installAll(n: Int) = "Instalar${COUNT.getOrNull(n) ?: " todos"}"

/** Where it came from, before or after installing it. */
fun originOf(version: String, author: String, source: PluginSource) =
    "Versión $version, ${if (source == PluginSource.Official) "de la lista oficial. Revisado." else "desde un archivo."} Hecho por $author."

/** What it is for, without repeating its own name: «Cuenta de ahorros. Versión 1.0.0» */
fun Plugin.summary(update: String? = null) =
    listOf(description.removeSuffix("."), if (missesKey) "Falta su clave" else "", if (update == null) "Versión $version" else "Hay una versión nueva, la $update").filter { it.isNotEmpty() }.joinToString(". ")

/** Its site asks for a key and Keel has none that works. */
val Plugin.missesKey get() = prices?.key.let { it != null && it.state != KeyState.Saved }

/** The statements it understands: of banks or of platforms. */
val Plugin.reads get() = products.map { it.name } + platforms

/** «Lee Nequi. Trae precios de códigos como ABC.» */
fun Plugin.does() = listOfNotNull(reads.takeIf { it.isNotEmpty() }?.let { "Lee ${it.listed()}." }, prices?.let { "Trae precios de códigos como ${it.example}." }).joinToString(" ")

/** The newer one that would replace a plugin, if there is one. */
fun List<OfferedPlugin>.updateOf(plugin: Plugin) = find { it.id == plugin.id && it.update }
