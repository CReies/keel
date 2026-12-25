@file:OptIn(ExperimentalFoundationApi::class)

package io.creies.keel.transactions

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.api.Candidate
import io.creies.keel.api.Filter
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionKind
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.shine
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.errorText
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.offline.Occurrence
import io.creies.keel.offline.Queued
import io.creies.keel.offline.RECENT
import io.creies.keel.offline.asTransaction
import io.creies.keel.offline.filterRecent
import io.creies.keel.schedules.answer
import io.creies.keel.schedules.linkTo
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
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
            items(list, { it.id }) { TransactionRow(describe(it), Modifier.animateItem(), it.assistant) { open(it) } }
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

@Composable
private fun TransactionRow(v: Line, modifier: Modifier = Modifier, assistant: Boolean = false, date: String? = null, onClick: (() -> Unit)?) {
    val categories by LocalSession.current.categories.all.collectAsState()
    val marks = remember(categories) { marksOf(categories.orEmpty()) }
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            onClick = onClick,
            icon = {
                MarkBadge(
                    marks[v.categoryId],
                    fallback = when {
                        v.kind == TransactionKind.Transfer -> Pictures.Transfer
                        !v.kind.hasCategory -> Pictures.Balance
                        else -> Pictures.Tag
                    },
                )
            },
            end = { Amount(v.amount, v.currency, signed = v.signed, color = if (v.signed && v.amount > 0) palette.inflow else palette.ink) },
        ) {
            Text(v.title, maxLines = 2)
            Muted(listOfNotNull(date?.let(::shortDate), v.detail, "por el Banker".takeIf { assistant }).joinToString(", "))
        }
    }
}

@Composable
private fun WaitingRow(q: Queued, describe: (Transaction) -> Line, onOpen: (Transaction) -> Unit) {
    val session = LocalSession.current
    val m = asTransaction(q.input)
    TransactionRow(describe(m), date = m.date) { onOpen(m) }
    q.error?.let { e ->
        Column(Modifier.padding(horizontal = Edge, vertical = 6.dp)) {
            Problem("Keel no lo aceptó. ${errorText(e)}")
            Buttons {
                Action("Corregir") { onOpen(m) }
                Action("Descartar", look = Look.Danger) {
                    session.writer.act { session.outbox.discard(q.id) }
                    session.notices.say("Movimiento descartado")
                }
            }
        }
    }
}

@Composable
private fun ConflictRow(q: Queued, theirs: Transaction, describe: (Transaction) -> Line) {
    val session = LocalSession.current
    var choosing by remember { mutableStateOf(false) }
    fun choose(text: String, f: suspend () -> Unit) {
        choosing = true
        session.writer.act(done = { error ->
            choosing = false
            if (error == null) session.notices.say(text)
        }, f)
    }
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("Este movimiento se cambió aquí y también desde otro dispositivo. ¿Cuál queda?", Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted("En este celular", Modifier.padding(horizontal = Edge))
        TransactionRow(describe(asTransaction(q.input)), date = q.input.date, onClick = null)
        Muted("En Keel", Modifier.padding(horizontal = Edge))
        TransactionRow(describe(theirs), date = theirs.date, onClick = null)
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Dejar el de este celular", enabled = !choosing) { choose("Quedó el de este celular") { session.outbox.keepMine(q) } }
                Action("Dejar el de Keel", enabled = !choosing) { choose("Quedó el de Keel") { session.outbox.keepTheirs(q) } }
            }
        }
    }
}

/** Confirmed here without a connection, and meanwhile Keel got one that may be the same payment. */
@Composable
private fun SimilarRow(q: Queued, o: Occurrence, c: Candidate, describe: (Transaction) -> Line) {
    val session = LocalSession.current
    val doing = rememberDoing()
    val line = describe(asTransaction(q.input))
    Column(Modifier.padding(vertical = 6.dp).testTag("similar")) {
        Text("¿Es el mismo pago? Lo confirmaste aquí y a Keel llegó uno parecido.", Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted("Lo que confirmaste", Modifier.padding(horizontal = Edge))
        TransactionRow(line, date = q.input.date, onClick = null)
        Muted("Lo que llegó: ${c.description.ifEmpty { "sin descripción" }}, ${said(c.amount, line.currency)}, del ${shortDate(c.date)}.", Modifier.padding(horizontal = Edge))
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Es el mismo", Modifier.testTag("same"), Look.Strong, !doing.busy) {
                    doing.run {
                        // Asked again: with its price of now it is known whether this is a new one.
                        val s = session.client.schedules.schedule(o.schedule).schedule
                        answer(session, s, o.due, linkTo(s, o.due, c))
                        session.outbox.keepTheirs(q)
                    }
                }
                Action("Son dos pagos", enabled = !doing.busy) { doing.run { session.outbox.keepBoth(q) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Buttons(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
