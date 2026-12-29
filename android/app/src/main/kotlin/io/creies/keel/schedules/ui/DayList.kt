package io.creies.keel.schedules.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.dayName
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.DayState
import io.creies.keel.schedules.domain.DayThings
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.formOf
import io.creies.keel.transactions.ui.TransactionRow
import io.creies.keel.transactions.ui.countFiles
import io.creies.keel.transactions.ui.rememberDescribe

/** Everything of the chosen day: first what is scheduled and then what is recorded, each one opening what it is about. */
internal fun LazyListScope.dayList(date: String, things: DayThings?, scheduleOf: (CalendarItem) -> Schedule?) {
    item("day") { DayHeading(dayName(date).capital()) }
    if (things == null) {
        item("none") { Muted(tr("Nada este día."), Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
        return
    }
    if (things.coming.isNotEmpty()) item("coming") { Key(things.states.filter { it != DayState.Recorded }) }
    items(things.coming, { "${it.source} ${it.id} ${it.date}" }) { AgendaRow(it, scheduleOf(it), Modifier.animateItem()) }
    if (things.recorded.isNotEmpty()) item("recorded") { Key(listOf(DayState.Recorded)) }
    items(things.recorded, { "recorded ${it.id}" }) { Recorded(it, Modifier.animateItem()) }
}

@Composable
internal fun DayHeading(text: String) = Title(text, Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 8.dp))

/** What each mark means. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Key(states: List<DayState>) {
    FlowRow(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
        states.forEach { state ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Mark(state)
                Muted(state.label)
            }
        }
    }
}

@Composable
private fun Recorded(m: Transaction, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val files by session.files.list.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val describe = rememberDescribe()
    val waiting = queued.find { it.id == m.id }
    TransactionRow(describe(m), modifier, m.assistant, files = countFiles(m, files)) {
        // The date of a schedule is corrected where it was confirmed: it is not a transaction of its own yet.
        val o = waiting?.occurrence
        navigator.open(if (o != null) Place.Confirm(o.schedule, o.due, SystemClock.elapsedRealtime()) else Place.Record(formOf(m), SystemClock.elapsedRealtime()))
    }
    if (waiting != null) Muted(tr("Por enviar"), modifier.padding(horizontal = Edge))
}
