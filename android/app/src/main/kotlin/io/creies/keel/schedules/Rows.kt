package io.creies.keel.schedules

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.Keel
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.CalendarFlow
import io.creies.keel.api.CalendarItem
import io.creies.keel.api.CalendarSource
import io.creies.keel.api.CalendarStatus
import io.creies.keel.api.Mismatch
import io.creies.keel.api.PendingOccurrence
import io.creies.keel.api.PriceIncrease
import io.creies.keel.api.Resolution
import io.creies.keel.api.Schedule
import io.creies.keel.api.TransactionKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.shared.MarkBadge
import io.creies.keel.shared.marksOf
import io.creies.keel.transactions.Buttons

/** With the drawing of its category, like the transactions it records. */
@Composable
fun ScheduleBadge(s: Schedule) {
    val categories by LocalKeel.current.categories.collectAsState()
    val marks = remember(categories) { marksOf(categories.orEmpty()) }
    MarkBadge(
        marks[s.categoryId],
        fallback = when (s.kind) {
            TransactionKind.Transfer -> Pictures.Transfer
            TransactionKind.Income -> Pictures.Work
            else -> if (s.subscription) Pictures.Repeat else Pictures.Receipt
        },
    )
}

/** Runs one thing at a time, with the phone saying how it went. */
class Doing(private val keel: Keel, private val haptic: HapticFeedback) {
    var busy by mutableStateOf(false)
        private set

    fun run(then: () -> Unit = {}, f: suspend () -> Unit) {
        busy = true
        keel.act(done = { why ->
            busy = false
            haptic.performHapticFeedback(if (why == null) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            if (why == null) then()
        }, f)
    }
}

@Composable
fun rememberDoing(): Doing {
    val keel = LocalKeel.current
    val haptic = LocalHapticFeedback.current
    return remember { Doing(keel, haptic) }
}

/** A date that arrived and waits for an answer. */
@Composable
fun PendingRow(s: Schedule, o: PendingOccurrence, modifier: Modifier = Modifier, named: Boolean = true) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    Column(modifier.testTag("pending")) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            onClick = if (named) ({ navigator.open(Place.SchedulePage(s.id)) }) else null,
            icon = if (named) ({ ScheduleBadge(s) }) else null,
            end = { Amount(o.amount, s.currency, signed = s.kind == TransactionKind.Income) },
        ) {
            Text(if (named) s.name else shortDate(o.date))
            Muted(if (named) "${shortDate(o.date)}, ${relativeDay(o.date)}" else relativeDay(o.date))
            o.issue?.let { Muted(it.text) }
        }
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Confirmar", Modifier.testTag("confirm"), Look.Strong, !doing.busy) { navigator.open(Place.Confirm(s.id, o.date, SystemClock.elapsedRealtime())) }
                Action("Omitir", look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { answer(keel, s, o.date, Resolution.Skip) } }
            }
        }
    }
}

/** What went up, and what the bank charged differently. */
@Composable
fun PriceNotices(schedules: List<Schedule>, modifier: Modifier = Modifier) {
    val list = schedules.filter { it.increase != null || it.mismatch != null }
    if (list.isEmpty()) return
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        list.forEach { s ->
            s.increase?.let { Increase(s, it) }
            s.mismatch?.let { Charged(s, it) }
        }
    }
}

@Composable
private fun Increase(s: Schedule, i: PriceIncrease) {
    val navigator = LocalNavigator.current
    Sheet(Modifier.testTag("increase"), onClick = { navigator.open(Place.SchedulePage(s.id)) }) {
        Text("${s.name} ${if (i.from > today()) "sube" else "subió"} un ${percentUp(i.previous, i.amount)}\u00a0%", fontWeight = Strong)
        Muted("De ${said(i.previous, s.currency)} a ${said(i.amount, s.currency)} desde el ${shortDate(i.from)}.")
    }
}

@Composable
private fun Charged(s: Schedule, m: Mismatch) {
    val keel = LocalKeel.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    Sheet(Modifier.testTag("mismatch")) {
        Text("${s.name} está dos veces", fontWeight = Strong)
        Muted("El banco cobró ${said(m.charged.amount, s.currency)} el ${shortDate(m.charged.date)}, y aquí quedó registrado ${said(m.recorded, s.currency)}.")
        Action("Dejar solo el del banco", enabled = !doing.busy && connection.online) { doing.run { answer(keel, s, m.date, Resolution.Link(m.charged.transactionId, updatePrice = true)) } }
    }
}

/** Something to pay or receive on a date. */
@Composable
fun AgendaRow(i: CalendarItem, schedule: Schedule?, modifier: Modifier = Modifier, showsDate: Boolean = false, ruled: Boolean = true) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val accounts by keel.accounts.collectAsState(null)
    val queued by keel.outbox.list.collectAsState()
    val now = today()
    val late = i.source == CalendarSource.Card && i.status == CalendarStatus.Due && i.date < now
    val waits = i.source == CalendarSource.Schedule && queued.isNotEmpty() && (i.id to i.date) in answeredIn(queued)
    val notes = listOfNotNull(
        if (showsDate && i.status != CalendarStatus.Recorded) "${shortDate(i.date)}, ${relativeDay(i.date, now)}" else null,
        when (i.source) {
            CalendarSource.Card -> if (late) "Pago vencido" else if (i.estimated) "Pago mínimo estimado" else "Pago mínimo"
            CalendarSource.Cdt -> if (i.status == CalendarStatus.Due) "CDT: ya debió llegar" else "Paga tu CDT"
            CalendarSource.Loan -> if (i.date < now) "Préstamo: ya pasó su fecha" else "Último día del préstamo"
            CalendarSource.Schedule -> if (i.status == CalendarStatus.Due) "Por confirmar" else null
        },
        if (waits) "Por enviar" else if (i.status == CalendarStatus.Recorded) "Registrado" else null,
        if (i.onCard) "Se carga a ${accounts?.find { it.id == schedule?.accountId }?.name ?: "la tarjeta"}" else null,
        if (i.source == CalendarSource.Schedule && i.kind == TransactionKind.Transfer) "Transferencia" else null,
    ).joinToString(". ")
    val place = placeOf(i.source, i.id)
    Column(modifier.testTag("agenda")) {
        if (ruled) Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            onClick = { navigator.open(place) },
            icon = {
                when {
                    schedule != null -> ScheduleBadge(schedule)
                    i.source == CalendarSource.Card -> Badge(Pictures.Card, if (late) palette.alert else palette.accent)
                    i.source == CalendarSource.Cdt -> Badge(Pictures.Growth, palette.income)
                    i.source == CalendarSource.Loan -> Badge(Pictures.Loan, palette.accent)
                    else -> Badge(Pictures.Repeat, palette.muted)
                }
            },
            end = { Amount(i.amount, i.currency, signed = i.flow == CalendarFlow.Receive, color = if (i.status == CalendarStatus.Recorded) palette.muted else palette.ink) },
        ) {
            Text(i.name)
            if (late) Problem(notes) else Muted(notes)
        }
        if (schedule != null && i.status == CalendarStatus.Due) {
            Action("Confirmar", Modifier.padding(start = Edge, end = Edge, bottom = 10.dp).testTag("confirm")) { navigator.open(Place.Confirm(schedule.id, i.date, SystemClock.elapsedRealtime())) }
        }
    }
}
