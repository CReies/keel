package io.creies.keel.transactions.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.Tasks
import io.creies.keel.session.server.Link
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.filterRecent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

private const val PAGE = 50

/** While typing in the search box. */
private const val PAUSE = 250L

/** What this phone has without asking. */
class KeptHere(val recent: StateFlow<List<Transaction>?>, val categories: StateFlow<List<Category>?>, val queued: StateFlow<List<Queued>>)

@Immutable
data class ListState(
    val filter: Filter,
    /** `null` while there is nothing to show. */
    val days: List<Pair<String, List<Transaction>>>?,
    /** What is still to be sent, from the newest. */
    val waiting: List<Queued>,
    /** Where it goes on. */
    val next: String?, val isOnline: Boolean, val error: String?,
)

/** What was read of a filter, and where it goes on. */
private class Pages(val filter: Filter, val list: List<Transaction>, val next: String?)

private data class Asked(val filter: Filter, val pages: Pages? = null, val error: String? = null, val nextError: String? = null)

/** What matches a filter, that is asked by pages. */
class ListViewModel(
    filter: Filter, private val kept: KeptHere, private val connection: StateFlow<Link>, private val changes: StateFlow<Int>,
    private val ask: suspend (Filter, before: String?, limit: Int) -> TransactionPage, private val onFailure: (ApiError) -> Unit,
) : ScreenModel() {
    private data class Moment(val filter: Filter, val round: Int, val isOnline: Boolean, val attempt: Int)

    private val asked = MutableStateFlow(Asked(filter))
    private val tries = MutableStateFlow(0)
    val state: StateFlow<ListState> = combine(asked, kept.recent, kept.categories, kept.queued, connection, ::stateOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, stateOf(asked.value, kept.recent.value, kept.categories.value, kept.queued.value, connection.value))

    fun show(filter: Filter) = asked.update {
        if (it.filter == filter) it else it.copy(filter = filter, error = null, nextError = null)
    }

    fun retry() {
        // Making the cursor available again restarts the request at the end of the list.
        if (asked.value.nextError != null) asked.update { it.copy(nextError = null) }
        else tries.update { it + 1 }
    }

    /** While the screen is there: with each change of the filter, of what Keel has or of the connection. */
    suspend fun watch() = combine(asked.map { it.filter }, changes, connection.map { it.online }, tries, ::Moment)
        .distinctUntilChanged().collectLatest { if (it.isOnline) read(it.filter) }

    private suspend fun read(filter: Filter) {
        val before = asked.value.pages
        if (before != null && before.filter != filter) delay(PAUSE)
        try {
            // As many as there were, so the list does not jump.
            val limit = (before?.takeIf { it.filter == filter }?.list?.size ?: 0).coerceIn(PAGE, 200)
            val page = ask(filter, null, limit)
            asked.update { it.copy(pages = Pages(filter, page.transactions, page.next), error = null, nextError = null) }
        } catch (e: ApiError) {
            onFailure(e)
            asked.update { it.copy(error = e.message.orEmpty()) }
        }
    }

    /** The page after the last one, when the end is near. */
    suspend fun readOn(next: String) {
        val start = asked.value
        val pages = start.pages ?: return
        if (pages.next != next || pages.filter != start.filter || start.nextError != null) return
        try {
            val page = ask(start.filter, next, PAGE)
            val more = Pages(start.filter, pages.list + page.transactions, page.next)
            asked.update { if (it.pages === pages && it.filter == start.filter) it.copy(pages = more) else it }
        } catch (e: ApiError) {
            onFailure(e)
            asked.update { if (it.pages === pages && it.filter == start.filter) it.copy(nextError = e.message.orEmpty()) else it }
        }
    }
}

/** Until Keel answers, or without a connection, what is kept here. */
private fun stateOf(a: Asked, recent: List<Transaction>?, categories: List<Category>?, queued: List<Queued>, link: Link): ListState {
    val here = recent?.let { filterRecent(it, a.filter, categories.orEmpty()) }
    val read = a.pages?.takeIf { it.filter == a.filter }
    val shown = if (link.online) read?.list ?: here else here ?: read?.list
    val ids = shown.orEmpty().mapTo(HashSet()) { it.id }
    return ListState(
        a.filter, shown?.groupBy { it.date }?.toList(),
        waiting = queued.filter { !it.discarded && (it.theirs != null || it.id !in ids) }.asReversed(),
        next = read?.next?.takeIf { link.online && a.nextError == null }, isOnline = link.online,
        error = a.nextError?.takeIf { link.online } ?: a.error?.takeIf { shown == null },
    )
}

/** What can be decided about one that waits to be sent. */
class QueuedWriter(
    val discard: suspend (id: String) -> Unit, val keepMine: suspend (Queued) -> Unit, val keepTheirs: suspend (Queued) -> Unit,
    val keepBoth: suspend (Queued) -> Unit, val link: suspend (Queued, Occurrence, Candidate) -> Unit,
)

class QueuedViewModel(tools: Tools, private val send: QueuedWriter) : PageModel(tools) {
    private val writer = tools.writer

    /** Which one stays, by its identifier. */
    val choices = Tasks(writer)

    fun discard(q: Queued) = choices.run(q.id) {
        send.discard(q.id)
        notices.say(tr("Movimiento descartado"))
    }

    fun keepMine(q: Queued) = choices.run(q.id) {
        send.keepMine(q)
        notices.say(tr("Quedó el de este celular"))
    }

    fun keepTheirs(q: Queued) = choices.run(q.id) {
        send.keepTheirs(q)
        notices.say(tr("Quedó el de Keel"))
    }

    fun link(q: Queued, o: Occurrence, c: Candidate) = tasks.run(q.id) { send.link(q, o, c) }

    fun keepBoth(q: Queued) = tasks.run(q.id) { send.keepBoth(q) }
}
