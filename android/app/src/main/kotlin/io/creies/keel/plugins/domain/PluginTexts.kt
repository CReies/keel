package io.creies.keel.plugins.domain

import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.format.listed
import io.creies.keel.core.language.tr

/** The same ones as `web/src/features/plugins/model/plugins.ts`. */

/** «Instalar los 3» */
fun installAll(n: Int) = if (n == 1) tr("Instalar") else tr("Instalar los {count}", "count" to n)

/** Where it came from, before or after installing it. */
fun originOf(version: String, author: String, source: PluginSource) =
    listOf(
        if (source == PluginSource.Official) tr("Versión {version}, de la lista oficial. Revisado.", "version" to version) else tr("Versión {version}, desde un archivo.", "version" to version),
        tr("Hecho por {author}.", "author" to author),
    ).joinToString(" ")

/** What it is for, without repeating its own name: «Cuenta de ahorros. Versión 1.0.0» */
fun Plugin.summary(update: String? = null) =
    listOf(description.removeSuffix("."), if (missesKey) tr("Falta su clave") else "", if (update == null) tr("Versión {version}", "version" to version) else tr("Hay una versión nueva, la {update}", "update" to update)).filter { it.isNotEmpty() }.joinToString(". ")

/** Its site asks for a key and Keel has none that works. */
val Plugin.missesKey get() = prices?.key.let { it != null && it.state != KeyState.Saved }

/** The statements it understands: of banks or of platforms. */
val Plugin.reads get() = products.map { it.name } + platforms

/** «Lee Nequi. Trae precios de códigos como ABC.» */
fun Plugin.does() = listOfNotNull(reads.takeIf { it.isNotEmpty() }?.let { tr("Lee {listed}.", "listed" to it.listed()) }, prices?.let { tr("Trae precios de códigos como {example}.", "example" to it.example) }).joinToString(" ")

/** The newer one that would replace a plugin, if there is one. */
fun List<OfferedPlugin>.updateOf(plugin: Plugin) = find { it.id == plugin.id && it.update }
