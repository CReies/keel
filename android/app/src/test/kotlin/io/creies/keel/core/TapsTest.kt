package io.creies.keel.core

import io.creies.keel.core.design.effects.Taps
import org.junit.Assert.assertEquals
import org.junit.Test

class TapsTest {
    @Test
    fun `only a run of quick taps counts, and then it starts over`() {
        val taps = Taps(3)
        assertEquals(listOf(false, false, true, false, false), listOf(100L, 400, 700, 1000, 1300).map(taps::tap))
        // The run was cut before the third one.
        assertEquals(listOf(false, false, false, false, true), listOf(5000L, 5300, 6100, 6400, 6700).map(taps::tap))
    }
}
