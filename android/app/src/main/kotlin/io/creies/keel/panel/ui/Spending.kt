package io.creies.keel.panel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Area
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Plot
import io.creies.keel.core.design.charts.cross
import io.creies.keel.core.design.charts.dot
import io.creies.keel.core.design.charts.line
import io.creies.keel.core.design.charts.scaleOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Block
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.blockColor
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.gleam
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.turningOn
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.cardColor
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.panel.domain.CurrencySummary
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.accumulate
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter

/** How fast the money goes, against the other period. */
@Composable
internal fun Pace(m: CurrencySummary, shown: Shown) {
    val p = palette
    val navigator = LocalNavigator.current
    val s = shown.summary
    val now = remember(m, s) { accumulate(m.days, s.period.from, s.period.to) }
    val before = remember(m, s) { if (m.previousDays.isEmpty()) emptyList() else accumulate(m.previousDays, s.previous.from, s.previous.to) }
    val count = maxOf(now.size, before.size)
    if (count < 2 || (m.days.isEmpty() && m.previousDays.isEmpty())) return
    val key = "${s.period.from} ${shown.period.isYear}"
    val ground = blockColor(SPENDING)
    var chosen by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var table by rememberSaveable(key) { mutableStateOf(false) }
    val index = (chosen ?: now.lastIndex).coerceAtMost(count - 1)
    val scale = remember(now, before) { scaleOf(now + before) }
    val drawn = rememberDrawing(key)
    val day = addDays(s.period.from, index.toLong())
    val value = now.getOrNull(index)
    val earlier = before.getOrNull(index)
    val ofDay = m.days.find { it.date == day }
    val text = listOfNotNull(
        value?.let { tr("Al {date} ibas en {amount}.", "date" to shortDate(day), "amount" to said(it, m.currency)) },
        earlier?.let { if (value == null) tr("Al {date} ibas en {amount}.", "date" to shortDate(addDays(s.previous.from, index.toLong())), "amount" to said(it, m.currency)) else tr("Antes, en {amount}.", "amount" to said(it, m.currency)) },
    ).joinToString(" ")
    fun open(date: String) = navigator.open(Place.Movements(Filter(from = date, to = date)))
    Column(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp)) {
        Block(SPENDING, gap = 12.dp) {
            ChartTitle(tr("Gasto acumulado")) {
                Key(shown.period.title().capital(), p.spend)
                if (before.isNotEmpty()) Key(shown.period.pair(s.previous).capital(), p.border)
            }
            Column(Modifier.padding(horizontal = Edge)) {
                Plot(scale, count, index, { chosen = it }, tr("Día del gasto acumulado"), text, shortDate(s.period.from), shortDate(addDays(s.period.from, count - 1L))) { a ->
                    line(a, before, p.border, drawn(), compared = true)
                    line(a, now, p.spend, drawn(), filled = true)
                    cross(a, index, p.muted)
                    if (drawn() >= 1f) {
                        dot(a, index, earlier, p.border, ground)
                        dot(a, index, value, p.spend, ground)
                    }
                }
            }
            Text(text, Modifier.padding(horizontal = Edge).testTag("pace"))
        }
        if (ofDay != null) ReadRow(tr("Ver ese día"), ofDay.total, m.currency) { open(day) }
        else Muted(tr("Sin gastos ese día."), Modifier.padding(horizontal = Edge))
        if (m.days.isNotEmpty()) {
            Action(if (table) tr("Ocultar los días") else tr("Ver los días"), Modifier.padding(start = 10.dp), Look.Quiet) { table = !table }
            AnimatedVisibility(table) {
                Column {
                    var total = 0L
                    m.days.forEach { d ->
                        total += d.total
                        Column(Modifier.padding(horizontal = Edge)) { Rule() }
                        LineRow(onClick = { open(d.date) }, end = { Amount(d.total, m.currency) }) {
                            Text(shortDate(d.date))
                            Muted(tr("Acumulado {value}", "value" to said(total, m.currency)))
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun MonthCard(modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val p = palette
    val kept by session.board.month.collectAsState()
    val period = Period.monthOf()
    val s = kept?.takeIf { it.period.from == period.from } ?: return
    val m = s.currencies.firstOrNull() ?: return
    val now = remember(m, s) { accumulate(m.days, s.period.from, s.period.to) }
    val before = remember(m, s) { if (m.previousDays.isEmpty()) emptyList() else accumulate(m.previousDays, s.previous.from, s.previous.to) }
    // As wide as the whole month: what is left of it is seen as empty.
    val count = daysBetween(period.from, period.to) + 1
    val scale = remember(now, before) { scaleOf(now + before) }
    val drawn = rememberDrawing("card ${period.from}")
    val chart = finish.chart
    val light = chartLight
    val ground = cardColor(SPENDING)
    Row(
        modifier.padding(horizontal = Edge).fillMaxWidth().turningOn().card(SPENDING).gleam()
            .clickable(onClickLabel = tr("Ver el panel"), role = Role.Button) { navigator.tab(Place.Panel()) }.padding(16.dp).testTag("month"),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1.2f)) {
            Muted(tr("Gastos de {value}", "value" to period.title()))
            Amount(rolling(m.expenses), m.currency, style = MaterialTheme.typography.headlineSmall)
            Comparison(m, period, s)
        }
        Canvas(Modifier.weight(1f).height(56.dp)) {
            val a = Area(4.dp.toPx(), 4.dp.toPx(), size.width - 8.dp.toPx(), size.height - 8.dp.toPx(), scale, count, slots = false, chart, light)
            line(a, before, p.border, drawn(), compared = true)
            line(a, now, p.spend, drawn(), filled = true)
            if (drawn() >= 1f) dot(a, now.lastIndex, now.last(), p.spend, ground)
        }
    }
}
