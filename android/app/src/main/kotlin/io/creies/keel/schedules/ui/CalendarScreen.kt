package io.creies.keel.schedules.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Dot
import io.creies.keel.core.design.charts.DotMark
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Tone
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.Move
import io.creies.keel.core.design.effects.transitionOf
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.chosenColor
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.onChosen
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.dayAndMonth
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.schedules.domain.CalendarFlow
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.CalendarStatus
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.weeksOf
import io.creies.keel.session.LocalSession

private val DAYS = listOf("L", "M", "M", "J", "V", "S", "D")

/** What has to be paid and what arrives, by day. Touching a day leaves only that one in the list. */
@Composable
fun CalendarScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val current = monthOffset(today(), 0)
    var month by rememberSaveable { mutableStateOf(current) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    val months by session.agenda.months.collectAsState()
    val list by session.agenda.schedules.collectAsState()
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    var error by remember(month) { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(month, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        try {
            session.agenda.refreshMonth(month)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    fun go(to: String) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        month = to
        day = null
    }
    val name = monthName(month)
    Header(name.capital(), onBack = navigator::back) {
        if (month != current) Action("Hoy", look = Look.Quiet) { go(current) }
        IconAction(Pictures.Previous, "Mes anterior") { go(monthOffset(month, -1)) }
        IconAction(Pictures.Next, "Mes siguiente") { go(monthOffset(month, 1)) }
    }
    val c = months[month]
    val schedules = list?.schedules.orEmpty()
    fun of(i: CalendarItem): Schedule? = if (i.source == CalendarSource.Schedule) schedules.find { it.id == i.id } else null
    val days = remember(c, day) { c?.items.orEmpty().filter { day == null || it.date == day }.groupBy { it.date }.toList() }
    val style = finish
    Page(Modifier.fillMaxSize().testTag("calendar-page"), 24.dp) {
        item("month") {
            AnimatedContent(month, transitionSpec = { transitionOf(if (targetState > initialState) Move.Deeper else Move.Back, style) }, label = "month") { m ->
                Month(m, months[m]?.items.orEmpty(), day, onMove = { go(monthOffset(month, it)) }) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    day = it.takeIf { d -> d != day }
                }
            }
        }
        if (c == null) {
            item("wait") {
                val why = error
                when {
                    why != null -> Empty(why.message.orEmpty(), action = "Reintentar") { tries++ }
                    !connection.online -> Muted("Sin conexión solo están este mes y el siguiente.", Modifier.padding(Edge))
                    else -> Loading()
                }
            }
            return@Page
        }
        item("totals") {
            Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Key("Por pagar", palette.spend, bar = true)
                    Key("Por recibir", palette.income, bar = true, dot = Dot.Ring)
                    Key("Listo", palette.border, bar = true)
                }
                c.totals.forEach { t ->
                    val receives = if (t.toReceive > 0) ". Por recibir: ${said(t.toReceive, t.currency)}" else ""
                    Text("Por pagar: ${said(t.toPay, t.currency)}$receives.")
                }
            }
        }
        if (c.overdue.isNotEmpty() && day == null) {
            item("overdue") { Heading("De antes") }
            items(c.overdue, { "overdue ${it.source} ${it.id} ${it.date}" }) { AgendaRow(it, of(it), Modifier.animateItem(), showsDate = true) }
        }
        days.forEach { (date, items) ->
            item("day $date") { Heading(dayName(date).capital()) }
            items(items, { "${it.source} ${it.id} ${it.date}" }) { AgendaRow(it, of(it), Modifier.animateItem()) }
        }
        if (days.isEmpty()) {
            val chosen = day
            item("none") { Muted(if (chosen != null) "Nada el ${dayAndMonth(chosen)}." else "Nada programado en $name.", Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
        }
        if (day != null) item("all") { Action("Ver todo el mes", Modifier.padding(start = 10.dp, top = 8.dp), Look.Quiet) { day = null } }
    }
}

@Composable
private fun Heading(text: String) = Title(text, Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 8.dp))

/** Sliding it sideways changes the month. */
@Composable
private fun Month(month: String, items: List<CalendarItem>, chosen: String?, onMove: (Long) -> Unit, onDay: (String) -> Unit) {
    val byDay = remember(items) { items.groupBy { it.date } }
    val weeks = remember(month) { weeksOf(month) }
    val move by rememberUpdatedState(onMove)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).pointerInput(Unit) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = { if (dragged > 56.dp.toPx()) move(-1) else if (dragged < -56.dp.toPx()) move(1) },
            ) { change, by ->
                change.consume()
                dragged += by
            }
        },
    ) {
        Row(Modifier.clearAndSetSemantics {}) { DAYS.forEach { Box(Modifier.weight(1f).height(28.dp), Alignment.Center) { Muted(it) } } }
        weeks.forEach { week -> Row { week.forEach { date -> Day(date, byDay[date].orEmpty(), date != null && date == chosen, onDay) } } }
    }
}

@Composable
private fun RowScope.Day(date: String?, items: List<CalendarItem>, on: Boolean, onDay: (String) -> Unit) {
    val p = palette
    if (date == null) return Box(Modifier.weight(1f).height(50.dp))
    val isToday = date == today()
    val back by animateColorAsState(if (on) chosenColor else if (items.isNotEmpty()) p.sheet else Color.Transparent, label = "day")
    val shape = finish.bubble
    val inDots = finish.chart.kind == ChartKind.Dots
    val says = "${dayAndMonth(date)}${if (items.isEmpty()) "" else ", ${pluralize(items.size, "pago o ingreso", "pagos o ingresos")}"}"
    Column(
        Modifier.weight(1f).height(50.dp).padding(2.dp).clip(shape).background(back).then(if (isToday) Modifier.border(1.5.dp, p.accent, shape) else Modifier)
            .selectable(on, role = Role.Button) { onDay(date) }.semantics { contentDescription = says },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text("${date.takeLast(2).toInt()}", Modifier.clearAndSetSemantics {}, color = if (on) onChosen else p.ink, fontWeight = if (isToday) Strong else null, maxLines = 1)
        Row(Modifier.height(7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            items.take(3).forEach { i ->
                val color = when {
                    on && inDots -> p.paper
                    i.status == CalendarStatus.Recorded -> p.border
                    i.status == CalendarStatus.Due && i.date < today() -> p.alert
                    i.flow == CalendarFlow.Receive -> p.income
                    else -> p.spend
                }
                if (inDots) DotMark(Tone(color, if (i.flow == CalendarFlow.Receive) Dot.Ring else Dot.Solid), 6.dp)
                else Box(Modifier.size(6.dp).background(color, CircleShape))
            }
        }
    }
}
