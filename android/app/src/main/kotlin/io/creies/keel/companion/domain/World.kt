package io.creies.keel.companion.domain

import io.creies.keel.core.language.tr

/** What a pet stands on. */
data class Ledge(val id: Any, val top: Double, val left: Double, val right: Double)

/** What there is around a pet and what it is drawn with, in `dp`. */
interface World {
    /** Always there. */
    fun floor(): Ledge

    /** What it can stand on, besides the floor. */
    fun ledges(): List<Ledge>

    /** Where one of them is now, if it is still in sight. */
    fun find(id: Any): Ledge?

    /** On what it is written to the Banker. */
    fun seat(): Ledge?
    fun say(text: String, seconds: Double)

    /** Something small that leaves it: `up` is how high over its feet. */
    fun puff(what: Extra, up: Double)

    /** Whether there was room for one more. */
    fun mess(): Boolean
    fun random(): Double
}

internal fun wordsOf(kind: Kind) = when (kind) {
    Kind.Dog -> listOf(tr("¡Guau!"), tr("¿Jugamos?"), tr("¡Guau, guau!"))
    Kind.Cat -> listOf(tr("Miau"), tr("Prrr…"), tr("¿Y mi comida?"))
    Kind.Dragon -> listOf(tr("¡Grrr!"), tr("¡Fuego!"), tr("Cuido tu tesoro"))
}
