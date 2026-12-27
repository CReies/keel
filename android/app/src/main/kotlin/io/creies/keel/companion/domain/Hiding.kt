package io.creies.keel.companion.domain

/** Where the egg is: in one screen at a time, another one each day and each time it is found. As in the web, that names them. */
private val SCREENS = listOf("/", "/cuentas", "/tarjetas", "/inversiones", "/prestamos", "/cuotas", "/objetivos", "/presupuestos", "/programados", "/ajustes")

/** The same number on every device for the same text. */
fun hash(text: String): UInt {
    var h = 0x811c9dc5u
    for (c in text) h = (h xor c.code.toUInt()) * 0x01000193u
    h = (h xor (h shr 15)) * 0x2c1b3c6du
    return h xor (h shr 13)
}

/** The screens, from the first one where it hides to the last one where it would if it did not fit in the others. */
fun screensOn(day: String, found: Int): List<String> = SCREENS.sortedBy { hash("$day $found $it") }

data class Area(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun touches(o: Area) = right > o.left && left < o.right && bottom > o.top && top < o.bottom
}

/** What a finger needs. */
const val SPOT = 44
private const val STEP = 14

fun spotAt(left: Double, top: Double) = Area(left, top, left + SPOT, top + SPOT)

/** An empty place inside of `area`, always the same one for the same `seed`, or none. */
fun spotIn(area: Area, taken: List<Area>, seed: UInt): Area? {
    val free = ArrayList<Area>()
    var top = area.top
    while (top + SPOT <= area.bottom) {
        val near = taken.filter { it.bottom > top && it.top < top + SPOT }
        var left = area.left
        while (left + SPOT <= area.right) {
            val spot = spotAt(left, top)
            if (near.none(spot::touches)) free += spot
            left += STEP
        }
        top += STEP
    }
    return if (free.isEmpty()) null else free[(seed % free.size.toUInt()).toInt()]
}
