package io.creies.keel

import io.creies.keel.companion.domain.Area
import io.creies.keel.companion.domain.DOOR
import io.creies.keel.companion.domain.Ledge
import io.creies.keel.companion.domain.Spot
import io.creies.keel.companion.domain.doorAt
import io.creies.keel.companion.domain.isNear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as in the web, in `den.test.ts`. */
class DenTest {
    private val floor = Ledge("floor", 700.0, 0.0, 390.0)

    @Test
    fun `the door is over the icon, and whole next to an edge`() {
        assertEquals(Spot(114.0, 214.0), doorAt(Area(100.0, 200.0, 128.0, 228.0), floor))
        assertEquals(Spot(390 - DOOR / 2, DOOR / 2), doorAt(Area(370.0, 4.0, 390.0, 24.0), floor))
        assertEquals("In the bar, under the floor", Spot(340.0, 724.0), doorAt(Area(326.0, 710.0, 354.0, 738.0), floor))
    }

    @Test
    fun `without an icon in sight, it is in the corner, over the floor`() {
        val corner = Spot(346.0, 656.0)
        assertEquals(corner, doorAt(null, floor))
        assertEquals(corner, doorAt(Area(300.0, -80.0, 328.0, -52.0), floor))
        assertEquals(corner, doorAt(Area(0.0, 0.0, 0.0, 0.0), floor))
    }

    @Test
    fun `it opens only from near`() {
        assertTrue(isNear(Spot(40.0, 0.0), Spot(0.0, 40.0)))
        assertFalse(isNear(Spot(60.0, 0.0), Spot(0.0, 60.0)))
    }
}
