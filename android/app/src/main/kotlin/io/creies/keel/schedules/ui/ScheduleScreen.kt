package io.creies.keel.schedules.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.ui.Fact
import io.creies.keel.core.design.charts.Plot
import io.creies.keel.core.design.charts.bar
import io.creies.keel.core.design.charts.scaleOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.shortMonth
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.data.answer
import io.creies.keel.schedules.data.reopen
import io.creies.keel.schedules.data.setStatus
import io.creies.keel.schedules.domain.OccurrenceStatus
import io.creies.keel.schedules.domain.PastOccurrence
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleStatus
import io.creies.keel.schedules.domain.answeredIn
import io.creies.keel.schedules.domain.frequencyText
import io.creies.keel.session.DELETE
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenEnded
import io.creies.keel.session.rememberDoing
import io.creies.keel.session.screenModel
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun ScheduleScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val list by session.agenda.schedules.collectAsState()
    val details by session.agenda.details.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    LaunchedEffect(id, changes, connection.online) {
        if (!connection.online) return@LaunchedEffect
        try {
            session.agenda.refreshDetail(id)
        } catch (e: ApiError) {
            // The rest of the page does not need it.
            session.forgetIfClosed(e)
        }
    }
    val model = screenModel { ScheduleViewModel(tools, agenda::delete) { schedule, status -> setStatus(session, schedule, status) } }
    // Once deleted, the rest of the page is gone before it is told.
    WhenEnded(model.tasks) { if (it == DELETE) navigator.leave(Place.SchedulePage(id)) }
    val s = list?.schedules?.find { it.id == id }
    Header(s?.name.orEmpty(), onBack = navigator::back) {
        if (s != null) Action("Editar", Modifier.testTag("edit-schedule"), Look.Quiet) { navigator.open(Place.EditSchedule(s.id, isNew = false, SystemClock.elapsedRealtime())) }
    }
    if (s == null) return if (list == null) Loading() else Empty("Ese programado no existe.")
    val detail = details[id]
    val history = detail?.history.orEmpty()
    fun nameOf(account: String?) = accounts?.find { it.id == account }?.name.orEmpty()
    Page(Modifier.fillMaxSize().testTag("schedule-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(4.dp)) {
                BigFigure(s.amount, s.currency)
                Text("${frequencyText(s.recurrence)}${s.recurrence.until?.let { ", hasta el ${shortDate(it)}" }.orEmpty()}. ${if (s.toAccountId != null) "De ${nameOf(s.accountId)} a ${nameOf(s.toAccountId)}" else "En ${nameOf(s.accountId)}"}.")
                Muted(if (s.automatic) "Se registra solo en su fecha." else "Te pregunta antes de registrarlo.")
                Action("Cambiar monto", Modifier.padding(top = 6.dp).testTag("change-price")) { navigator.open(Place.NewPrice(s.id, SystemClock.elapsedRealtime())) }
            }
        }
        item("notices") { PriceNotices(listOf(s), Modifier.padding(top = 16.dp)) }
        if (s.pending.isNotEmpty()) {
            item("pending") { Heading("Por confirmar") }
            items(s.pending, { "pending ${it.date}" }) { PendingRow(s, it, Modifier.animateItem(), named = false) }
        }
        item("next") { Next(s, Modifier.padding(top = 20.dp)) }
        // Without its history it is not known whether it can be deleted.
        item("actions") { Actions(s, model, canDelete = detail != null && history.none { it.transactionId != null || it.status == OccurrenceStatus.Deleted }) }
        val prices = detail?.prices.orEmpty()
        if (prices.size > 1) {
            item("prices") {
                Heading("Cambios de monto")
                prices.forEach { Fact("Desde el ${shortDate(it.from)}", s.currency, it.amount) }
            }
        }
        item("history") {
            Heading("Historial")
            Paid(history, s)
            if (detail == null) Muted("Se ve cuando haya conexión.", Modifier.padding(horizontal = Edge))
            else if (history.isEmpty()) Muted("Todavía no se ha registrado ninguno.", Modifier.padding(horizontal = Edge))
        }
        items(history, { "past ${it.date}" }) { Past(s, it, Modifier.animateItem()) }
    }
}

@Composable
private fun Heading(text: String) = Title(text, Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp))

@Composable
private fun Next(s: Schedule, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val doing = rememberDoing()
    Sheet(modifier.testTag("next"), 2) {
        val next = s.next
        val since = s.stoppedFrom
        when {
            s.status != ScheduleStatus.Active -> {
                Title(s.status.label)
                if (since != null) Muted("Desde el ${shortDate(since)} no se registra nada. Al reanudarlo sigue con la próxima fecha, sin cobrar lo que pasó en medio.")
            }
            next == null -> Muted("No quedan fechas.")
            else -> {
                Muted("Lo próximo")
                Text("${shortDate(next.date)}, ${relativeDay(next.date)}")
                Amount(next.amount, s.currency, signed = s.kind == TransactionKind.Income, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                if ((s.id to next.date) in answeredIn(queued)) Muted("Ya lo registraste. Se envía cuando haya conexión.")
                else Buttons {
                    Action("Registrar ya", Modifier.testTag("record-now"), enabled = !doing.busy) { navigator.open(Place.Confirm(s.id, next.date, SystemClock.elapsedRealtime())) }
                    Action("Omitir esta vez", look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { answer(session, s, next.date, Resolution.Skip) } }
                }
            }
        }
    }
}

/** Pausing, cancelling and deleting change what will be charged: only with Keel answering. */
@Composable
private fun Actions(s: Schedule, model: ScheduleViewModel, canDelete: Boolean) {
    val connection by LocalSession.current.connection.state.collectAsState()
    val state by model.state.collectAsState()
    val enabled = state.busy.isEmpty() && connection.online
    val active = s.status == ScheduleStatus.Active
    fun set(status: ScheduleStatus) = model.setStatus(s, status)
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            if (!active) Action("Reanudar", Modifier.testTag("resume"), Look.Strong, enabled) { set(ScheduleStatus.Active) }
            if (s.isLive) Action("Pausar", Modifier.testTag("pause"), enabled = enabled) { set(ScheduleStatus.Paused) }
            if (s.status != ScheduleStatus.Cancelled && !s.finished) {
                Action("Cancelar ${if (s.subscription) "suscripción" else "programado"}", look = Look.Danger, enabled = enabled) { set(ScheduleStatus.Cancelled) }
            }
            if (canDelete) Action("Eliminar", Modifier.testTag("delete-schedule"), Look.Danger, enabled) {
                model.delete(s)
            }
        }
        if (!connection.online) Muted("Para cambiarlo necesitas conexión con Keel.")
    }
}

/** What each one really cost, once there are enough to compare. */
@Composable
private fun Paid(history: List<PastOccurrence>, s: Schedule) {
    val paid = remember(history) { history.mapNotNull { o -> o.amount?.let { o.date to it } }.take(12).asReversed() }
    if (paid.size < 3) return
    val p = palette
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val index = paid.indexOfFirst { it.first == chosen }.takeIf { it >= 0 } ?: paid.lastIndex
    val scale = remember(paid) { scaleOf(paid.map { it.second }) }
    val drawn = rememberDrawing("paid", lively = true)
    val text = "${shortDate(paid[index].first)}: ${said(paid[index].second, s.currency)}"
    Column(Modifier.padding(start = Edge, end = Edge, bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
        Plot(scale, paid.size, index, { chosen = paid[it].first }, "Lo registrado cada vez", text, shortMonth(paid.first().first), shortMonth(paid.last().first), slots = true) { a ->
            drawRect(p.track, Offset(a.x(index) - a.slot / 2, a.top), Size(a.slot, a.height), alpha = 0.7f)
            paid.forEachIndexed { i, (_, cents) -> bar(a, i, cents, 0, if (s.kind == TransactionKind.Income) p.income else p.spend, drawn()) }
        }
        Text(text)
    }
}

@Composable
private fun Past(s: Schedule, o: PastOccurrence, modifier: Modifier) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            end = {
                if (o.transactionId != null && o.amount != null) Amount(o.amount, s.currency)
                else if (o.status == OccurrenceStatus.Skipped || o.status == OccurrenceStatus.Deleted) {
                    Action("Volver a abrir", look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { reopen(session, s, o.date) } }
                }
            },
        ) {
            Text(shortDate(o.date))
            Muted(o.status.label)
        }
    }
}
