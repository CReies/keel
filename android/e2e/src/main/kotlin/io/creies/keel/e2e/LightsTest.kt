package io.creies.keel.e2e

import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** The themes made of light, apart from the others so that both groups take the same. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LightsTest : Looks() {
    @Test
    fun a_neon() = looksGood("neon")

    @Test
    fun b_glass() = looksGood("glass")
}
