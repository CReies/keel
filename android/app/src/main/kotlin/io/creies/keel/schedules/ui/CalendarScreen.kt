package io.creies.keel.schedules.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.Move
import io.creies.keel.core.design.effects.transitionOf
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.DayState
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.gridDays
import io.creies.keel.schedules.domain.inMonth
import io.creies.keel.schedules.domain.monthTransactions
import io.creies.keel.schedules.domain.thingsByDay
import io.creies.keel.session.LocalSession

/** What already happened and what is coming, by day. Touching one lists all it has. */
@Composable
fun CalendarScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val current = monthOffset(today(), 0)
    var month by rememberSaveable { mutableStateOf(current) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    val months by session.agenda.months.collectAsState()
    val asked by session.agenda.recorded.months.collectAsState()
    val recent by session.recent.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val list by session.agenda.schedules.collectAsState()
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    var error by remember(month) { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(month, changes, connection.online, tries) {
        session.agenda.recorded.restore()
        if (!connection.online) return@LaunchedEffect
        try {
            session.agenda.refreshMonth(month)
            session.agenda.recorded.refresh(month)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
        refreshBeside(session, month)
    }
    fun go(to: String) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        month = to
        day = null
    }
    Header(tr("Calendario"), onBack = navigator::back) {
        if (month != current || (day != null && day != today())) Action(tr("Hoy"), look = Look.Quiet) {
            go(current)
        }
    }
    MonthTitle(month) { go(monthOffset(month, it)) }
    val c = months[month]
    val recorded = remember(month, asked, recent, queued, connection.online) { monthTransactions(month, asked[month], recent, queued, connection.online) }
    fun thingsOf(m: String) = thingsByDay(months[m]?.items.orEmpty(), monthTransactions(m, asked[m], recent, queued, connection.online).orEmpty())
    val days = remember(month, months, asked, recent, queued, connection.online) { gridDays(month, ::thingsOf) }
    val selected = day ?: if (month == current) today() else days.keys.filter { inMonth(it, month) }.minOrNull() ?: month
    val schedules = list?.schedules.orEmpty()
    fun of(i: CalendarItem): Schedule? = if (i.source == CalendarSource.Schedule) schedules.find { it.id == i.id } else null
    val style = finish
    Page(Modifier.fillMaxSize().testTag("calendar-page"), 24.dp) {
        item("actions") {
            Column(Modifier.padding(horizontal = Edge)) {
                Buttons {
                    Action(tr("Programados"), Modifier.testTag("schedules")) { navigator.open(Place.Schedules) }
                    Action(tr("Programar"), Modifier.testTag("calendar-add"), Look.Strong) { navigator.open(Place.EditSchedule(newId(), isNew = true, SystemClock.elapsedRealtime())) }
                }
            }
        }
        // Without a connection, what is recorded is worth seeing even without what is scheduled.
        if (c == null && (connection.online || recorded == null)) {
            item("wait") {
                val why = error
                when {
                    why != null -> Empty(why.message.orEmpty(), action = tr("Reintentar")) { tries++ }
                    !connection.online -> Muted(tr("Sin conexión solo están este mes y el siguiente."), Modifier.padding(Edge))
                    else -> Loading()
                }
            }
            return@Page
        }
        item("totals") {
            Column(Modifier.padding(horizontal = Edge, vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
                if (c == null) Muted(tr("Sin conexión, puede faltar algo de este mes."))
                c?.totals?.forEach { t ->
                    val receives = if (t.toReceive > 0) " " + tr("Por recibir: {amount}.", "amount" to said(t.toReceive, t.currency)) else ""
                    Text(tr("Por pagar: {amount}.", "amount" to said(t.toPay, t.currency)) + receives)
                }
            }
        }
        item("month") {
            AnimatedContent(month, transitionSpec = { transitionOf(if (targetState > initialState) Move.Deeper else Move.Back, style) }, label = "month") { m ->
                // The one that leaves is drawn with its own days.
                val shown = if (m == month) days else gridDays(m, ::thingsOf)
                MonthGrid(m, shown, selected, onMove = { go(monthOffset(month, it)) }) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    // A day of a month beside goes there, with that day chosen.
                    if (!inMonth(it, month)) month = monthOffset(it, 0)
                    day = it
                }
            }
        }
        item("key") { Key(DayState.entries) }
        dayList(selected, days[selected], ::of)
        if (recorded == null) item("recorded-wait") { error?.let { Empty(it.message.orEmpty(), action = tr("Reintentar")) { tries++ } } ?: Loading() }
        val overdue = c?.overdue.orEmpty()
        if (overdue.isNotEmpty()) {
            item("overdue") { DayHeading(tr("De antes")) }
            items(overdue, { "overdue ${it.source} ${it.id} ${it.date}" }) { AgendaRow(it, of(it), Modifier.animateItem(), showsDate = true) }
        }
    }
}
