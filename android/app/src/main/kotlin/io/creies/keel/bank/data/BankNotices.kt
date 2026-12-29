package io.creies.keel.bank.data

import android.content.Context
import io.creies.keel.bank.canTell
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.bank.domain.Movement
import io.creies.keel.bank.domain.Notice
import io.creies.keel.bank.domain.Outcome
import io.creies.keel.bank.domain.automaticOf
import io.creies.keel.bank.domain.outcomeOf
import io.creies.keel.bank.domain.tidyPlace
import io.creies.keel.bank.tell
import io.creies.keel.bank.tellSaved
import io.creies.keel.bank.untell
import io.creies.keel.banker.domain.Proposal
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.Session
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.asTransaction
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What the banks notify, from when it arrives until it is recorded or left to the user. */
class BankNotices(private val app: Context, private val session: Session) {
    /** Recorded: it is no longer to be reviewed. Answers what will happen with the next ones, if it was learned. */
    fun settle(notice: String, input: TransactionInput): String? {
        val concept = session.inbox.settle(notice, input)
        untell(app, notice)
        return concept?.takeIf { it.automatic && canTell(app) }?.let { tr("Los próximos de {value} se guardan solos", "value" to tidyPlace(it.place)) }
    }

    private val arriving = Mutex()

    /** What was already explained is recorded and told. The rest waits for the user. */
    suspend fun arrived(key: String, from: BankApp, title: String, text: String, at: Long) = arriving.withLock {
        val n = session.inbox.add(key, from, title, text, at) ?: return@withLock
        // What is not understood does not interrupt.
        val m = n.movement ?: return@withLock
        val saved = recordKnown(n, m)
        when {
            // Whoever is in now has nothing to do with it.
            !session.isIn -> return@withLock
            saved != null -> tellSaved(app, n, m, saved.description, session.device.hidden.value, session.user)
            // With the app on the screen it is already in sight.
            !session.connection.isWatched -> tell(app, n, m, session.inbox.load().memory.of(m) != null, session.device.hidden.value, session.user)
        }
    }

    private suspend fun recordKnown(n: Notice, m: Movement): TransactionInput? {
        if (session.inbox.load().memory.of(m)?.automatic != true || !canTell(app)) return null
        // It may have been recorded by hand a moment ago, here or in the web.
        try {
            session.keptRecent.refresh()
        } catch (_: ApiError) {
        }
        session.outbox.load()
        // Android may have just started the app for this.
        val (list, kinds) = withTimeoutOrNull(5_000) { session.accounts.filterNotNull().first() to session.categories.all.filterNotNull().first() } ?: return null
        val known = session.recent.value.orEmpty() + session.outbox.list.value.filter { !it.discarded }.map { asTransaction(it.input) }
        val input = automaticOf(n, list, kinds, session.inbox.load().memory, known) ?: return null
        try {
            session.outbox.record(input)
        } catch (_: ApiError) {
            return null
        }
        session.inbox.settle(n.id, input)
        session.sync.start()
        return input
    }

    /** Learns from what was confirmed, corrected or undone while explaining it. Outlives the screen, which changes with it. */
    fun follow(notice: String, proposals: List<Proposal>) {
        session.scope.launch {
            arriving.withLock {
                when (val o = outcomeOf(session.inbox.find(notice) ?: return@withLock, proposals)) {
                    is Outcome.Recorded -> settle(notice, o.input)?.let { session.notices.say(it) }
                    Outcome.Reopened -> session.inbox.reopen(notice)
                    null -> return@withLock
                }
                session.sync.start()
            }
        }
    }

    /** It is asked again, as if the place were new. */
    suspend fun undo(id: String) {
        val n = session.inbox.find(id) ?: return
        val input = n.saved ?: return
        try {
            val saved = session.client.transactions.find(input.id)
            session.client.transactions.delete(saved.id, saved.version)
        } catch (e: ApiError) {
            // Without a connection, or still here: it is taken back when it can be.
            if (e.code != "transaction_not_found" || session.outbox.list.value.any { it.id == input.id }) session.outbox.takeBack(input)
        }
        session.inbox.reopen(id)
        n.movement?.let { tell(app, n, it, isKnown = false, session.device.hidden.value, session.user) }
        session.sync.start()
    }
}
