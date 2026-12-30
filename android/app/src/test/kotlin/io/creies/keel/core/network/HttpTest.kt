package io.creies.keel.core.network

import io.creies.keel.banker.data.Attached
import io.creies.keel.core.format.Currency
import io.creies.keel.goals.domain.GoalData
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.NewLoan
import io.creies.keel.people.data.PeopleApi
import io.creies.keel.people.data.SessionApi
import io.creies.keel.people.domain.Person
import io.creies.keel.session.server.SessionApis
import io.creies.keel.settings.data.StartOver
import io.creies.keel.settings.data.startOverIfReady
import io.creies.keel.transactions.data.QueuedFile
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.input
import io.creies.keel.transactions.queued
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class Known(override val address: String?, override val token: String?, override val user: String?) : Credentials

class HttpTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val server = MockWebServer()
    private val address get() = server.url("/").toString().removeSuffix("/")
    private val nobody = SessionApi(Http(Known(null, null, null)))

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
        PeopleApi(Http(Known(address, "made-up", "ana"))).sessions()
        val asked = server.takeRequest()
        assertEquals("ana", asked.headers["X-Keel-User"])
        assertEquals("keel_session=made-up", asked.headers["Cookie"])
    }

    @Test
    fun `a session kept from an earlier version does not send its key without encryption to a public name`() {
        val error = failure { PeopleApi(Http(Known("http://10.example.com", "made-up", "ana"))).sessions() }
        assertEquals(OFFLINE, error.code)
        assertTrue(error.message.orEmpty().startsWith("Sin https"))
    }

    private fun made(name: String, content: String): File = File(temporary.root, name).apply { writeText(content) }

    @Test
    fun `a fund sends months and receives the amount of each stage`() = runBlocking {
        val client = SessionApis(Http(Known(address, "made-up", "test-user")))
        val body = """{"id":"g","version":1,"name":"Reserve","kind":"emergency","currency":"COP","target":60000,"months":6,"places":[],"saved":0,"missing":60000,"short":0,"milestones":[{"months":3,"amount":30000,"reached":false}]}"""
        val data = GoalData("Reserve", GoalKind.Emergency, 60000, 6, null, listOf(3L))
        answer(body)
        val goal = client.goals.addGoal("g", Currency.COP, data)
        assertEquals(30000L, goal.milestones.single().amount)
        assertTrue(server.takeRequest().body!!.utf8().contains("\"milestones\":[3]"))
        answer(body)
        client.goals.changeGoal(goal, data.copy(milestones = null))
        assertTrue(server.takeRequest().body!!.utf8().contains("\"milestones\":null"))
        answer(body)
        client.goals.changeGoal(goal, data.copy(milestones = emptyList()))
        assertTrue(server.takeRequest().body!!.utf8().contains("\"milestones\":[]"))
    }

    @Test
    fun `the loan API distinguishes setting keeping and removing the installment`() = runBlocking {
        val client = SessionApis(Http(Known(address, "made-up", "test-user")))
        val body = """{"id":"l","version":1,"name":"Desk","direction":"borrowed","currency":"COP","archived":false,"owed":10000,"repaid":0,"interest":0,"movements":[],"untouched":true,"installment":2500,"installments_left":4}"""
        answer(body)
        val loan = client.loans.addLoan(NewLoan("l", "Desk", LoanDirection.Borrowed, Currency.COP, 10000, "2027-01-10", null, null, null, 2500))
        assertEquals(4, loan.installmentsLeft)
        assertTrue(server.takeRequest().body!!.utf8().contains("\"installment\":2500"))
        val edit = LoanEdit(loan.version, loan.name, null, null, false)
        answer(body)
        client.loans.changeLoan(loan.id, edit)
        assertTrue(server.takeRequest().body!!.utf8().contains("\"installment\":null"))
        answer(body)
        client.loans.changeLoan(loan.id, edit.copy(installment = 0))
        assertTrue(server.takeRequest().body!!.utf8().contains("\"installment\":0"))
    }

    @Test
    fun `starting over needs both confirmations and cancellation forgets either step`() {
        val client = SessionApis(Http(Known(address, "made-up", "test-user")))
        answer("{}")
        val flow = StartOver { runBlocking { client.backups.startOver() } }
        flow.open()
        flow.cancel()
        flow.proceed()
        flow.confirm()
        assertEquals(0, server.requestCount)
        flow.open()
        flow.proceed()
        flow.proceed()
        assertEquals(0, server.requestCount)
        flow.cancel()
        flow.confirm()
        assertEquals(0, server.requestCount)
        flow.open()
        flow.confirm()
        assertEquals(0, server.requestCount)
        flow.proceed()
        flow.confirm()
        flow.confirm()
        assertEquals(1, server.requestCount)
        val sent = server.takeRequest()
        assertEquals("POST", sent.method)
        assertEquals("/api/start-over", sent.url.encodedPath)
        assertEquals("test-user", sent.headers["X-Keel-User"])
    }

    @Test
    fun `starting over checks connectivity and pending work again and clears only after success`() {
        val client = SessionApis(Http(Known(address, "made-up", "test-user")))
        var cleared = 0
        suspend fun remove(online: Boolean = true, entries: List<Queued> = emptyList(), files: List<QueuedFile> = emptyList()) =
            startOverIfReady(online, entries, files, client.backups::startOver) { cleared++ }
        val entry = queued(input())
        val file = QueuedFile(entry.id, FileView("f", "Receipt.pdf", "application/pdf", 12))
        assertEquals("start_over_blocked", failure { remove(online = false) }.code)
        for (pending in listOf(entry, entry.copy(error = ErrorDetail("invalid")), entry.copy(discarded = true))) {
            assertEquals("start_over_blocked", failure { remove(entries = listOf(pending)) }.code)
        }
        assertEquals("start_over_blocked", failure { remove(files = listOf(file)) }.code)
        assertEquals(0, server.requestCount)
        answer("""{"code":"internal"}""", 500)
        assertEquals("internal", failure { remove() }.code)
        assertEquals(0, cleared)
        answer("{}")
        runBlocking { remove() }
        assertEquals(1, cleared)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `photos and the recording that explains them travel together`() = runBlocking {
        answer("""{"id":"c","title":"Lunch","messages":[]}""")
        val files = Attached(listOf(made("1.jpg", "first photo"), made("2.jpg", "second photo")), made("v.ogg", "recording"), 7)
        SessionApis(Http(Known(address, "made-up", "ana"))).assistant.say("c", "m", "", files)
        val asked = server.takeRequest()
        assertEquals("/api/conversations/c/messages", asked.url.encodedPath)
        val body = asked.body!!.utf8()
        for (part in listOf("first photo", "second photo", "recording", "name=\"seconds\"")) assertTrue(part, part in body)
        assertEquals(2, body.split("name=\"photo\"").size - 1)
    }

    @Test
    fun `a file is attached with its identifier and its name`() = runBlocking {
        val saved = """{"id":"t","date":"2027-03-10","kind":"expense","description":"","note":"","tags":[],"version":1,"entries":[],"files":[{"id":"f","name":"Factura ñ.pdf","mime":"application/pdf","size":9}]}"""
        answer(saved)
        val m = SessionApis(Http(Known(address, "made-up", "ana"))).transactions.attach("t", "f", "Factura ñ.pdf", made("f", "a document"))
        assertEquals(listOf("Factura ñ.pdf"), m.files.map { it.name })
        val asked = server.takeRequest()
        assertEquals("/api/transactions/t/files", asked.url.encodedPath)
        val body = asked.body!!.utf8()
        for (part in listOf("name=\"id\"", "filename=\"Factura ñ.pdf\"", "a document")) assertTrue(part, part in body)
    }

    @Test
    fun `without knowing who is in, it does not say`() = runBlocking {
        answer("[]")
        PeopleApi(Http(Known(address, "made-up", null))).sessions()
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
        assertTrue(failure { PeopleApi(Http(Known(address, "made-up", "ana"))).sessions() }.closes)
        answer("""{"code":"admin_only"}""", 403)
        assertFalse(failure { PeopleApi(Http(Known(address, "made-up", "ana"))).users() }.closes)
    }
}
