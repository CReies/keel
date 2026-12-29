package io.creies.keel.panel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Dot
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Plot
import io.creies.keel.core.design.charts.bar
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
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.titleColor
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.shortMonth
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.panel.domain.CurrencyTrend
import io.creies.keel.panel.domain.MonthTrend
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionKind
import kotlin.math.abs

private const val WORTH = 1

/** Up to twelve months: what came in, what was spent and what everything was worth. */
@Composable
fun Trend(trend: CurrencyTrend) {
    val p = palette
    val navigator = LocalNavigator.current
    val (currency, months) = trend
    // Both charts read the same month.
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val index = months.indexOfFirst { it.from == chosen }.takeIf { it >= 0 } ?: months.lastIndex
    val m = months[index]
    val flows = remember(months) { scaleOf(months.flatMap { listOf(it.income, it.expenses) }) }
    val worth = remember(months) { scaleOf(months.map { it.worth }, fromZero = false) }
    val pick = { i: Int -> chosen = months[i].from }
    val start = shortMonth(months.first().from)
    val end = shortMonth(months.last().from)
    val bars = rememberDrawing("flows", lively = true)
    val line = rememberDrawing("worth")
    var table by rememberSaveable { mutableStateOf(false) }
    val inDots = finish.chart.kind == ChartKind.Dots
    val slot = if (finish.cards == Cards.Soft || finish.cards == Cards.Glass) groove else p.track
    val worthAt = if (finish.cards == Cards.Lit) 2 else WORTH
    val ground = blockColor(worthAt)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (months.any { it.income != 0L || it.expenses != 0L }) {
            Block(0, gap = 14.dp) {
                ChartTitle(tr("Ingresos y gastos")) {
                    Key(tr("Ingresos"), p.income, bar = true, dot = Dot.Ring)
                    Key(tr("Gastos"), p.spend, bar = true)
                    if (inDots) Key(tr("Mes elegido"), p.accent, bar = true)
                }
                Column(Modifier.padding(horizontal = Edge)) {
                    Plot(
                        flows, months.size, index, pick, tr("Mes de ingresos y gastos"),
                        "${monthName(m.from)}: ingresos ${said(m.income, currency)}, gastos ${said(m.expenses, currency)}", start, end, slots = true,
                    ) { a ->
                        drawRect(slot, Offset(a.x(index) - a.slot / 2, a.top), Size(a.slot, a.height), alpha = 0.7f)
                        months.forEachIndexed { i, x ->
                            bar(a, i, x.income, -1, p.income, bars(), Dot.Ring)
                            bar(a, i, x.expenses, 1, if (inDots && i == index) p.accent else p.spend, bars())
                        }
                    }
                }
            }
        }
        Block(worthAt, gap = 14.dp) {
            ChartTitle(tr("Patrimonio al final de cada mes"))
            Column(Modifier.padding(horizontal = Edge)) {
                Plot(worth, months.size, index, pick, tr("Mes del patrimonio"), "${monthName(m.from)}: ${said(m.worth, currency)}", start, end) { a ->
                    line(a, months.map { it.worth }, p.chart(), line())
                    cross(a, index, p.muted)
                    if (line() >= 1f) dot(a, index, m.worth, p.chart(), ground)
                }
            }
        }
        Column {
            Text(monthName(m.from).capital(), Modifier.padding(horizontal = Edge, vertical = 6.dp), fontWeight = Strong)
            fun flow(kind: TransactionKind) = navigator.open(Place.Movements(Filter(kind = kind, from = m.from, to = m.to)))
            ReadRow(tr("Ingresos"), m.income, currency) { flow(TransactionKind.Income) }
            ReadRow(tr("Gastos"), m.expenses, currency) { flow(TransactionKind.Expense) }
            val rest = m.income - m.expenses
            ReadRow(if (rest < 0) tr("Gastaste de más") else tr("Te quedó"), abs(rest), currency)
            ReadRow(tr("Patrimonio"), m.worth, currency)
        }
        Action(if (table) tr("Ocultar los meses") else tr("Ver los meses"), Modifier.padding(start = 10.dp), Look.Quiet) { table = !table }
        AnimatedVisibility(table) { Months(months, currency) { navigator.open(Place.Movements(Filter(from = it.from, to = it.to))) } }
    }
}

@Composable
private fun Months(months: List<MonthTrend>, currency: Currency, onOpen: (MonthTrend) -> Unit) {
    Column {
        Muted(tr("A la derecha, el patrimonio."), Modifier.padding(horizontal = Edge, vertical = 4.dp))
        months.asReversed().forEach { m ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(onClick = { onOpen(m) }, end = { Amount(m.worth, currency) }) {
                Text(monthName(m.from).capital())
                Muted(tr("Entró {value}", "value" to said(m.income, currency)))
                Muted(tr("Salió {value}", "value" to said(m.expenses, currency)))
            }
        }
    }
}

@Composable
fun ReadRow(name: String, cents: Long, currency: Currency, signed: Boolean = false, onClick: (() -> Unit)? = null) {
    Column {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(onClick = onClick, end = { Amount(cents, currency, signed = signed) }) { Text(name, color = if (onClick != null) palette.accent else palette.ink) }
    }
}

@Composable
fun ChartTitle(text: String, keys: @Composable (() -> Unit)? = null) {
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(4.dp)) {
        Text(text, color = titleColor, fontWeight = Strong)
        if (keys != null) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { keys() }
    }
}
