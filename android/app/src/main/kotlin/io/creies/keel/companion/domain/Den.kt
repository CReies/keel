package io.creies.keel.companion.domain

import kotlin.math.hypot

/** The door of whoever keeps the Banker company: where it is taken to be put away. The web has the same one, in `den.ts`. */
data class Spot(val x: Double, val y: Double)

/** How big the door is, and from how far it opens. */
const val DOOR = 64.0
const val NEAR = 64.0
private const val APART = 12

/** Over the icon of the Banker. If it is not in sight, in the corner, over the floor. */
fun doorAt(icon: Area?, floor: Ledge): Spot {
    val half = DOOR / 2
    val isSeen = icon != null && icon.right > icon.left && icon.bottom > 0 && icon.top < floor.top + DOOR
    if (!isSeen) return Spot(floor.right - APART - half, floor.top - APART - half)
    // Whole, even next to an edge.
    return Spot(((icon.left + icon.right) / 2).coerceAtLeast(half).coerceAtMost(floor.right - half), ((icon.top + icon.bottom) / 2).coerceAtLeast(half))
}

fun isNear(at: Spot, door: Spot) = hypot(at.x - door.x, at.y - door.y) < NEAR
