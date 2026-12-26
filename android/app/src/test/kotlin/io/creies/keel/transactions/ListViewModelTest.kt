package io.creies.keel.transactions

import io.creies.keel.core.network.ApiError
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.ui.KeptHere
import io.creies.keel.transactions.ui.ListViewModel
import io.creies.keel.transactions.ui.QueuedViewModel
import io.creies.keel.transactions.ui.QueuedWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private fun recorded(vararg ids: String) = ids.map { asTransaction(input(it)) }

class ListViewModelTest {
    @get:Rule
    val fake = FakeTools()
    private val recent = MutableStateFlow<List<Transaction>?>(recorded("a"))
    private val queued = MutableStateFlow<List<Queued>>(emptyList())
    private val changes = MutableStateFlow(0)

    private val asked = mutableListOf<Triple<String, String?, Int>>()
    private var answer: (before: String?) -> TransactionPage = { TransactionPage(recorded("a", "b"), "next") }

    private fun list(filter: Filter = Filter()) = ListViewModel(
        filter, KeptHere(recent, MutableStateFlow(null), queued), fake.link, changes,
        ask = { f, before, limit ->
            asked += Triple(f.text, before, limit)
            answer(before)
        },
        onFailure = { fake.failures += it.code },
    )

    private fun ListViewModel.watched() = also { fake.scope.launch { watch() } }
    private fun ListViewModel.ids() = state.value.days?.flatMap { it.second }?.map { it.id }

    @Test
    fun `what is kept here shows until Keel answers, and without a connection`() {
        val model = list()
        assertEquals(listOf("a"), model.ids())
        model.watched()
        assertEquals(listOf("a", "b"), model.ids())
        fake.link.value = fake.link.value.copy(online = false)
        assertEquals(listOf("a"), model.ids())
        assertNull(model.state.value.next)
        assertEquals(1, asked.size)
    }

    @Test
    fun `it goes on by pages, and asks again for as many as there were`() {
        val model = list().watched()
        answer = { TransactionPage(recorded("c")) }
        fake.scope.launch { model.readOn("next") }
        assertEquals(listOf("a", "b", "c"), model.ids())
        assertNull(model.state.value.next)
        answer = { TransactionPage(List(60) { asTransaction(input("m$it")) }) }
        changes.value++
        changes.value++
        assertEquals(listOf(50, 50, 50, 60), asked.map { it.third })
    }

    @Test
    fun `it is asked when the typing stops`() {
        val model = list().watched()
        for (text in listOf("r", "re", "rent")) model.show(Filter(text = text))
        fake.advanceUntilIdle()
        assertEquals(listOf("", "rent"), asked.map { it.first })
    }

    @Test
    fun `with nothing to show it says why, and it can be tried again`() {
        recent.value = null
        answer = { throw ApiError("no_session", "Entra otra vez.") }
        val model = list().watched()
        assertEquals("Entra otra vez.", model.state.value.error)
        assertEquals(listOf("no_session"), fake.failures)
        answer = { TransactionPage(recorded("a")) }
        model.retry()
        assertEquals(listOf("a"), model.ids())
        assertNull(model.state.value.error)
    }

    @Test
    fun `a failed next page reports the closed session and retries with the same cursor`() {
        val model = list().watched()
        answer = { throw ApiError("no_session", "Entra otra vez.") }
        fake.scope.launch { model.readOn("next") }
        assertNull(model.state.value.next)
        assertEquals(listOf("no_session"), fake.failures)
        assertEquals("Entra otra vez.", model.state.value.error)
        assertEquals(listOf("a", "b"), model.ids())
        answer = { TransactionPage(recorded("c")) }
        model.retry()
        assertEquals("next", model.state.value.next)
        fake.scope.launch { model.readOn("next") }
        assertEquals(listOf(null, "next", "next"), asked.map { it.second })
        assertNull(model.state.value.error)
        assertEquals(listOf("a", "b", "c"), model.ids())
    }

    @Test
    fun `what Keel already has does not wait anymore`() {
        val model = list()
        queued.value = listOf(queued(input("a")), queued(input("x")), queued(input("y")), queued(input("z")).copy(discarded = true))
        assertEquals(listOf("y", "x"), model.state.value.waiting.map { it.id })
    }

    @Test
    fun `each one that waits is decided once`() {
        val done = mutableListOf<String>()
        val door = CompletableDeferred<Unit>()
        val send = QueuedWriter(
            { done += "discard $it" }, { q -> door.await().also { done += "mine ${q.id}" } }, { done += "theirs ${it.id}" }, { done += "both ${it.id}" },
        ) { q, _, c -> done += "${q.id} is ${c.transactionId}" }
        val model = QueuedViewModel(fake.tools, send)
        fake.watch(model.tasks)
        val q = queued(input("x"))
        model.keepMine(q)
        model.keepTheirs(q)
        assertTrue("x" in model.choices.busy.value)
        assertEquals(emptyList<String>(), done)
        door.complete(Unit)
        model.keepBoth(q)
        assertEquals(listOf("mine x", "both x"), done)
        assertEquals(listOf("Quedó el de este celular"), fake.said)
        assertEquals(listOf("x"), fake.ends)
    }

    @Test
    fun `discard is announced only after it finishes, never on failure`() {
        val door = CompletableDeferred<Unit>()
        val model = QueuedViewModel(fake.tools, QueuedWriter({ door.await() }, {}, {}, {}) { _, _, _ -> })
        val entry = queued(input("x"))
        model.discard(entry)
        model.discard(entry)
        assertTrue(fake.said.isEmpty())
        door.complete(Unit)
        assertEquals(listOf("Movimiento descartado"), fake.said)
        val failing = QueuedViewModel(fake.tools, QueuedWriter({ throw ApiError("internal", "Keel falló.") }, {}, {}, {}) { _, _, _ -> })
        failing.discard(entry)
        assertEquals(listOf("Movimiento descartado", "Keel falló."), fake.said)
    }
}
