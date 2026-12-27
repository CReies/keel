package io.creies.keel.schedules.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleGroup
import io.creies.keel.schedules.domain.ScheduleTotal
import io.creies.keel.schedules.domain.frequencyText
import io.creies.keel.schedules.domain.rounded
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.TransactionKind

private val GROUPS = listOf<Pair<String, (Schedule) -> Boolean>>(
    "Suscripciones" to { it.subscription },
    "Otros pagos" to { it.kind == TransactionKind.Expense && !it.subscription },
    "Ingresos" to { it.kind == TransactionKind.Income },
    "Transferencias" to { it.kind == TransactionKind.Transfer },
)

@Composable
fun SchedulesScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val data by session.agenda.schedules.collectAsState()
    val failure by session.sync.failure.collectAsState()
    var showsRest by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditSchedule(newId(), isNew = true, SystemClock.elapsedRealtime()))
    Header("Programados", onBack = navigator::back) {
        IconAction(Pictures.Calendar, "Calendario") { navigator.open(Place.Calendar) }
        IconAction(Pictures.Plus, "Programar", Modifier.testTag("add-schedule")) { add() }
    }
    val (schedules, totals) = data ?: return failure?.let { Empty(it.message.orEmpty(), action = "Reintentar") { session.sync.start() } } ?: Loading()
    if (schedules.isEmpty()) {
        return Empty("Agrega tus suscripciones, el arriendo o la nómina. Keel los registra en su fecha, solo o preguntándote, y te muestra cuándo toca pagar.", action = "Programar", look = Look.Strong) { add() }
    }
    val (live, rest) = schedules.partition { it.isLive }
    val pending = schedules.flatMap { s -> s.pending.map { s to it } }.sortedBy { it.second.date }
    Page(Modifier.fillMaxSize().testTag("schedule-list"), 24.dp) {
        if (totals.isNotEmpty()) item("totals") { Totals(totals, Modifier.padding(bottom = 20.dp)) }
        item("notices") { PriceNotices(schedules, Modifier.padding(bottom = 20.dp)) }
        if (pending.isNotEmpty()) {
            item("pending") { Heading("Por confirmar") }
            items(pending, { (s, o) -> "pending ${s.id} ${o.date}" }) { (s, o) -> PendingRow(s, o, Modifier.animateItem()) }
        }
        GROUPS.forEach { (title, belongs) ->
            val list = live.filter(belongs).sortedBy { it.next?.date }
            if (list.isEmpty()) return@forEach
            item(title) { Heading(title) }
            items(list, { it.id }) { ScheduleRow(it, Modifier.animateItem()) }
        }
        if (rest.isNotEmpty()) {
            val open = showsRest || live.isEmpty()
            item("rest") {
                Action("${if (open) "Ocultar" else "Ver"} en pausa, cancelados y terminados (${rest.size})", Modifier.padding(start = 10.dp, top = 16.dp), Look.Quiet, enabled = live.isNotEmpty()) { showsRest = !showsRest }
            }
            if (open) items(rest, { it.id }) { ScheduleRow(it, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun Heading(text: String) = Title(text, Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 10.dp))

@Composable
private fun Totals(totals: List<ScheduleTotal>, modifier: Modifier) {
    val subscriptions = totals.filter { it.group == ScheduleGroup.Subscriptions }
    Column(modifier.padding(horizontal = Edge), Arrangement.spacedBy(6.dp)) {
        Muted(if (subscriptions.isEmpty()) "Al mes" else "Suscripciones al mes")
        subscriptions.forEach { t ->
            BigFigure(rounded(t.monthly, t.currency), t.currency, first = t == subscriptions.first())
            Muted("${pluralize(t.count, "suscripción", "suscripciones")}, ${said(rounded(t.yearly, t.currency), t.currency)} al año.")
        }
        totals.groupBy { it.currency }.forEach { (currency, list) ->
            // Against the largest of its currency: what comes in and what is already committed.
            val most = list.maxOf { it.monthly }.coerceAtLeast(1)
            if (list.size > 1 || list.single().group != ScheduleGroup.Subscriptions) list.forEach { t ->
                val (name, color) = when (t.group) {
                    ScheduleGroup.Subscriptions -> "Suscripciones" to palette.accent
                    ScheduleGroup.Payments -> "Otros pagos" to palette.spend
                    ScheduleGroup.Income -> "Ingresos" to palette.income
                }
                Column(Modifier.padding(top = 6.dp), Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(name)
                        Amount(rounded(t.monthly, currency), currency, signed = t.group == ScheduleGroup.Income)
                    }
                    Gauge(t.monthly.toFloat() / most, color, height = 8.dp)
                }
            }
        }
    }
}

@Composable
private fun ScheduleRow(s: Schedule, modifier: Modifier) {
    val navigator = LocalNavigator.current
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(onClick = { navigator.open(Place.SchedulePage(s.id)) }, icon = { ScheduleBadge(s) }, end = { Amount(s.amount, s.currency, signed = s.kind == TransactionKind.Income) }) {
            Text(s.name)
            Muted("${frequencyText(s.recurrence)}. ${s.next?.let { "Próximo: ${shortDate(it.date)}" } ?: if (s.finished) "Terminado" else s.status.label}")
        }
    }
}
