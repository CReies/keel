package io.creies.keel.panel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Block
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
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.blockColor
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.gleam
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.turningOn
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.cardColor
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.goals.ui.PlansLines
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.panel.domain.CurrencySummary
import io.creies.keel.panel.domain.CurrencyTrend
import io.creies.keel.panel.domain.Part
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Summary
import io.creies.keel.panel.domain.accumulate
import io.creies.keel.panel.domain.breakdown
import io.creies.keel.panel.domain.percentText
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionKind
import kotlin.math.abs

/** The figures of a period. While another one arrives, the last one that was seen. */
private class Shown(val period: Period, val summary: Summary, val isOld: Boolean)

private class Asked(val shown: Shown?, val error: ApiError?, val retry: () -> Unit)

@Composable
private fun rememberFigures(period: Period): Asked {
    val session = LocalSession.current
    val month by session.board.month.collectAsState()
    val others by session.board.others.collectAsState()
    val changes by session.sync.changes.collectAsState()
    val connection by session.connection.state.collectAsState()
    var error by remember(period) { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(period, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        try {
            session.board.refresh(period)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    // What was kept may be of a month that is already over.
    val now = month?.takeIf { it.period.from == period.from && !period.isYear } ?: others[period]
    val last = remember { arrayOfNulls<Shown>(1) }
    if (now != null) last[0] = Shown(period, now, isOld = false)
    val shown = last[0]?.let { if (it.period == period) it else Shown(it.period, it.summary, isOld = true) }
    return Asked(shown, error) { tries++ }
}

@Composable
fun PanelScreen(period: Period) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val figures = rememberFigures(period)
    val changes by session.sync.changes.collectAsState()
    val connection by session.connection.state.collectAsState()
    val trends by session.board.trends.collectAsState()
    val categories by session.categories.all.collectAsState()
    val queued by session.outbox.list.collectAsState()
    LaunchedEffect(changes, connection.online) {
        if (!connection.online) return@LaunchedEffect
        try {
            session.board.refreshTrends()
        } catch (e: ApiError) {
            // The figures above already say it.
            session.forgetIfClosed(e)
        }
    }
    Header("Panel") {
        Segment(
            listOf(false to "Mes", true to "Año"), period.isYear,
            // Coming from a year, the month that is going on or its last one.
            { year -> navigator.replace(Place.Panel(if (year) Period.yearOf(period.from) else Period.monthOf(minOf(period.to, today())))) },
            Modifier.width(150.dp).padding(end = 6.dp),
        )
    }
    val shown = figures.shown
    val known = trends?.filter { it.months.size > 1 }.orEmpty()
    Page(Modifier.fillMaxSize().testTag("panel"), 32.dp) {
        item("period") { Stepper(period) { navigator.replace(Place.Panel(it)) } }
        when {
            shown == null -> item("empty") { Waiting(figures, connection.online) }
            shown.summary.currencies.isEmpty() -> item("none") { Empty("Sin ingresos ni gastos en estas fechas ni en las anteriores.") }
            else -> shown.summary.currencies.forEach { m ->
                val faded = if (shown.isOld) 0.5f else 1f
                item("figures ${m.currency}") { Spending(m, shown, m == shown.summary.currencies.first(), Modifier.alpha(faded)) }
                if (queued.any { !it.discarded }) item("waiting ${m.currency}") { Muted("Lo que está por enviar todavía no suma aquí.", Modifier.padding(horizontal = Edge, vertical = 6.dp)) }
                item("pace ${m.currency}") { Box(Modifier.alpha(faded)) { Pace(m, shown) } }
                item("categories ${m.currency}") {
                    val list = categories.orEmpty()
                    val b = remember(m, list) { breakdown(m.categories, list) }
                    if (b.parts.isNotEmpty() || b.refunds.isNotEmpty()) {
                        Column(Modifier.alpha(faded).padding(top = 28.dp)) {
                            CategoryBreakdown(b, m.currency, list, shown.period, "Por categoría") { part ->
                                navigator.open(if (part.opens) Place.CategoryPage(shown.period, m.currency, part.id!!) else Place.Movements(filterOf(part, shown.summary)))
                            }
                        }
                    }
                }
                item("income ${m.currency}") {
                    Column(Modifier.alpha(faded).padding(top = 20.dp)) {
                        ReadRow("Ingresos", m.income, m.currency, signed = true) {
                            navigator.open(Place.Movements(Filter(kind = TransactionKind.Income, from = shown.summary.period.from, to = shown.summary.period.to)))
                        }
                    }
                }
            }
        }
        if (!period.isYear && shown != null) item("plans") { PlansLines(period.from, Modifier.padding(top = 20.dp)) }
        if (known.isNotEmpty()) item("months") { Title("Mes a mes", Modifier.padding(start = Edge, end = Edge, top = 32.dp, bottom = 14.dp)) }
        known.forEachIndexed { i, t -> item("trend ${t.currency}") { if (i == 0) Trend(t) else Folded(t) } }
    }
}

@Composable
private fun Folded(t: CurrencyTrend) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(top = 16.dp).animateContentSize()) {
        Action("${if (open) "Ocultar" else "Ver"} en ${t.currency.label.lowercase()}", Modifier.padding(start = 10.dp), Look.Quiet) { open = !open }
        if (open) Trend(t)
    }
}

@Composable
private fun Waiting(figures: Asked, online: Boolean) {
    val why = figures.error
    when {
        !online -> Empty("Sin conexión solo está el mes actual, si ya lo habías visto.")
        why != null -> Empty(why.message.orEmpty(), action = "Reintentar", onClick = figures.retry)
        else -> Loading()
    }
}

private fun filterOf(part: Part, s: Summary) =
    if (part.id == null) Filter(category = Filter.NO_CATEGORY, kind = TransactionKind.Expense, from = s.period.from, to = s.period.to)
    else Filter(category = part.id, direct = part.direct, from = s.period.from, to = s.period.to)

/** The period, with the ones on its sides. */
@Composable
private fun Stepper(period: Period, onChange: (Period) -> Unit) {
    val unit = if (period.isYear) "Año" else "Mes"
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Pictures.Previous, "$unit anterior", enabled = period.from > "1991") { onChange(period.step(-1)) }
        Text(period.title().capital(), Modifier.weight(1f).testTag("period"), fontWeight = Strong, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        IconAction(Pictures.Next, "$unit siguiente", enabled = period.to < today()) { onChange(period.step(1)) }
    }
}

@Composable
private fun Spending(m: CurrencySummary, shown: Shown, first: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Muted("Gastos")
        BigFigure(m.expenses, m.currency, first = first)
        Comparison(m, shown.period, shown.summary)
    }
}

@Composable
private fun Comparison(m: CurrencySummary, period: Period, s: Summary) {
    if (m.previousExpenses == 0L) return
    val d = m.expenses - m.previousExpenses
    val so = if (s.period.to < period.to) " a esta altura" else ""
    val pair = period.pair(s.previous)
    Muted(if (d == 0L) "Igual que en $pair$so." else "${said(abs(d), m.currency)} ${if (d > 0) "más" else "menos"} que en $pair$so.")
}

/** The soft color of what is about spending. */
private const val SPENDING = 5

/** How fast the money goes, against the other period. */
@Composable
private fun Pace(m: CurrencySummary, shown: Shown) {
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
        value?.let { "Al ${shortDate(day)} ibas en ${said(it, m.currency)}" },
        earlier?.let { if (value == null) "Al ${shortDate(addDays(s.previous.from, index.toLong()))} ibas en ${said(it, m.currency)}" else "y antes en ${said(it, m.currency)}" },
    ).joinToString(" ") + "."
    fun open(date: String) = navigator.open(Place.Movements(Filter(from = date, to = date)))
    Column(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp)) {
        Block(SPENDING, gap = 12.dp) {
            ChartTitle("Gasto acumulado") {
                Key(shown.period.title().capital(), p.spend)
                if (before.isNotEmpty()) Key(shown.period.pair(s.previous).capital(), p.border)
            }
            Column(Modifier.padding(horizontal = Edge)) {
                Plot(scale, count, index, { chosen = it }, "Día del gasto acumulado", text, shortDate(s.period.from), shortDate(addDays(s.period.from, count - 1L))) { a ->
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
        if (ofDay != null) ReadRow("Ver ese día", ofDay.total, m.currency) { open(day) }
        else Muted("Sin gastos ese día.", Modifier.padding(horizontal = Edge))
        if (m.days.isNotEmpty()) {
            Action(if (table) "Ocultar los días" else "Ver los días", Modifier.padding(start = 10.dp), Look.Quiet) { table = !table }
            AnimatedVisibility(table) {
                Column {
                    var total = 0L
                    m.days.forEach { d ->
                        total += d.total
                        Column(Modifier.padding(horizontal = Edge)) { Rule() }
                        LineRow(onClick = { open(d.date) }, end = { Amount(d.total, m.currency) }) {
                            Text(shortDate(d.date))
                            Muted("Acumulado ${said(total, m.currency)}")
                        }
                    }
                }
            }
        }
    }
}

/** What was spent inside a main category. It can be followed from month to month. */
@Composable
fun CategoryScreen(place: Place.CategoryPage) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val figures = rememberFigures(place.period)
    val connection by session.connection.state.collectAsState()
    val categories by session.categories.all.collectAsState()
    val list = categories.orEmpty()
    Header(list.find { it.id == place.id }?.name ?: "Categoría", onBack = navigator::back)
    val shown = figures.shown
    Page(Modifier.fillMaxSize(), 32.dp) {
        item("period") { Stepper(place.period) { navigator.replace(place.copy(period = it)) } }
        if (shown == null) {
            item("empty") { Waiting(figures, connection.online) }
            return@Page
        }
        val spent = shown.summary.currencies.find { it.currency == place.currency }?.categories.orEmpty()
        val top = breakdown(spent, list).let { it.parts + it.refunds }.find { it.id == place.id }
        val inside = breakdown(spent, list, place.id)
        item("total") {
            Column(Modifier.alpha(if (shown.isOld) 0.5f else 1f).padding(horizontal = Edge, vertical = 8.dp)) {
                BigFigure(top?.total ?: 0, place.currency)
                if (top != null && top.total > 0) Muted("${percentText(top.percent)} de tus gastos. Antes, ${said(top.previous, place.currency)}.")
            }
        }
        item("all") {
            val s = shown.summary.period
            Action("Ver sus movimientos", Modifier.padding(horizontal = Edge, vertical = 8.dp)) { navigator.open(Place.Movements(Filter(category = place.id, from = s.from, to = s.to))) }
        }
        item("parts") {
            Column(Modifier.alpha(if (shown.isOld) 0.5f else 1f).padding(top = 12.dp)) {
                CategoryBreakdown(inside, place.currency, list, shown.period, title = null) { navigator.open(Place.Movements(filterOf(it, shown.summary))) }
            }
        }
    }
}

/** On the first screen: how the month is going, in one look. */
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
            .clickable(onClickLabel = "Ver el panel", role = Role.Button) { navigator.tab(Place.Panel()) }.padding(16.dp).testTag("month"),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1.2f)) {
            Muted("Gastos de ${period.title()}")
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
