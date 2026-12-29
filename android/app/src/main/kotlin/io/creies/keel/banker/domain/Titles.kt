package io.creies.keel.banker.domain

import io.creies.keel.core.language.tr

/** A conversation is called as it starts. Those that start without words have a name of Keel, always kept in Spanish. */
fun titleOf(title: String): String = when (title) {
    "Nota de voz" -> tr("Nota de voz")
    "Foto" -> tr("Foto")
    else -> title
}
