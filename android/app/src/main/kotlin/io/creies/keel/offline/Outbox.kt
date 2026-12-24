package io.creies.keel.offline

import io.creies.keel.api.ApiError
import io.creies.keel.api.CERTIFICATE
import io.creies.keel.api.OFFLINE
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionsApi
import io.creies.keel.shared.newId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Longer than this, the form does not wait: it goes on by itself. */
private const val QUICK = 2_500L

/** Where the outbox is kept. */
interface Shelf {
    fun all(): List<Queued>
    fun put(q: Queued)
    fun remove(id: String)
}

/**
 * What is recorded without a connection waits here and is sent later with the identifier it was born with.
 * Keel saves each identifier once, so sending it again never repeats it. The same rules as `web/src/offline/outbox.ts`.
 */
class Outbox(private val api: TransactionsApi, private val shelf: Shelf, private val isOnline: () -> Boolean, private val onQueued: () -> Unit) {
    private val rows = MutableStateFlow<List<Queued>>(emptyList())

    /** From the oldest to the newest. */
    val list: StateFlow<List<Queued>> = rows

    /** Reading and writing a row again is a single step. */
    private val door = Mutex()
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

    /** Records in Keel or, out of reach or too slow, on this device: then it answers `null`. */
    suspend fun record(d: TransactionInput): Transaction? {
        var attempted = false
        if (isOnline()) {
            // Before asking: if the app dies halfway, it is still here.
            val q = Queued(d.id, d, newId(), attempted = true)
            change { shelf.put(q) }
            try {
                withTimeoutOrNull(QUICK) { send(d) }?.let {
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
            }
            attempted = true
        }
        change { shelf.put(Queued(d.id, d, newId(), attempted)) }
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
            if (q.attempted) shelf.put(Queued(id, q.input, newId(), attempted = true, discarded = true)) else shelf.remove(id)
        }
        onQueued()
    }

    /** Undoes one just recorded, even if it left in the meantime. */
    suspend fun takeBack(d: TransactionInput) {
        change { if (d.id !in it) shelf.put(Queued(d.id, d, newId(), attempted = true)) }
        discard(d.id)
    }

    suspend fun keepTheirs(q: Queued) = settle(q)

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

    private fun isWorthWaiting(e: ApiError) = e.code in listOf(OFFLINE, CERTIFICATE, "no_session", "internal", "mismatch")

    /** Sends what is waiting, in order. Answers how many arrived. */
    suspend fun flush(): Int = sending.withLock {
        load()
        var sent = 0
        val seen = HashSet<String>()
        while (true) {
            // Read again each time: something may be recorded or corrected while sending.
            val q = rows.value.firstOrNull { it.isSendable && it.revision !in seen } ?: break
            seen += q.revision
            try {
                update(q) { it.copy(attempted = true) }
                val saved = send(q.input)
                if (q.discarded && saved != null) api.delete(q.id, saved.version)
                settle(q)
                if (!q.discarded) sent++
            } catch (e: ApiError) {
                if (isWorthWaiting(e)) break
                // If it never got in, there is nothing of ours to remove.
                if (q.discarded) settle(q) else update(q) { it.copy(error = e.detail) }
            } catch (e: Conflict) {
                if (q.discarded) settle(q) else update(q) { it.copy(theirs = e.theirs) }
            }
        }
        sent
    }
}
