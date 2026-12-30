package io.creies.keel.session.server

import android.content.Context
import io.creies.keel.companion.domain.isUnlocked
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.closes
import io.creies.keel.panel.domain.Period
import io.creies.keel.schedules.untellPaid
import io.creies.keel.session.Session
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps what is on the phone up to date with Keel. */
class Sync(private val app: Context, private val session: Session) {
    /** Goes up when something may have changed: the screens that ask on their own ask again. */
    private val round = MutableStateFlow(0)
    val changes: StateFlow<Int> = round

    /** Why the accounts could not be read, if they never could. */
    private val trouble = MutableStateFlow<ApiError?>(null)
    val failure: StateFlow<ApiError?> = trouble

    private val serverVersion = MutableStateFlow<String?>(null)
    val server: StateFlow<String?> = serverVersion

    private val refreshing = Mutex()
    private var running: Job? = null

    /** Sends what is waiting and then asks again: never the other way around, or it would count twice. */
    @Synchronized
    fun start() {
        if (!session.isIn) return
        val before = running
        // What was already refreshing may not include the last change: it goes on after it.
        running = session.scope.launch {
            before?.join()
            round()
        }
    }

    private suspend fun round() = refreshing.withLock {
        try {
            val sent = session.outbox.flush()
            if (sent > 0) session.notices.say(tr("Se envió lo pendiente: {count}", "count" to pluralize(sent, "movimiento")))
            // With nothing kept, the first amounts would be written as in another place.
            val isNew = !session.regions.isKnown
            if (isNew) apart(session.regions::refresh)
            session.connection.seen(session.keptAccounts.refresh())
            trouble.value = null
            // Before the rest: nobody pays again what was just sent.
            session.agenda.refreshFirst()
            round.value++
            if (!isNew) apart(session.regions::refresh)
            apart(session.languages::refresh)
            untellPaid(app, session.agenda.reminders())
            session.dresser.dress()
            // After the amounts: a photo may take a while.
            if (session.files.flush() > 0) round.value++
            // One at a time: the server may be a small machine.
            session.keptSuggestions.refresh()
            session.categories.refresh()
            session.board.refresh(Period.monthOf())
            session.keptRecent.refresh()
            session.agenda.refreshRest()
            session.goals.refresh()
            session.loans.refresh()
            session.budgets.refresh()
            session.investments.refresh()
            if (session.wardrobe.look.value.isUnlocked) apart(session.companions::refresh)
            apart { session.inbox.sync(session.client.memory::memory) }
            checkSession()
        } catch (e: ApiError) {
            if (e.closes) session.closeHere() else trouble.value = e
        }
    }

    private suspend fun checkSession() {
        val s = session.client.session.session()
        serverVersion.value = s.version ?: "0.10"
        s.user?.let(session::know)
    }
}

/** A server that does not know it yet, or a failure here, does not stop the rest. */
suspend fun apart(f: suspend () -> Unit) {
    try {
        f()
    } catch (e: ApiError) {
        if (e.closes) throw e
    }
}
