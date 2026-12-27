package io.creies.keel.transactions.data

import io.creies.keel.core.format.format
import io.creies.keel.core.format.newId
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.CERTIFICATE
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.OFFLINE
import io.creies.keel.core.network.RECORDED_OTHERWISE
import io.creies.keel.core.network.SIMILAR
import io.creies.keel.schedules.data.SchedulesApi
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.schedules.domain.OccurrenceStatus
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.ScheduleDetail
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Longer than this, the form does not wait: it goes on by itself. */
private const val QUICK = 2_500L

/** It is not that Keel rejects it: trying later may be enough. */
internal fun isWorthWaiting(e: ApiError) = e.code in listOf(OFFLINE, CERTIFICATE, "no_session", "other_user", "internal", "mismatch")

/** Where the outbox is kept. */
interface Shelf {
    fun all(): List<Queued>
    fun put(q: Queued)
    fun remove(id: String)
}

/**
 * What one person records without a connection waits here and is sent later with the identifier it was born with.
 * Keel saves each identifier once, so sending it again never repeats it. The same rules as `web/src/offline/outbox.ts`.
 * The confirmation of a schedule waits too: there, what is saved only once is each date.
 */
class Outbox(
    private val api: TransactionsApi, private val schedules: SchedulesApi, private val shelf: Shelf,
    private val isOnline: () -> Boolean, private val onQueued: () -> Unit,
    /** It arrived: what is kept here still has to know it. */
    private val onSent: (Queued) -> Unit = {},
    private val door: Mutex = Mutex(),
) {
    private val rows = MutableStateFlow<List<Queued>>(emptyList())

    /** From the oldest to the newest. */
    val list: StateFlow<List<Queued>> = rows

    private val sending = Mutex()

    @Volatile
    private var loaded = false

    /** What had been left from another time. */
    suspend fun load() = door.withLock { read() }

    private fun read() {
        if (!loaded) rows.value = shelf.all()
        loaded = true
    }

    private suspend fun <T> change(f: (Map<String, Queued>) -> T): T = door.withLock {
        read()
        f(rows.value.associateBy { it.id }).also { rows.value = shelf.all() }
    }

    /** It was changed in Keel after arriving: which one stays is decided by the user. */
    private class Conflict(val theirs: Transaction) : Exception()

    /** Keel has another one that may be the same payment. */
    private class Repeated(val similar: Candidate) : Exception()

    /** `null` if it had arrived and was deleted there. */
    private suspend fun send(d: TransactionInput): Transaction? = try {
        try {
            api.create(d)
        } catch (e: ApiError) {
            if (e.code != "transaction_already_saved") throw e
            // It had arrived without us knowing and was corrected here. If nobody touched it there, this one wins.
            val theirs = api.find(d.id)
            if (theirs.version > 1) throw Conflict(theirs)
            api.replace(d, theirs.version)
        }
    } catch (e: ApiError) {
        if (e.code == "transaction_not_found") null else throw e
    }

    /** Looks before answering: since it was confirmed here, the bank may have brought that payment. */
    private suspend fun answer(d: TransactionInput, o: Occurrence): ScheduleDetail {
        val similar = schedules.schedule(o.schedule).schedule.pending.find { it.date == o.due }?.candidate
        if (similar != null && similar.transactionId !in o.others) throw Repeated(similar)
        val saved = schedules.answer(o.schedule, o.due, Resolution.Record(d.date, d.amount, o.updatePrice))
        // Answered before with another amount, here or elsewhere: Keel keeps the first one and says nothing.
        val there = saved.history.find { it.date == o.due }?.amount
        if (there != null && there != d.amount) {
            val currency = saved.schedule.currency
            throw ApiError(ErrorDetail(RECORDED_OTHERWISE, name = saved.schedule.name, date = o.due, account = format(there, currency)))
        }
        return saved
    }

    /** Opens the date again only if what is there is what was recorded here. */
    private suspend fun reopen(d: TransactionInput, o: Occurrence) {
        val there = schedules.schedule(o.schedule).history.find { it.date == o.due } ?: return
        if (there.status == OccurrenceStatus.Recorded && there.amount == d.amount) schedules.reopen(o.schedule, o.due)
    }

    /** Records in Keel or, out of reach or too slow, on this device: then it answers `null`. */
    suspend fun record(d: TransactionInput): Transaction? = attempt(Queued(d.id, d, newId(), attempted = true)) { send(d) }

    /** The same, for the date of a schedule. The input carries the identifier of the date. */
    suspend fun confirm(d: TransactionInput, o: Occurrence): ScheduleDetail? = attempt(Queued(o.id, d, newId(), attempted = true, occurrence = o)) { answer(d, o) }

    private suspend fun <T : Any> attempt(q: Queued, send: suspend () -> T?): T? {
        var attempted = false
        if (isOnline()) {
            // Before asking: if the app dies halfway, it is still here.
            val waited = change { all -> (q.id in all).also { shelf.put(q) } }
            try {
                withTimeoutOrNull(QUICK) { send() }?.let {
                    onSent(q)
                    settle(q)
                    return it
                }
            } catch (e: ApiError) {
                if (!isWorthWaiting(e)) {
                    settle(q)
                    throw e
                }
            } catch (_: Conflict) {
                // It goes on with the rest, where it will be asked.
            } catch (e: Repeated) {
                // The user is still looking at it: it is asked right there.
                if (waited) update(q) { it.copy(occurrence = it.occurrence?.copy(similar = e.similar)) } else settle(q)
                throw ApiError(ErrorDetail(SIMILAR, name = e.similar.description, date = e.similar.date))
            }
            attempted = true
        }
        // Corrected before it left: an earlier attempt may have arrived.
        change { shelf.put(q.copy(revision = newId(), attempted = attempted || it[q.id]?.attempted == true)) }
        onQueued()
        return null
    }

    /** Corrects one that is waiting. */
    suspend fun rewrite(d: TransactionInput) {
        // If it left while it was being edited, it is not here anymore: it counts as sent.
        change { shelf.put(Queued(d.id, d, newId(), attempted = it[d.id]?.attempted ?: true)) }
        onQueued()
    }

    suspend fun discard(id: String) {
        change { all ->
            val q = all[id] ?: return@change
            if (q.attempted) shelf.put(Queued(id, q.input, newId(), attempted = true, discarded = true, occurrence = q.occurrence)) else shelf.remove(id)
        }
        onQueued()
    }

    /** Undoes one just recorded, even if it left in the meantime. */
    suspend fun takeBack(d: TransactionInput, o: Occurrence? = null) {
        change { if (d.id !in it) shelf.put(Queued(d.id, d, newId(), attempted = true, occurrence = o)) }
        discard(d.id)
    }

    suspend fun keepTheirs(q: Queued) = settle(q)

    /** The similar one that appeared is another payment: this one is sent too. */
    suspend fun keepBoth(q: Queued) {
        change { all ->
            val now = all[q.id]?.takeIf { it.revision == q.revision } ?: return@change
            val o = now.occurrence ?: return@change
            shelf.put(now.copy(revision = newId(), occurrence = o.copy(others = o.others + listOfNotNull(o.similar?.transactionId), similar = null)))
        }
        onQueued()
    }

    suspend fun keepMine(q: Queued) {
        try {
            api.replace(q.input, q.theirs!!.version)
        } catch (e: ApiError) {
            if (e.code == "transaction_changed") {
                val theirs = api.find(q.id)
                return update(q) { it.copy(theirs = theirs) }
            }
            if (e.code != "transaction_not_found") throw e
        }
        settle(q)
    }

    /** Forgets it, unless it was edited while it was on its way. */
    private suspend fun settle(q: Queued) = change { if (it[q.id]?.revision == q.revision) shelf.remove(q.id) }

    private suspend fun update(q: Queued, f: (Queued) -> Queued) = change { all ->
        all[q.id]?.takeIf { it.revision == q.revision }?.let { shelf.put(f(it)) } ?: Unit
    }

    /** Sends what is waiting, in order. Answers how many arrived. */
    suspend fun flush(): Int = sending.withLock {
        load()
        var sent = 0
        val seen = HashSet<String>()
        while (true) {
            // Read again each time: something may be recorded or corrected while sending.
            // The schedules go last: one of the others may be the same payment, and Keel has to know it.
            val q = rows.value.filter { it.isSendable && it.revision !in seen }.minByOrNull { if (it.occurrence == null) 0 else 1 } ?: break
            seen += q.revision
            try {
                update(q) { it.copy(attempted = true) }
                val o = q.occurrence
                when {
                    o == null -> send(q.input).let { if (q.discarded && it != null) api.delete(q.id, it.version) }
                    q.discarded -> reopen(q.input, o)
                    else -> answer(q.input, o)
                }
                if (!q.discarded) {
                    onSent(q)
                    sent++
                }
                settle(q)
            } catch (e: ApiError) {
                if (isWorthWaiting(e)) break
                // If it never got in, there is nothing of ours to remove.
                if (q.discarded) settle(q) else update(q) { it.copy(error = e.detail) }
            } catch (e: Conflict) {
                if (q.discarded) settle(q) else update(q) { it.copy(theirs = e.theirs) }
            } catch (e: Repeated) {
                update(q) { it.copy(occurrence = it.occurrence?.copy(similar = e.similar)) }
            }
        }
        sent
    }
}
