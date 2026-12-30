package io.creies.keel.session

import io.creies.keel.core.network.ApiError
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.Tasks
import io.creies.keel.session.server.Link
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@Serializable
private data class Sum(val a: Int = 1, val b: Int = 0)

private class SumModel(tools: Tools, private val more: MutableStateFlow<Int>, draft: String?) : FormModel<Sum, Int>(tools, Sum.serializer(), draft, { Sum(b = 2) }) {
    init {
        follow(more)
    }

    override fun read(form: Sum) = form.a + form.b + more.value
    fun fail() = submit.save(true) {
        note { copy(a = 100) }
        throw ApiError("no", "No se pudo.")
    }
}

class FormModelTest {
    @get:Rule
    val fake = FakeTools()
    private val more = MutableStateFlow(0)

    @Test
    fun `it shows at once what is typed, and what changes around it`() {
        val model = SumModel(fake.tools, more, null)
        assertEquals(3, model.state.value.read)
        model.edit { copy(a = 5) }
        assertEquals(7, model.state.value.read)
        more.value = 10
        assertEquals(17, model.state.value.read)
        fake.link.value = Link(online = false)
        assertFalse(model.state.value.isOnline)
        assertEquals(17, SumModel(fake.tools, more, model.draft()).state.value.read)
        assertEquals(13, SumModel(fake.tools, more, "from another version").state.value.read)
    }

    @Test
    fun `what is learned when it fails is seen too`() {
        val model = SumModel(fake.tools, more, null)
        model.fail()
        assertEquals(102, model.state.value.read)
        assertEquals("No se pudo.", model.state.value.attempt.error)
        assertEquals(listOf("No se pudo."), fake.said)
    }

    @Test
    fun `a page does each thing once, and several at a time`() {
        val tasks = Tasks(fake.writer)
        fake.watch(tasks)
        val answer = CompletableDeferred<Unit>()
        var times = 0
        repeat(2) {
            tasks.run("one") {
                times++
                answer.await()
            }
        }
        tasks.run("other") { throw ApiError("no", "No se pudo.") }
        assertEquals(setOf("one"), tasks.busy.value)
        assertEquals(listOf("not other"), fake.ends)
        answer.complete(Unit)
        assertEquals(1, times)
        assertTrue(tasks.busy.value.isEmpty())
        assertEquals(listOf("not other", "one"), fake.ends)
    }

    @Test
    fun `what ends after the screen left does not move the one that comes`() {
        val tasks = Tasks(fake.writer)
        fake.watch(tasks)
        val answer = CompletableDeferred<Unit>()
        tasks.run("one") { answer.await() }
        tasks.leave()
        assertTrue(tasks.busy.value.isEmpty())
        answer.complete(Unit)
        assertTrue(fake.ends.isEmpty())
    }
}
