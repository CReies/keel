package io.creies.keel

import io.creies.keel.companion.domain.Area
import io.creies.keel.companion.domain.BANKER
import io.creies.keel.companion.domain.Company
import io.creies.keel.companion.domain.EGGS
import io.creies.keel.companion.domain.ENOUGH
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.Ledge
import io.creies.keel.companion.domain.Life
import io.creies.keel.companion.domain.Mood
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.State
import io.creies.keel.companion.domain.WIDE
import io.creies.keel.companion.domain.World
import io.creies.keel.companion.domain.chosen
import io.creies.keel.companion.domain.company
import io.creies.keel.companion.domain.eggs
import io.creies.keel.companion.domain.hash
import io.creies.keel.companion.domain.isUnlocked
import io.creies.keel.companion.domain.oneMore
import io.creies.keel.companion.domain.screensOn
import io.creies.keel.companion.domain.spotIn
import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.change
import io.creies.keel.look.domain.outfits
import io.creies.keel.look.domain.worn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val FLOOR = Ledge("floor", 800.0, 0.0, 390.0)
private val SHELF = Ledge("shelf", 500.0, 20.0, 300.0)
private val SEAT = Ledge("seat", 700.0, 10.0, 380.0)

private class Room(var all: List<Ledge> = listOf(SHELF, SEAT), private val luck: () -> Double) : World {
    val told = ArrayList<String>()

    override fun floor() = FLOOR
    override fun ledges() = all
    override fun find(id: Any) = all.find { it.id == id }
    override fun seat() = all.find { it.id == SEAT.id }
    override fun say(text: String, seconds: Double) { told += text }
    override fun puff(what: Extra, up: Double) { told += what.name }
    override fun mess() = told.add("mess")
    override fun random() = luck()
}

/** Always the same luck for the same number. */
private fun luck(seed: Long): () -> Double {
    var n = seed
    return {
        n = n * 16807 % 2147483647
        (n - 1) / 2147483646.0
    }
}

private fun Life.live(seconds: Double, each: () -> Unit = {}) = repeat((seconds / 0.033).toInt() + 1) {
    step(0.033)
    each()
}

/** The same as in `web/src/features/companion/model`. */
class CompanionTest {
    @Test
    fun `whatever it does, it stays on the screen and does all it knows`() {
        val seen = HashSet<State>()
        for (pet in Pet.entries) {
            val life = Life(pet, Room(luck = luck(pet.id.length * 991L + 7)))
            life.live(600.0) {
                seen += life.state
                assertTrue("${life.x}", life.x >= WIDE / 2 - 1 && life.x <= 390 - WIDE / 2 + 1)
                assertTrue("${life.y}", life.y <= FLOOR.top)
                life.frame
            }
        }
        assertEquals(setOf(State.Fall, State.Lie, State.Run, State.Sit, State.Squat, State.Walk), seen)
    }

    @Test
    fun `in the chat it goes to its corner, over what is written, and stays there`() {
        for (seed in 1L until 30) {
            val life = Life(Pet.Calico, Room(luck = luck(seed * 77)))
            life.live(seed % 12.0)
            life.visit(true)
            life.live(12.0)
            assertEquals(listOf(SEAT.right - WIDE / 2, SEAT.top, -1, State.Sit), listOf(life.x, life.y, life.direction, life.state))
        }
    }

    @Test
    fun `dropped, it lands on what is under it, and it falls when that is gone`() {
        val room = Room { 0.5 }
        val life = Life(Pet.Mutt, room)
        life.hold(350.0, 200.0)
        life.drop(0.0, 0.0)
        life.live(1.0)
        assertEquals(SEAT.top, life.y, 0.0)
        life.hold(150.0, 480.0)
        assertEquals(Frame.Held0, life.frame)
        life.drop(0.0, 0.0)
        life.live(0.4)
        assertEquals(SHELF.top, life.y, 0.0)
        room.all = emptyList()
        life.live(1.5)
        assertEquals(FLOOR.top, life.y, 0.0)
    }

    @Test
    fun `it answers when it is touched, and the dragon with fire`() {
        for ((pet, puff) in listOf(Pet.Siamese to "Heart", Pet.Dragon to "Fire0")) {
            val room = Room { 0.3 }
            val life = Life(pet, room)
            life.poke()
            assertEquals(2, room.told.size)
            assertTrue(puff in room.told)
            assertEquals(State.Poke, life.state)
        }
    }

    @Test
    fun `without animations it does not move, except to where it is put`() {
        val life = Life(Pet.Collie, Room(luck = luck(5)))
        life.beStill(true)
        val at = listOf(life.x, life.y, Frame.Sit0)
        life.live(120.0) { assertEquals(at, listOf(life.x, life.y, life.frame)) }
        life.poke()
        assertEquals(State.Sit, life.state)
        life.hold(150.0, 300.0)
        life.drop(0.0, 0.0)
        assertEquals(listOf(SHELF.top, State.Sit), listOf(life.y, life.state))
        life.visit(true)
        assertEquals(listOf(SEAT.right - WIDE / 2, SEAT.top), listOf(life.x, life.y))
    }

    @Test
    fun `it says what happens in the chat once`() {
        val room = Room { 0.5 }
        val life = Life(Pet.Mutt, room)
        listOf(Mood.Thinking, Mood.Thinking, Mood.Asking, Mood.Happy).forEach(life::feel)
        assertEquals(listOf("Mmm…", "¿Así está bien?", "¡Listo!", "Heart"), room.told)
    }

    @Test
    fun `the egg is in the same screen as in the web`() {
        assertEquals(3748093339u, hash("2027-01-02 1 /cuentas"))
        assertEquals(
            listOf("/tarjetas", "/inversiones", "/programados", "/cuotas", "/ajustes", "/objetivos", "/prestamos", "/presupuestos", "/", "/cuentas"),
            screensOn("2027-01-02", 1),
        )
        assertEquals("/programados", screensOn("2027-06-15", 4).first())
    }

    @Test
    fun `the egg is never over anything, nor there without room`() {
        val area = Area(0.0, 0.0, 390.0, 700.0)
        val taken = listOf(Area(0.0, 0.0, 390.0, 300.0), Area(0.0, 300.0, 200.0, 600.0))
        for (seed in 0u until 200u) {
            val spot = spotIn(area, taken, seed)!!
            assertTrue(spot.left >= 0 && spot.right <= 390 && spot.bottom <= 700)
            assertTrue(taken.none(spot::touches))
        }
        assertNull(spotIn(area, listOf(area), 3u))
    }

    @Test
    fun `the fifth egg is the last one`() {
        var s = LookState()
        for (i in 1..ENOUGH) {
            assertFalse(s.isUnlocked)
            s = s.change(oneMore(s), i.toLong())
            assertEquals(i, s.eggs)
        }
        assertTrue(s.isUnlocked)
        assertEquals(ENOUGH, s.change(oneMore(s), 9).eggs)
    }

    @Test
    fun `only the name, only the pet or nothing, and none of it is a theme`() {
        fun after(name: String, pet: Pet?) = LookState().change(chosen(name, pet), 1)
        assertEquals(Company(asked = false), LookState().company)
        assertEquals(Company(asked = true, name = "Nube"), after(" Nube ", null).company)
        assertEquals(Company(asked = true, pet = Pet.Dragon), after("", Pet.Dragon).company)
        assertEquals(Company(asked = true), after("  ", null).company)
        assertTrue(after("Nube", Pet.Calico).outfits.none { it.name == "Nube" })
        assertEquals(LookState().worn, after("Nube", Pet.Calico).worn)
        val newer = LookState().change(mapOf(EGGS to LookPiece("golden"), BANKER to LookPiece("unicorn", "Nube")), 1)
        assertEquals(0 to Company(asked = true, name = "Nube"), newer.eggs to newer.company)
    }
}
