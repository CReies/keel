package io.creies.keel

import io.creies.keel.companion.domain.Company
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.FRAME_WIDTH
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.Gift
import io.creies.keel.companion.domain.HALF
import io.creies.keel.companion.domain.Ledge
import io.creies.keel.companion.domain.Life
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.PALE
import io.creies.keel.companion.domain.Pace
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.PetPreview
import io.creies.keel.companion.domain.State
import io.creies.keel.companion.domain.World
import io.creies.keel.companion.domain.addRim
import io.creies.keel.companion.domain.chosen
import io.creies.keel.companion.domain.company
import io.creies.keel.companion.domain.label
import io.creies.keel.companion.domain.strollAt
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.errorText
import io.creies.keel.core.network.json
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Always the same luck. */
private class Yard : World {
    val told = ArrayList<String>()
    private var n = 991L

    override fun floor() = Ledge("floor", 800.0, 0.0, 390.0)
    override fun ledges() = emptyList<Ledge>()
    override fun find(id: Any) = null
    override fun seat() = null
    override fun say(text: String, seconds: Double) { told += text }
    override fun puff(what: Extra, up: Double) { told += what.name }
    override fun mess() = true
    override fun random(): Double {
        n = n * 16807 % 2147483647
        return (n - 1) / 2147483646.0
    }
}

/** One that the person brought. The same as in `web/src/features/companion/model/friends.test.ts`. */
class OwnPetTest {
    private val answer = """{"companion":{"id":"own-plum","name":"Plum","version":"1.0.0","author":"Alice","description":"Dragon","says":["Grrr","Fire!"],"pace":"runs","gives":"fire",
        "frames":["walk0","walk1","sit0","sleep0"],"cells":[0,1,0,1,0,1,2,2,2,2,2,3,3,1,1,1,2,2,0],"picture":""},"replaces":null}"""
    private val plum = json.decodeFromString(PetPreview.serializer(), answer).companion

    @Test
    fun `each drawing is in the picture of whoever it is of`() {
        assertEquals(listOf(3, 0), listOf(plum.column(Frame.Sleep1), plum.row))
        assertEquals(plum.cells, Frame.entries.map(plum::column))
        assertEquals(listOf(18, 5), listOf(Pet.Dragon.column(Frame.Roar), Pet.Dragon.row))
        // A server that knows fewer frames than the app.
        assertEquals(0, plum.copy(cells = listOf(0, 1)).column(Frame.Roar))
    }

    @Test
    fun `says how it is in a line, and what it brings`() {
        assertEquals("Dragon. Contesta «Grrr» y suelta fuego.", plum.about())
        assertEquals("¿Quién es? Contesta «Grrr» y suelta corazones.", plum.copy(description = "¿Quién es?", gives = Gift.Hearts).about())
        assertEquals("Contesta «Grrr» y suelta fuego.", plum.copy(description = "").about())
        assertEquals(listOf("Camina 1", "Camina 2", "Sentada", "Dormida"), plum.drawn.map { it.label })
        assertEquals("Puedes tener hasta 12 mascotas tuyas. Quita una antes de agregar otra.", errorText(ErrorDetail("too_many_companions", max = 12)))
    }

    @Test
    fun `it is chosen as those of Keel, and once taken away nobody is there`() {
        val look = LookState().change(chosen("Nube", plum.id), 1)
        assertEquals(Company(asked = true, name = "Nube", pet = "own-plum"), look.company)
        fun friend(own: List<OwnPet>): Friend? = (Pet.entries + own).find { it.id == look.company.pet }
        assertEquals(plum, friend(listOf(plum)))
        assertNull(friend(emptyList()))
    }

    @Test
    fun `it comes and goes without leaving its box`() {
        val seen = HashSet<String>()
        for (i in 0 until 1500) {
            val step = strollAt(i * 0.04, 300.0)
            assertTrue("${step.x}", step.x >= HALF && step.x <= 300 - HALF)
            seen += step.frame.name.trimEnd('0', '1', '2', '3')
        }
        assertEquals(setOf("Blink", "Sit", "Sleep", "Walk"), seen)
        // Not even in one where it hardly fits.
        assertTrue(strollAt(3.0, 40.0).x <= HALF + 1)
    }

    @Test
    fun `the edge goes around each drawing and does not touch the next one`() {
        val width = FRAME_WIDTH * 2
        val ink = 0xff090909.toInt()
        val pixels = IntArray(width * 3)
        fun at(x: Int, y: Int) = y * width + x
        pixels[at(5, 1)] = ink
        pixels[at(FRAME_WIDTH - 1, 1)] = ink
        addRim(pixels, width)
        fun seen(vararg spots: Pair<Int, Int>) = spots.map { (x, y) -> pixels[at(x, y)] }
        assertEquals(listOf(ink, PALE, PALE, PALE, PALE), seen(5 to 1, 4 to 1, 6 to 1, 5 to 0, 5 to 2))
        assertEquals(listOf(0, 0, PALE, 0), seen(4 to 0, 3 to 1, FRAME_WIDTH - 2 to 1, FRAME_WIDTH to 1))
    }

    @Test
    fun `whoever runs more, runs more`() {
        fun time(pace: Pace): Pair<Int, Int> {
            var walked = 0
            var ran = 0
            val life = Life(plum.copy(pace = pace), Yard())
            repeat(27_000) {
                life.step(0.033)
                if (life.state == State.Walk) walked++
                if (life.state == State.Run) ran++
            }
            return walked to ran
        }
        val (walks, runs) = time(Pace.Walks) to time(Pace.Runs)
        assertTrue("$walks $runs", walks.first > walks.second && runs.second > walks.second && runs.first < walks.first)
    }

    @Test
    fun `it answers with its words and what it gives`() {
        for ((gift, puff) in listOf(Gift.Sparks to "Spark", Gift.Fire to "Fire0", Gift.Hearts to "Heart")) {
            val yard = Yard()
            Life(plum.copy(gives = gift), yard).poke()
            assertEquals(2, yard.told.size)
            assertTrue("${yard.told}", yard.told.first() in plum.says && yard.told.last() == puff)
        }
    }
}
