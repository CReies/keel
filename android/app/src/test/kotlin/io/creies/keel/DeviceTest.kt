package io.creies.keel

import io.creies.keel.api.Person
import io.creies.keel.shared.isSamePerson
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTest {
    @Test
    fun `the phone knows whether who gets in was here before`() {
        val admin = Person("1", "Ana", true)
        val guest = Person("2", "Luis", false)
        assertTrue(isSamePerson("1", true, admin))
        assertFalse(isSamePerson("1", true, guest))
        // With a single user, it was the administrator.
        assertTrue(isSamePerson(null, true, admin))
        assertFalse(isSamePerson(null, true, guest))
        assertFalse(isSamePerson(null, false, admin))
    }
}
