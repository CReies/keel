package io.creies.keel.companion.domain

/** In `dp` each second, and in seconds. */
private const val WALKS = 58.0
private const val SITS = 2.2
private const val SLEEPS = 3.0

class Step(val x: Double, val direction: Int, val frame: Frame)

/** What it shows of itself before it is added: it comes and goes, and between one and the other it sits and sleeps. */
fun strollAt(seconds: Double, width: Double): Step {
    val way = (width - 2 * HALF).coerceAtLeast(1.0)
    val walk = way / WALKS
    val at = seconds % (2 * walk + SITS + SLEEPS)
    fun seen(state: State, clock: Double) = frameOf(state, clock, seconds, breathesFire = false, Mood.Calm, isTalking = false, isStill = false)
    val back = at - walk - SITS
    return when {
        at < walk -> Step(HALF + at * WALKS, 1, seen(State.Walk, at))
        back < 0 -> Step(HALF + way, 1, seen(State.Sit, at - walk))
        back < walk -> Step(HALF + way - back * WALKS, -1, seen(State.Walk, back))
        else -> Step(HALF, -1, seen(State.Lie, back - walk))
    }
}
