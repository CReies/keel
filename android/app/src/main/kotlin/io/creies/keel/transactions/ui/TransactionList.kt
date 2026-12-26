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
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.answer
import io.creies.keel.schedules.linkTo
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenEnded
import io.creies.keel.session.screenModel
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.RECENT
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.describe
import io.creies.keel.transactions.domain.formOf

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
    val navigator = LocalNavigator.current
    val files by LocalSession.current.files.list.collectAsState()
    val describe = rememberDescribe()
    val model = screenModel {
        ListViewModel(
            filter, KeptHere(recent, categories.all, outbox.list), connection.state, sync.changes,
            ask = { f, before, limit -> client.transactions.transactions(f, before, limit) }, onFailure = this::forgetIfClosed,
        )
    }
    val queue = screenModel {
        QueuedViewModel(tools, QueuedWriter(outbox::discard, outbox::keepMine, outbox::keepTheirs, outbox::keepBoth) { q, o, c ->
            // Asked again: with its price of now it is known whether this is a new one.
            val s = client.schedules.schedule(o.schedule).schedule
            answer(this, s, o.due, linkTo(s, o.due, c))
            outbox.keepTheirs(q)
        })
    }
    WhenEnded(queue.tasks)
    LaunchedEffect(model, filter) { model.show(filter) }
    LaunchedEffect(model) { model.watch() }
    val state by model.state.collectAsState()
    val scroll = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { scroll.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 12 } } }
    val next = state.next
    LaunchedEffect(nearEnd, next) { if (nearEnd && next != null) model.readOn(next) }

    fun open(m: Transaction) = navigator.open(Place.Record(formOf(m), SystemClock.elapsedRealtime()))
    Page(Modifier.fillMaxSize(), 24.dp, scroll) {
        item("header") { header() }
        if (state.waiting.isNotEmpty()) {
            item("waiting") { Title("Por enviar", Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 6.dp)) }
            items(state.waiting, { "waiting ${it.id}" }) { q ->
                Unsent(q, queue, describe) { m ->
                    // The date of a schedule is corrected where it was confirmed: it is not a transaction of its own yet.
                    val o = q.occurrence
                    if (o != null) navigator.open(Place.Confirm(o.schedule, o.due, SystemClock.elapsedRealtime())) else open(m)
                }
            }
        }
        if (!state.isOnline) item("old") { Muted("Sin conexión solo están tus $RECENT movimientos más recientes.", Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
        val days = state.days
        days.orEmpty().forEach { (date, list) ->
            stickyHeader("day $date") { Day(date) }
            items(list, { it.id }) { TransactionRow(describe(it), Modifier.animateItem(), it.assistant, files = countFiles(it, files)) { open(it) } }
        }
        val trouble = state.error
        when {
            days == null && trouble != null -> item("error") { Empty(trouble, action = "Reintentar", onClick = model::retry) }
            days == null -> item("loading") { Loading() }
            days.isEmpty() && state.waiting.isEmpty() -> item("empty") { Empty(if (filter.isEmpty) "Aún no hay movimientos." else "Ningún movimiento coincide.") }
            next != null -> item("more") { Loading() }
        }
    }
}

@Composable
private fun Unsent(q: Queued, model: QueuedViewModel, describe: (Transaction) -> Line, onOpen: (Transaction) -> Unit) {
    val o = q.occurrence
    when {
        q.theirs != null -> ConflictRow(q, q.theirs, model, describe)
        o?.similar != null -> SimilarRow(q, o, o.similar, model, describe)
        else -> WaitingRow(q, model, describe, onOpen)
    }
}

@Composable
private fun Day(date: String) {
    // Over glass there is no color of the page to cover what goes by: the date has its own piece.
    if (finish.cards == Cards.Glass) Box(Modifier.padding(start = Edge - 6.dp, top = 10.dp, bottom = 6.dp)) {
        Text(dayName(date), Modifier.background(palette.sheet.copy(alpha = 0.92f), finish.chip).border(1.dp, shine, finish.chip).padding(horizontal = 14.dp, vertical = 5.dp), palette.muted, fontWeight = Strong)
    } else Text(dayName(date), Modifier.fillMaxWidth().background(palette.paper).padding(start = Edge, end = Edge, top = 18.dp, bottom = 6.dp), palette.muted, fontWeight = Strong)
}
