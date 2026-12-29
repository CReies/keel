package io.creies.keel.companion.domain

import io.creies.keel.core.language.tr
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

private const val WALKS = 58.0
private const val RUNS = 190.0
private const val FASTEST = 900.0
private const val FARTHEST = 330.0
private const val FOREVER = Double.POSITIVE_INFINITY

/** Between one mess and the next. */
private const val CLEAN = 90.0

/**
 * What a pet does, without knowing what it is drawn on. It stands on ledges: what there is on the screen, or
 * the floor. In `dp` and seconds. The web has the same life, in `life.ts`.
 */
class Life(private val friend: Friend, private val world: World) {
    private val breathesFire = friend.gives == Gift.Fire
    var x = 0.0
        private set
    var y = 0.0
        private set

    /** 1 to the right and -1 to the left. */
    var direction = 1
        private set
    var state = State.Sit
        private set

    /** Since it is in this state. */
    private var clock = 0.0
    private var age = 0.0

    /** What it stands on. */
    private var on: Any
    private var until = 1.0
    private var goal = 0.0
    private var flight = Flight()

    /** What it leaps to: on its way it goes through the rest. */
    private var aim: Any? = null
    private var talks = 0.0
    private var messy = 0.0
    private var inChat = false
    private var greeted = false
    private var mood = Mood.Calm
    private var still = false

    init {
        val floor = world.floor()
        on = floor.id
        x = within(floor, floor.left + (floor.right - floor.left) * (0.25 + world.random() * 0.5))
        y = floor.top
    }

    /** Whether it has to be drawn often. */
    val isMoving get() = (state != State.Sit && state != State.Lie) || talks > 0

    val frame get() = frameOf(state, clock, age, breathesFire, mood, isTalking = talks > 0, isStill = still)

    /** How high it is over where it stands, while it jumps for joy. */
    val hop get() = if (state == State.Poke && !breathesFire) abs(sin(clock * 9)) * 15 else 0.0

    /** Without animations it only sits where it is put. */
    fun beStill(value: Boolean) {
        still = value
        if (value && state != State.Held) settle()
    }

    fun visit(chat: Boolean) {
        if (inChat == chat) return
        inChat = chat
        greeted = false
        if (!chat) mood = Mood.Calm
        if (still) return settle()
        if (state != State.Held && state != State.Fall) go(State.Sit, if (chat) 0.15 else 0.6)
    }

    /** What happens in the chat. */
    fun feel(value: Mood) {
        if (mood == value) return
        mood = value
        when (value) {
            Mood.Calm -> say("", 0.0)
            Mood.Thinking -> say(tr("Mmm…"), 60.0)
            Mood.Asking -> say(tr("¿Así está bien?"), 4.0)
            Mood.Happy -> {
                say(tr("¡Listo!"), 2.0)
                jump()
            }
        }
    }

    fun poke() {
        val words = friend.says
        say(words[if (world.random() < 0.6) 0 else (world.random() * words.size).toInt()], 1.5)
        jump()
    }

    /** From now on it is where the finger is, until it is dropped. */
    fun hold(x: Double, y: Double) {
        if (state != State.Held) {
            go(State.Held, FOREVER)
            say(tr("¡Epa!"), 0.9)
        }
        this.x = x
        this.y = y
    }

    fun drop(vx: Double, vy: Double) {
        aim = null
        flight = Flight(between(vx, -FASTEST, FASTEST) * 0.6, between(vy, -FASTEST, FASTEST) * 0.6)
        go(State.Fall, FOREVER)
        if (still) land(highest(world.ledges(), x) { it >= y - TALL / 2 } ?: world.floor())
    }

    fun step(seconds: Double) {
        clock += seconds
        age += seconds
        talks = (talks - seconds).coerceAtLeast(0.0)
        if (state == State.Held) return
        if (state == State.Fall) return fall(seconds)
        // What it stood on may be gone.
        val ledge = ground() ?: return if (still) land(world.floor()) else go(State.Fall, FOREVER)
        y = ledge.top
        when {
            still -> x = within(ledge, x)
            state == State.Walk || state == State.Run -> advance(seconds, ledge)
            else -> rest(seconds, ledge)
        }
    }

    private fun rest(seconds: Double, ledge: Ledge) {
        x = within(ledge, x)
        if (state == State.Lie && floor(clock / 1.6) != floor((clock - seconds) / 1.6)) world.puff(Extra.Sleepy, 30.0)
        if (clock < until) return
        if (state == State.Squat && world.mess()) {
            messy = age
            walkTo(x + direction * 90, ledge, State.Run)
        } else decide(ledge)
    }

    private fun go(next: State, seconds: Double) {
        state = next
        clock = 0.0
        until = seconds
    }

    private fun say(text: String, seconds: Double) {
        talks = seconds
        world.say(text, seconds)
    }

    private fun jump() {
        if (still || state == State.Fall || state == State.Held) return
        go(State.Poke, 1.05)
        friend.gives.let { world.puff(it.drawing, it.up) }
    }

    private fun ground() = world.floor().takeIf { it.id == on } ?: world.find(on)

    private fun walkTo(x: Double, ledge: Ledge, how: State) {
        goal = within(ledge, x)
        go(how, 20.0)
    }

    private fun advance(seconds: Double, ledge: Ledge) {
        goal = within(ledge, goal)
        val left = goal - x
        val step = (if (state == State.Run) RUNS else WALKS) * seconds
        if (abs(left) > 1) direction = if (left < 0) -1 else 1
        x += sign(left) * min(step, abs(left))
        if (abs(left) <= step || clock > until) decide(ledge)
    }

    /** In an arc, to stand on something. */
    private fun leap(to: Ledge, x: Double) {
        flight = arc(this.x, y, within(to, x), to.top)
        direction = if (flight.vx < 0) -1 else 1
        aim = to.id
        go(State.Fall, FOREVER)
    }

    private fun fall(seconds: Double) {
        val before = y
        val floor = world.floor()
        val next = fly(x, y, flight, floor, seconds)
        x = next.x
        y = next.y
        if (flight.vy <= 0) return
        val ledges = aim?.let { listOfNotNull(world.find(it)) } ?: world.ledges()
        val hit = highest(ledges, x) { before <= it + 4 && y >= it }
        if (hit != null) land(hit) else if (y >= floor.top) land(floor)
    }

    private fun land(ledge: Ledge) {
        val hard = flight.vy > 700
        flight = Flight()
        aim = null
        on = ledge.id
        y = ledge.top
        x = within(ledge, x)
        if (hard && !still) world.puff(Extra.Spark, 6.0)
        go(State.Sit, if (inChat) 0.1 else 0.7)
    }

    /** At once, where it has to be. */
    private fun settle() {
        val seat = if (inChat) world.seat() else null
        if (seat != null) x = seat.right - HALF
        land(seat ?: ground() ?: world.floor())
        if (seat != null) direction = -1
    }

    private fun decide(ledge: Ledge) {
        if (inChat) return attend(ledge)
        fun anywhere() = ledge.left + world.random() * (ledge.right - ledge.left)
        val n = world.random()
        when {
            n < 0.44 -> walkTo(anywhere(), ledge, if ((n < 0.36) == (friend.pace == Pace.Walks)) State.Walk else State.Run)
            n < 0.7 -> go(State.Sit, 2 + world.random() * 4)
            n < 0.84 -> go(State.Lie, 6 + world.random() * 8)
            n < 0.89 && age - messy > CLEAN -> go(State.Squat, 2.2)
            else -> climb(ledge)
        }
    }

    private fun climb(ledge: Ledge) {
        val floor = world.floor()
        val near = world.ledges().filter { it.id != ledge.id && abs(it.top - y) < FARTHEST }
        val goesDown = ledge.id != floor.id && (world.random() < 0.4 || near.isEmpty())
        val to = if (goesDown) floor else near.getOrNull((world.random() * near.size).toInt())
        if (to != null) leap(to, x + (world.random() - 0.5) * 160) else go(State.Sit, 2.0)
    }

    /** In the chat, it goes to its corner and stays there with whoever writes. */
    private fun attend(ledge: Ledge) {
        val seat = world.seat() ?: return go(State.Sit, 1.0)
        val corner = seat.right - HALF
        if (ledge.id == seat.id) return sitAt(corner, seat)
        val before = within(ledge, corner - 90)
        val isClose = ledge.id != world.floor().id || abs(x - corner) < 130 || abs(before - x) < 8
        if (isClose) leap(seat, corner) else walkTo(before, ledge, State.Run)
    }

    private fun sitAt(corner: Double, seat: Ledge) {
        if (abs(x - corner) > 6) return walkTo(corner, seat, State.Run)
        x = corner
        direction = -1
        if (!greeted && mood == Mood.Calm) say(tr("¡Hola!"), 2.0)
        greeted = true
        go(State.Sit, 3.0)
    }
}
