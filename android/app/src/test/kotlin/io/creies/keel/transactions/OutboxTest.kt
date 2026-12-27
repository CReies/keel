package io.creies.keel.transactions

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.OFFLINE
import io.creies.keel.core.network.RECORDED_OTHERWISE
import io.creies.keel.core.network.SIMILAR
import io.creies.keel.schedules.data.SchedulesApi
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.schedules.domain.FrequencyUnit
import io.creies.keel.schedules.domain.OccurrenceStatus
import io.creies.keel.schedules.domain.PastOccurrence
import io.creies.keel.schedules.domain.PendingOccurrence
import io.creies.keel.schedules.domain.Price
import io.creies.keel.schedules.domain.Recurrence
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleDetail
import io.creies.keel.schedules.domain.ScheduleStatus
import io.creies.keel.transactions.data.Outbox
import io.creies.keel.transactions.data.Shelf
import io.creies.keel.transactions.data.TransactionsApi
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Answers like the server: each identifier is saved once, and only on top of the version that was seen. */
private class FakeKeel : TransactionsApi, SchedulesApi {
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

    /** Of the only schedule there is, one of 100 pesos: what was recorded for each date, and the similar one the bank brought. */
    val dates = LinkedHashMap<String, Long>()
    var similar: Candidate? = null
    var answers = 0

    private fun detail(): ScheduleDetail {
        val s = Schedule(
            "s", 1, "Internet", TransactionKind.Expense, "a", chargesGmf = false, subscription = false, automatic = false,
            recurrence = Recurrence("2027-01-05", FrequencyUnit.Month), status = ScheduleStatus.Active, currency = Currency.COP, onCard = false, amount = 100_00,
            pending = listOf("2027-01-05", "2027-02-05").filter { it !in dates }.map { PendingOccurrence(it, 100_00, candidate = similar) }, finished = false,
        )
        return ScheduleDetail(s, listOf(Price("2027-01-05", 100_00)), dates.map { (date, amount) -> PastOccurrence(date, OccurrenceStatus.Recorded, "t $date", amount) })
    }

    override suspend fun schedule(id: String): ScheduleDetail {
        arrive()
        return detail()
    }

    override suspend fun answer(id: String, date: String, r: Resolution): ScheduleDetail {
        arrive()
        rejects?.let(::error)
        answers++
        // As the server does: a date already recorded stays as it was, without complaining.
        dates.putIfAbsent(date, (r as Resolution.Record).amount)
        return answer(detail())
    }

    override suspend fun reopen(id: String, date: String): ScheduleDetail {
        arrive()
        dates.remove(date)
        return answer(detail())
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
    private val session = FakeKeel()
    private val shelf = Memory()
    private var online = true
    private var asked = 0
    private val sent = mutableListOf<String>()
    private fun open() = Outbox(session, session, shelf, { online }, { asked++ }, { sent += it.id })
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
        session.reachable = false
        assertNull(outbox.record(input()))
        assertEquals(1, asked)
        // The app is closed, updated and opened again.
        val later = open()
        later.load()
        assertEquals(listOf("t"), later.list.value.map { it.id })
        assertEquals(0, later.flush())
        session.reachable = true
        assertEquals(1, later.flush())
        assertEquals(0, later.flush())
        assertEquals(1, session.saved.size)
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `if the answer is lost it is sent again without repeating it`() = runBlocking {
        session.losesAnswers = true
        assertNull(outbox.record(input()))
        session.losesAnswers = false
        assertEquals(1, outbox.flush())
        assertEquals(1, session.saved.size)
        assertEquals(1L, session.saved.getValue("t").second)
    }

    @Test
    fun `several at the same time do not repeat it either`() = runBlocking {
        online = false
        repeat(5) { outbox.record(input("t$it")) }
        val sent = List(4) { async { outbox.flush() } }.awaitAll()
        assertEquals(5, sent.sum())
        assertEquals(5, session.saved.size)
    }

    @Test
    fun `a correction made here wins if nobody touched it there`() = runBlocking {
        session.losesAnswers = true
        outbox.record(input())
        outbox.rewrite(input(amount = 7_00))
        session.losesAnswers = false
        assertEquals(1, outbox.flush())
        assertEquals(7_00L, session.saved.getValue("t").first.amount)
    }

    @Test
    fun `changed on both sides, the user chooses`() = runBlocking {
        session.losesAnswers = true
        outbox.record(input())
        outbox.rewrite(input(amount = 7_00))
        session.losesAnswers = false
        session.replace(input(amount = 9_00), 1)
        assertEquals(0, outbox.flush())
        val q = outbox.list.value.single()
        assertEquals(2L, q.theirs?.version)
        // Meanwhile it changed again: it asks once more.
        session.replace(input(amount = 11_00), 2)
        outbox.keepMine(q)
        assertEquals(3L, outbox.list.value.single().theirs?.version)
        outbox.keepMine(outbox.list.value.single())
        assertTrue(outbox.list.value.isEmpty())
        assertEquals(7_00L, session.saved.getValue("t").first.amount)
    }

    @Test
    fun `what is rejected waits for a correction`() = runBlocking {
        online = false
        outbox.record(input())
        session.rejects = "account_archived"
        assertEquals(0, outbox.flush())
        assertEquals("account_archived", outbox.list.value.single().error?.code)
        session.rejects = null
        assertEquals(0, outbox.flush())
        outbox.rewrite(input(amount = 5_00))
        assertEquals(1, outbox.flush())
    }

    @Test
    fun `with a connection a rejection is told and nothing stays`() = runBlocking {
        session.rejects = "account_archived"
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
        session.losesAnswers = true
        outbox.record(input("maybe"))
        outbox.discard("maybe")
        assertTrue(outbox.list.value.none { it.isWaiting })
        session.losesAnswers = false
        assertEquals(0, outbox.flush())
        assertEquals(setOf("maybe"), session.deleted)
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `undoing one that left in the meantime deletes it there`() = runBlocking {
        online = false
        outbox.record(input())
        outbox.flush()
        outbox.takeBack(input())
        outbox.flush()
        assertEquals(setOf("t"), session.deleted)
    }

    private fun payment(amount: Long = 100_00) = input("s 2027-01-05", amount = amount)
    private val january = Occurrence("s", "2027-01-05")

    @Test
    fun `a schedule confirmed without a connection arrives once`() = runBlocking {
        online = false
        session.reachable = false
        assertNull(outbox.confirm(payment(), january))
        // Again, from another screen: it is the same date.
        assertNull(outbox.confirm(payment(), january))
        assertEquals(1, outbox.list.value.size)
        val later = open()
        later.load()
        assertEquals(january, later.list.value.single().occurrence)
        session.reachable = true
        assertEquals(1, later.flush())
        assertEquals(0, later.flush())
        assertEquals(mapOf("2027-01-05" to 100_00L), session.dates)
        assertEquals(1, session.answers)
        assertEquals(listOf("s 2027-01-05"), sent)
        assertTrue(session.saved.isEmpty())
    }

    @Test
    fun `if the answer about a schedule is lost it is not recorded twice`() = runBlocking {
        session.losesAnswers = true
        assertNull(outbox.confirm(payment(), january))
        session.losesAnswers = false
        assertEquals(1, outbox.flush())
        assertEquals(1, session.dates.size)
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `if the bank brought it meanwhile, the user is asked`() = runBlocking {
        online = false
        outbox.confirm(payment(), january)
        session.similar = Candidate("bank", "2027-01-05", 100_00, "INTERNET CO")
        assertEquals(0, outbox.flush())
        val q = outbox.list.value.single()
        assertEquals("bank", q.occurrence?.similar?.transactionId)
        assertFalse(q.isWaiting)
        assertEquals(0, outbox.flush())
        assertTrue(session.dates.isEmpty())
        // They are two payments: from then on that one is no longer a doubt.
        outbox.keepBoth(q)
        assertEquals(1, outbox.flush())
        assertEquals(1, session.dates.size)
    }

    @Test
    fun `a transaction that waits leaves before the schedule it may be paying`() = runBlocking {
        online = false
        outbox.confirm(payment(), january)
        outbox.record(input("z"))
        outbox.flush()
        assertEquals(listOf("z", "s 2027-01-05"), sent)
    }

    @Test
    fun `with a connection a similar one is told at once and nothing stays`() = runBlocking {
        session.similar = Candidate("bank", "2027-01-05", 100_00, "")
        try {
            outbox.confirm(payment(), january)
            fail("it was recorded")
        } catch (e: ApiError) {
            assertEquals(SIMILAR, e.code)
        }
        assertTrue(outbox.list.value.isEmpty())
        assertNotNull(outbox.confirm(payment(), january.copy(others = listOf("bank"))))
        assertEquals(1, session.dates.size)
    }

    @Test
    fun `a date recorded elsewhere with another amount is told`() = runBlocking {
        online = false
        outbox.confirm(payment(90_00), january)
        session.dates["2027-01-05"] = 100_00
        assertEquals(0, outbox.flush())
        val q = outbox.list.value.single()
        assertEquals(RECORDED_OTHERWISE, q.error?.code)
        // Discarding it does not touch the one that was there.
        outbox.discard(q.id)
        outbox.flush()
        assertTrue(outbox.list.value.isEmpty())
        assertEquals(100_00L, session.dates["2027-01-05"])
    }

    @Test
    fun `undoing a confirmation opens the date again, here or there`() = runBlocking {
        online = false
        outbox.confirm(payment(), january)
        outbox.takeBack(payment(), january)
        assertTrue(shelf.rows.isEmpty())
        outbox.confirm(payment(), january)
        outbox.flush()
        outbox.takeBack(payment(), january)
        outbox.flush()
        assertTrue(session.dates.isEmpty())
        assertTrue(shelf.rows.isEmpty())
    }

    @Test
    fun `without a session everything stays`() = runBlocking {
        session.rejects = "no_session"
        assertNull(outbox.record(input()))
        assertEquals(0, outbox.flush())
        assertNull(outbox.list.value.single().error)
        // The session became of someone else: it is still of who recorded it.
        session.rejects = "other_user"
        assertEquals(0, outbox.flush())
        assertNull(outbox.list.value.single().error)
    }
}
