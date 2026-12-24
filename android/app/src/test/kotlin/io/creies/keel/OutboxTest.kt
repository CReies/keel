package io.creies.keel

import io.creies.keel.api.ApiError
import io.creies.keel.api.ErrorDetail
import io.creies.keel.api.OFFLINE
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionsApi
import io.creies.keel.offline.Outbox
import io.creies.keel.offline.Queued
import io.creies.keel.offline.Shelf
import io.creies.keel.offline.asTransaction
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Answers like the server: each identifier is saved once, and only on top of the version that was seen. */
private class FakeKeel : TransactionsApi {
    val saved = LinkedHashMap<String, Pair<TransactionInput, Long>>()
    val deleted = HashSet<String>()
    var reachable = true
    /** Saves, but the phone never finds out. */
    var losesAnswers = false
    var rejects: String? = null

    private fun arrive() {
        if (!reachable) throw ApiError(OFFLINE, "")
    }
    private fun <T> answer(v: T): T = if (losesAnswers) throw ApiError(OFFLINE, "") else v
    private fun error(code: String): Nothing = throw ApiError(ErrorDetail(code))
    private fun view(id: String) = saved.getValue(id).let { (d, v) -> asTransaction(d).copy(version = v) }

    override suspend fun create(d: TransactionInput): Transaction {
        arrive()
        rejects?.let(::error)
        val before = saved[d.id]
        if (before != null && before.first != d) error("transaction_already_saved")
        if (d.id in deleted) error("transaction_not_found")
        if (before == null) saved[d.id] = d to 1
        return answer(view(d.id))
    }

    override suspend fun find(id: String): Transaction {
        arrive()
        if (id !in saved || id in deleted) error("transaction_not_found")
        return answer(view(id))
    }

    override suspend fun replace(d: TransactionInput, version: Long): Transaction {
        find(d.id)
        if (saved.getValue(d.id).second != version) error("transaction_changed")
        saved[d.id] = d to version + 1
        return answer(view(d.id))
    }

    override suspend fun delete(id: String, version: Long) {
        find(id)
        if (saved.getValue(id).second != version) error("transaction_changed")
        deleted += id
        answer(Unit)
    }
}

private class Memory : Shelf {
    val rows = LinkedHashMap<String, Queued>()
    override fun all() = rows.values.sortedBy { it.id }
    override fun put(q: Queued) { rows[q.id] = q }
    override fun remove(id: String) { rows.remove(id) }
}

class OutboxTest {
    private val keel = FakeKeel()
    private val shelf = Memory()
    private var online = true
    private var asked = 0
    private fun open() = Outbox(keel, shelf, { online }, { asked++ })
    private val outbox = open()

    @Test
    fun `with a connection it is saved at once and nothing waits`() = runBlocking {
        assertNotNull(outbox.record(input()))
        assertTrue(outbox.list.value.isEmpty())
        assertEquals(0, asked)
    }

    @Test
    fun `without a connection it waits, survives an update of the app and arrives once`() = runBlocking {
        online = false
        keel.reachable = false
        assertNull(outbox.record(input()))
        assertEquals(1, asked)
        // The app is closed, updated and opened again.
        val later = open()
        later.load()
        assertEquals(listOf("t"), later.list.value.map { it.id })
        assertEquals(0, later.flush())
        keel.reachable = true
        assertEquals(1, later.flush())
        assertEquals(0, later.flush())
        assertEquals(1, keel.saved.size)
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `if the answer is lost it is sent again without repeating it`() = runBlocking {
        keel.losesAnswers = true
        assertNull(outbox.record(input()))
        keel.losesAnswers = false
        assertEquals(1, outbox.flush())
        assertEquals(1, keel.saved.size)
        assertEquals(1L, keel.saved.getValue("t").second)
    }

    @Test
    fun `several at the same time do not repeat it either`() = runBlocking {
        online = false
        repeat(5) { outbox.record(input("t$it")) }
        val sent = List(4) { async { outbox.flush() } }.awaitAll()
        assertEquals(5, sent.sum())
        assertEquals(5, keel.saved.size)
    }

    @Test
    fun `a correction made here wins if nobody touched it there`() = runBlocking {
        keel.losesAnswers = true
        outbox.record(input())
        outbox.rewrite(input(amount = 7_00))
        keel.losesAnswers = false
        assertEquals(1, outbox.flush())
        assertEquals(7_00L, keel.saved.getValue("t").first.amount)
    }

    @Test
    fun `changed on both sides, the user chooses`() = runBlocking {
        keel.losesAnswers = true
        outbox.record(input())
        outbox.rewrite(input(amount = 7_00))
        keel.losesAnswers = false
        keel.replace(input(amount = 9_00), 1)
        assertEquals(0, outbox.flush())
        val q = outbox.list.value.single()
        assertEquals(2L, q.theirs?.version)
        // Meanwhile it changed again: it asks once more.
        keel.replace(input(amount = 11_00), 2)
        outbox.keepMine(q)
        assertEquals(3L, outbox.list.value.single().theirs?.version)
        outbox.keepMine(outbox.list.value.single())
        assertTrue(outbox.list.value.isEmpty())
        assertEquals(7_00L, keel.saved.getValue("t").first.amount)
    }

    @Test
    fun `what is rejected waits for a correction`() = runBlocking {
        online = false
        outbox.record(input())
        keel.rejects = "account_archived"
        assertEquals(0, outbox.flush())
        assertEquals("account_archived", outbox.list.value.single().error?.code)
        keel.rejects = null
        assertEquals(0, outbox.flush())
        outbox.rewrite(input(amount = 5_00))
        assertEquals(1, outbox.flush())
    }

    @Test
    fun `with a connection a rejection is told and nothing stays`() = runBlocking {
        keel.rejects = "account_archived"
        try {
            outbox.record(input())
            fail("it was accepted")
        } catch (e: ApiError) {
            assertEquals("account_archived", e.code)
        }
        assertTrue(outbox.list.value.isEmpty())
    }

    @Test
    fun `discarding one that never left forgets it, and one that may have arrived is deleted there`() = runBlocking {
        online = false
        outbox.record(input("never"))
        outbox.discard("never")
        assertTrue(shelf.rows.isEmpty())
        online = true
        keel.losesAnswers = true
        outbox.record(input("maybe"))
        outbox.discard("maybe")
        assertTrue(outbox.list.value.none { it.isWaiting })
        keel.losesAnswers = false
        assertEquals(0, outbox.flush())
        assertEquals(setOf("maybe"), keel.deleted)
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `undoing one that left in the meantime deletes it there`() = runBlocking {
        online = false
        outbox.record(input())
        outbox.flush()
        outbox.takeBack(input())
        outbox.flush()
        assertEquals(setOf("t"), keel.deleted)
    }

    @Test
    fun `without a session everything stays`() = runBlocking {
        keel.rejects = "no_session"
        assertNull(outbox.record(input()))
        assertEquals(0, outbox.flush())
        assertNull(outbox.list.value.single().error)
    }
}
