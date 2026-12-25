package io.creies.keel

import io.creies.keel.api.Client
import io.creies.keel.api.Credentials
import io.creies.keel.api.Person
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.closes
import io.creies.keel.shared.isSamePerson
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class Known(override val address: String?, override val token: String?, override val user: String?) : Credentials

class ClientTest {
    private val server = MockWebServer()
    private val address get() = server.url("/").toString().removeSuffix("/")
    private val nobody = Client(Known(null, null, null))

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun answer(body: String, code: Int = 200, cookie: String? = null) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json")
            .apply { if (cookie != null) addHeader("Set-Cookie", "keel_session=$cookie; HttpOnly; Path=/") }
            .body(body).build(),
    )

    private fun failure(f: suspend () -> Unit): ApiError = try {
        runBlocking { f() }
        throw AssertionError("it was accepted")
    } catch (e: ApiError) {
        e
    }

    @Test
    fun `each request says whose it is`() = runBlocking {
        answer("[]")
        Client(Known(address, "made-up", "ana")).sessions()
        val asked = server.takeRequest()
        assertEquals("ana", asked.headers["X-Keel-User"])
        assertEquals("keel_session=made-up", asked.headers["Cookie"])
    }

    @Test
    fun `without knowing who is in, it does not say`() = runBlocking {
        answer("[]")
        Client(Known(address, "made-up", null)).sessions()
        assertNull(server.takeRequest().headers["X-Keel-User"])
    }

    @Test
    fun `the name and the password open a session of that person`() = runBlocking {
        answer("""{"configured":true,"active":false}""")
        answer("""{"configured":true,"active":true,"user":{"id":"1","name":"Ana","admin":false}}""", cookie = "new")
        val entry = nobody.login(address, "ana", "a made-up password", "Phone")
        assertEquals("new", entry.token)
        assertEquals(Person("1", "Ana", false), entry.person)
        server.takeRequest()
        val sent = server.takeRequest()
        assertEquals("/api/session", sent.url.encodedPath)
        assertEquals("""{"name":"ana","password":"a made-up password","device":"Phone"}""", sent.body!!.utf8())
        assertNull(sent.headers["Cookie"])
    }

    @Test
    fun `the code of an invitation creates the password`() = runBlocking {
        answer("""{"configured":true,"active":true,"user":{"id":"2","name":"Luis","admin":false}}""", cookie = "new")
        assertEquals("Luis", nobody.setUp(address, "0a1b2c3d4e", "a made-up password", "Phone").person.name)
        val sent = server.takeRequest()
        assertEquals("/api/setup", sent.url.encodedPath)
        assertEquals("""{"code":"0a1b2c3d4e","password":"a made-up password","device":"Phone"}""", sent.body!!.utf8())
    }

    @Test
    fun `a server that knows no users lets nobody in`() {
        answer("""{"configured":true,"active":false}""")
        answer("""{"configured":true,"active":true}""", cookie = "of-the-owner")
        assertEquals("old_server", failure { nobody.login(address, "guest", "a made-up password", "Phone") }.code)
    }

    @Test
    fun `a session of someone else closes this one`() {
        answer("""{"code":"other_user"}""", 409)
        assertTrue(failure { Client(Known(address, "made-up", "ana")).sessions() }.closes)
        answer("""{"code":"admin_only"}""", 403)
        assertFalse(failure { Client(Known(address, "made-up", "ana")).users() }.closes)
    }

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
