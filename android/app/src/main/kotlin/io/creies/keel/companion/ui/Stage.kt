package io.creies.keel.companion.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.Ledge
import io.creies.keel.companion.domain.Life
import io.creies.keel.companion.domain.State
import io.creies.keel.companion.domain.World
import io.creies.keel.core.language.tr
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val FLOOR = "floor"
private const val MESSES = 2

/** Between two pictures, in milliseconds: while it moves and at rest. */
private const val OFTEN = 30L
private const val SELDOM = 200L

/** How long what it leaves lasts, in milliseconds. */
internal const val PUFF = 1000L
private const val MESS = 25_000L
private const val OFFER = 3500L

/** One of the small drawings, with its feet there. A mess goes with the page: `drift` is where that was. */
internal class Small(val what: Extra, val x: Double, val y: Double, val direction: Int, val born: Long, val drift: Float = 0f)

/** Puts a life on the page. Only from the main thread. */
internal class Stage(friend: Friend, private val around: Surroundings, private val drift: Drift) : World {
    val life = Life(friend, this)

    /** It changes with each picture: whoever draws reads it. */
    var beat by mutableIntStateOf(0)
        private set
    var words by mutableStateOf<String?>(null)
        private set

    /** For a while, how to put it away. */
    var offers by mutableStateOf(false)
        private set

    /** Where it is grabbed: it stays there while the finger holds it. */
    var gripX by mutableStateOf(life.x)
        private set
    var gripY by mutableStateOf(life.y)
        private set
    val puffs = mutableStateListOf<Small>()
    val messes = mutableStateListOf<Small>()

    private var quietAt = 0L
    private var hideAt = 0L
    private val nudges = Channel<Unit>(Channel.CONFLATED)

    fun nudge() {
        nudges.trySend(Unit)
    }

    /** Thirty times a second is enough, and at rest much less. Out of sight there are no frames. */
    suspend fun live() {
        var last = SystemClock.uptimeMillis()
        while (true) {
            if (life.isMoving || puffs.isNotEmpty()) delay(OFTEN) else withTimeoutOrNull(SELDOM) { nudges.receive() }
            withFrameNanos {}
            val now = SystemClock.uptimeMillis()
            var left = min(now - last, SELDOM * 3 / 2) / 1000.0
            last = now
            // In small steps, not to go through what it falls on.
            while (left > 0) {
                life.step(min(left, 0.05))
                left -= 0.05
            }
            expire(now)
            show()
        }
    }

    private fun expire(now: Long) {
        if (now > quietAt) words = null
        if (now > hideAt) offers = false
        puffs.removeAll { now - it.born > PUFF }
        messes.removeAll { now - it.born > MESS }
    }

    private fun show() {
        if (life.state != State.Held) {
            gripX = life.x
            gripY = life.y
        }
        beat++
    }

    fun poke() {
        life.poke()
        offers = true
        hideAt = SystemClock.uptimeMillis() + OFFER
        nudge()
    }

    fun clean(mess: Small) {
        messes.remove(mess)
        say(tr("Uy, gracias"), 1.5)
        nudge()
    }

    fun shiftOf(mess: Small) = drift.y - mess.drift

    override fun floor() = Ledge(FLOOR, around.bottom, 0.0, around.width)

    override fun ledges() = around.ledges()

    override fun find(id: Any) = around.find(id)

    override fun seat() = around.seat()

    override fun say(text: String, seconds: Double) {
        words = text.ifEmpty { null }
        quietAt = SystemClock.uptimeMillis() + (seconds * 1000).toLong()
    }

    override fun puff(what: Extra, up: Double) {
        val x = if (what == Extra.Fire0) life.x + life.direction * 44 else life.x + 8
        puffs += Small(what, x, life.y - up, life.direction, SystemClock.uptimeMillis())
    }

    override fun mess(): Boolean {
        if (messes.size >= MESSES) return false
        messes += Small(Extra.Poop, life.x - life.direction * 24, life.y, 1, SystemClock.uptimeMillis(), drift.y)
        return true
    }

    override fun random() = Random.nextDouble()
}
