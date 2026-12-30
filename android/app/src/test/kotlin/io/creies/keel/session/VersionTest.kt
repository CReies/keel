package io.creies.keel.session

import io.creies.keel.session.server.mismatch
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test
    fun `tells when the app and the server do not match`() {
        assertNull(mismatch("0.11.0", null))
        assertNull(mismatch("0.11.0", "0.11.4"))
        assertTrue(mismatch("0.11.0", "0.12.0")!!.contains("versión nueva"))
        assertTrue(mismatch("0.11.0", "0.10")!!.contains("anterior"))
    }
}
