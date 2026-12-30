package io.creies.keel.schedules.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Buttons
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
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.data.answer
import io.creies.keel.schedules.data.confirm
import io.creies.keel.schedules.domain.CalendarFlow
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.CalendarStatus
import io.creies.keel.schedules.domain.Mismatch
import io.creies.keel.schedules.domain.PendingOccurrence
import io.creies.keel.schedules.domain.PriceIncrease
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.answeredIn
import io.creies.keel.schedules.domain.percentUp
import io.creies.keel.schedules.placeOf
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.transactions.domain.TransactionKind

/** With the drawing of its category, like the transactions it records. */
@Composable
fun ScheduleBadge(s: Schedule) {
    val categories by LocalSession.current.categories.all.collectAsState()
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

/** A date that arrived and waits for an answer. */
@Composable
fun PendingRow(s: Schedule, o: PendingOccurrence, modifier: Modifier = Modifier, named: Boolean = true) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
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
                Action(tr("Confirmar"), Modifier.testTag("confirm"), Look.Strong, !doing.busy) { navigator.open(Place.Confirm(s.id, o.date, SystemClock.elapsedRealtime())) }
                Action(tr("Omitir"), look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { answer(session, s, o.date, Resolution.Skip) } }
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
        Text(percentUp(i.previous, i.amount).let { if (i.from > today()) tr("{name} sube un {percent}\u00a0%", "name" to s.name, "percent" to it) else tr("{name} subió un {percent}\u00a0%", "name" to s.name, "percent" to it) }, fontWeight = Strong)
        Muted(tr("De {value} a {value2} desde el {date}.", "value" to said(i.previous, s.currency), "value2" to said(i.amount, s.currency), "date" to shortDate(i.from)))
    }
}

@Composable
private fun Charged(s: Schedule, m: Mismatch) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    Sheet(Modifier.testTag("mismatch")) {
        Text(tr("{name} está dos veces", "name" to s.name), fontWeight = Strong)
        Muted(tr("El banco cobró {value} el {date}, y aquí quedó registrado {value2}.", "value" to said(m.charged.amount, s.currency), "date" to shortDate(m.charged.date), "value2" to said(m.recorded, s.currency)))
        Action(tr("Dejar solo el del banco"), enabled = !doing.busy && connection.online) { doing.run { answer(session, s, m.date, Resolution.Link(m.charged.transactionId, updatePrice = true)) } }
    }
}

/** Something to pay or receive on a date. */
@Composable
fun AgendaRow(i: CalendarItem, schedule: Schedule?, modifier: Modifier = Modifier, showsDate: Boolean = false, ruled: Boolean = true) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val queued by session.outbox.list.collectAsState()
    val now = today()
    val late = i.source == CalendarSource.Card && i.status == CalendarStatus.Due && i.date < now
    val waits = i.source == CalendarSource.Schedule && queued.isNotEmpty() && (i.id to i.date) in answeredIn(queued)
    val notes = listOfNotNull(
        if (showsDate && i.status != CalendarStatus.Recorded) "${shortDate(i.date)}, ${relativeDay(i.date, now)}" else null,
        when (i.source) {
            CalendarSource.Card -> if (late) tr("Pago vencido") else if (i.estimated) tr("Pago mínimo estimado") else tr("Pago mínimo")
            CalendarSource.Cdt -> if (i.status == CalendarStatus.Due) tr("CDT: ya debió llegar") else tr("Paga tu CDT")
            CalendarSource.Loan -> if (i.date < now) tr("Préstamo: ya pasó su fecha") else tr("Último día del préstamo")
            CalendarSource.Schedule -> if (i.status == CalendarStatus.Due) tr("Por confirmar") else null
        },
        if (waits) tr("Por enviar") else if (i.status == CalendarStatus.Recorded) tr("Registrado") else null,
        if (i.onCard) accounts?.find { it.id == schedule?.accountId }?.name?.let { tr("Se carga a {card}", "card" to it) } ?: tr("Se carga a la tarjeta") else null,
        if (i.source == CalendarSource.Schedule && i.kind == TransactionKind.Transfer) tr("Transferencia") else null,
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
            Action(tr("Confirmar"), Modifier.padding(start = Edge, end = Edge, bottom = 10.dp).testTag("confirm")) { navigator.open(Place.Confirm(schedule.id, i.date, SystemClock.elapsedRealtime())) }
        }
    }
}
