package io.creies.keel.companion.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How it goes through the air and what it steps on. */
private const val GRAVITY = 1500.0
internal const val HALF = WIDE / 2.0

internal class Flight(var vx: Double = 0.0, var vy: Double = 0.0)
internal class Point(val x: Double, val y: Double)

internal fun between(n: Double, low: Double, high: Double) = min(max(n, low), max(low, high))

/** With both feet on it. */
internal fun within(l: Ledge, x: Double) = if (l.right - l.left < WIDE) (l.left + l.right) / 2 else between(x, l.left + HALF, l.right - HALF)

/** To rise a little over the highest of the two and come down there. */
internal fun arc(x: Double, y: Double, toX: Double, toY: Double): Flight {
    val peak = min(y, toY) - 34
    val up = sqrt(2 * GRAVITY * (y - peak))
    val time = up / GRAVITY + sqrt(2 * (toY - peak) / GRAVITY)
    return Flight((toX - x) / time, -up)
}

/** Where it is after that time. It bounces on the sides of the screen. */
internal fun fly(x: Double, y: Double, flight: Flight, floor: Ledge, seconds: Double): Point {
    flight.vy += GRAVITY * seconds
    val next = x + flight.vx * seconds
    val inside = within(floor, next)
    if (inside != next) flight.vx *= -0.4
    return Point(inside, y + flight.vy * seconds)
}

internal fun highest(ledges: List<Ledge>, x: Double, isThere: (top: Double) -> Boolean) = ledges.filter { isThere(it.top) && x > it.left && x < it.right }.minByOrNull { it.top }
