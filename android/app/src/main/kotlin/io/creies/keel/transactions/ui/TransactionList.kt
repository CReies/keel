@file:OptIn(ExperimentalFoundationApi::class)

package io.creies.keel.transactions.ui

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.shine
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayName
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.RECENT
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.describe
import io.creies.keel.transactions.domain.filterRecent
import io.creies.keel.transactions.domain.formOf
import kotlinx.coroutines.delay

private const val PAGE = 50
/** While typing in the search box. */
private const val PAUSE = 250L

/** What was read of a filter, and where it goes on. */
private class Pages(val filter: Filter, val list: List<Transaction>, val next: String?)

/** The names the lines need. */
@Composable
fun rememberDescribe(): (Transaction) -> Line {
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    return remember(accounts, categories) {
        val a = accounts.orEmpty().associateBy { it.id }
        val c = categories.orEmpty().associateBy { it.id };
        { m: Transaction -> describe(m, a, c) }
    }
}

/** What matches a filter, by day, with what is still to be sent on top. */
@Composable
fun TransactionList(filter: Filter, header: @Composable () -> Unit = {}) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    val recent by session.recent.collectAsState()
    val categories by session.categories.all.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val files by session.files.list.collectAsState()
    val describe = rememberDescribe()
    var pages by remember { mutableStateOf<Pages?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableStateOf(0) }

    LaunchedEffect(filter, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        if (pages != null && pages?.filter != filter) delay(PAUSE)
        try {
            // As many as there were, so the list does not jump.
            val limit = (pages?.takeIf { it.filter == filter }?.list?.size ?: 0).coerceIn(PAGE, 200)
            val page = session.client.transactions.transactions(filter, limit = limit)
            pages = Pages(filter, page.transactions, page.next)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }

    // Until Keel answers, or without a connection, what is kept here.
    val kept = remember(recent, filter, categories) { recent?.let { filterRecent(it, filter, categories.orEmpty()) } }
    val asked = pages?.takeIf { it.filter == filter }
    val shown = if (connection.online) asked?.list ?: kept else kept ?: asked?.list
    val days = remember(shown) { shown.orEmpty().groupBy { it.date }.toList() }
    val waiting = remember(queued, shown) {
        val here = shown.orEmpty().mapTo(HashSet()) { it.id }
        queued.filter { !it.discarded && (it.theirs != null || it.id !in here) }.asReversed()
    }
    val state = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { state.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 12 } } }
    val next = asked?.next?.takeIf { connection.online }
    LaunchedEffect(nearEnd, next) {
        if (!nearEnd || next == null) return@LaunchedEffect
        try {
            val page = session.client.transactions.transactions(filter, before = next, limit = PAGE)
            val now = pages
            if (now?.next == next && now.filter == filter) pages = Pages(filter, now.list + page.transactions, page.next)
        } catch (e: ApiError) {
            error = e
        }
    }

    fun open(m: Transaction) = navigator.open(Place.Record(formOf(m), SystemClock.elapsedRealtime()))
    Page(Modifier.fillMaxSize(), 24.dp, state) {
        item("header") { header() }
        if (waiting.isNotEmpty()) {
            item("waiting") { Title("Por enviar", Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 6.dp)) }
            items(waiting, { "waiting ${it.id}" }) { q -> when {
                    q.theirs != null -> ConflictRow(q, q.theirs, describe)
                    q.occurrence?.similar != null -> SimilarRow(q, q.occurrence, q.occurrence.similar, describe)
                    else -> WaitingRow(q, describe) { m ->
                        // The date of a schedule is corrected where it was confirmed: it is not a transaction of its own yet.
                        val o = q.occurrence
                        if (o != null) navigator.open(Place.Confirm(o.schedule, o.due, SystemClock.elapsedRealtime())) else open(m)
                    }
                } }
        }
        if (!connection.online) item("old") { Muted("Sin conexión solo están tus $RECENT movimientos más recientes.", Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
        days.forEach { (date, list) ->
            stickyHeader("day $date") {
                // Over glass there is no color of the page to cover what goes by: the date has its own piece.
                if (finish.cards == Cards.Glass) Box(Modifier.padding(start = Edge - 6.dp, top = 10.dp, bottom = 6.dp)) {
                    Text(dayName(date), Modifier.background(palette.sheet.copy(alpha = 0.92f), finish.chip).border(1.dp, shine, finish.chip).padding(horizontal = 14.dp, vertical = 5.dp), palette.muted, fontWeight = Strong)
                } else Text(dayName(date), Modifier.fillMaxWidth().background(palette.paper).padding(start = Edge, end = Edge, top = 18.dp, bottom = 6.dp), palette.muted, fontWeight = Strong)
            }
            items(list, { it.id }) { TransactionRow(describe(it), Modifier.animateItem(), it.assistant, files = countFiles(it, files)) { open(it) } }
        }
        val trouble = error
        when {
            shown == null && trouble != null -> item("error") { Empty(trouble.message.orEmpty(), action = "Reintentar") { tries++ } }
            shown == null -> item("loading") { Loading() }
            shown.isEmpty() && waiting.isEmpty() -> item("empty") { Empty(if (filter.isEmpty) "Aún no hay movimientos." else "Ningún movimiento coincide.") }
            next != null -> item("more") { Loading() }
        }
    }
}
