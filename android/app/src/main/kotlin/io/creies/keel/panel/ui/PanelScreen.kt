package io.creies.keel.panel.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.goals.ui.PlansLines
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.panel.domain.CurrencySummary
import io.creies.keel.panel.domain.CurrencyTrend
import io.creies.keel.panel.domain.Part
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Summary
import io.creies.keel.panel.domain.breakdown
import io.creies.keel.panel.domain.percentText
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionKind
import kotlin.math.abs

private class Asked(val shown: Shown?, val error: ApiError?, val retry: () -> Unit)

@Composable
private fun rememberFigures(period: Period, model: PanelViewModel = screenModel { PanelViewModel(period, board, ::forgetIfClosed) }): Asked {
    val session = LocalSession.current
    val state by model.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    val connection by session.connection.state.collectAsState()
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(period) { model.follow(period) }
    LaunchedEffect(period, changes, connection.online, tries) {
        if (connection.online) model.refresh(period)
    }
    return Asked(state.shown, state.error) { tries++ }
}

@Composable
fun PanelScreen(period: Period) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val model = screenModel { PanelViewModel(period, board, ::forgetIfClosed) }
    val figures = rememberFigures(period, model)
    val changes by session.sync.changes.collectAsState()
    val connection by session.connection.state.collectAsState()
    val trends by model.trends.collectAsState()
    val categories by session.categories.all.collectAsState()
    val queued by session.outbox.list.collectAsState()
    LaunchedEffect(changes, connection.online) {
        if (connection.online) model.refreshTrends()
    }
    Header(tr("Panel")) {
        Segment(
            listOf(false to tr("Mes"), true to tr("Año")), period.isYear,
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
            shown.summary.currencies.isEmpty() -> item("none") { Empty(tr("Sin ingresos ni gastos en estas fechas ni en las anteriores.")) }
            else -> shown.summary.currencies.forEach { m ->
                val faded = if (shown.isOld) 0.5f else 1f
                item("figures ${m.currency}") { Spending(m, shown, m == shown.summary.currencies.first(), Modifier.alpha(faded)) }
                if (queued.any { !it.discarded }) item("waiting ${m.currency}") { Muted(tr("Lo que está por enviar todavía no suma aquí."), Modifier.padding(horizontal = Edge, vertical = 6.dp)) }
                item("pace ${m.currency}") { Box(Modifier.alpha(faded)) { Pace(m, shown) } }
                item("categories ${m.currency}") {
                    val list = categories.orEmpty()
                    val b = remember(m, list) { breakdown(m.categories, list) }
                    if (b.parts.isNotEmpty() || b.refunds.isNotEmpty()) {
                        Column(Modifier.alpha(faded).padding(top = 28.dp)) {
                            CategoryBreakdown(b, m.currency, list, shown.period, tr("Por categoría")) { part ->
                                navigator.open(if (part.opens) Place.CategoryPage(shown.period, m.currency, part.id!!) else Place.Movements(filterOf(part, shown.summary)))
                            }
                        }
                    }
                }
                item("income ${m.currency}") {
                    Column(Modifier.alpha(faded).padding(top = 20.dp)) {
                        ReadRow(tr("Ingresos"), m.income, m.currency, signed = true) {
                            navigator.open(Place.Movements(Filter(kind = TransactionKind.Income, from = shown.summary.period.from, to = shown.summary.period.to)))
                        }
                    }
                }
            }
        }
        if (!period.isYear && shown != null) item("plans") { PlansLines(period.from, Modifier.padding(top = 20.dp)) }
        if (known.isNotEmpty()) item("months") { Title(tr("Mes a mes"), Modifier.padding(start = Edge, end = Edge, top = 32.dp, bottom = 14.dp)) }
        known.forEachIndexed { i, t -> item("trend ${t.currency}") { if (i == 0) Trend(t) else Folded(t) } }
    }
}

@Composable
private fun Folded(t: CurrencyTrend) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(top = 16.dp).animateContentSize()) {
        Action(if (open) tr("Ocultar en {currency}", "currency" to t.currency.inWords) else tr("Ver en {currency}", "currency" to t.currency.inWords), Modifier.padding(start = 10.dp), Look.Quiet) { open = !open }
        if (open) Trend(t)
    }
}

@Composable
private fun Waiting(figures: Asked, online: Boolean) {
    val why = figures.error
    when {
        !online -> Empty(tr("Sin conexión solo está el mes actual, si ya lo habías visto."))
        why != null -> Empty(why.message.orEmpty(), action = tr("Reintentar"), onClick = figures.retry)
        else -> Loading()
    }
}

private fun filterOf(part: Part, s: Summary) =
    if (part.id == null) Filter(category = Filter.NO_CATEGORY, kind = TransactionKind.Expense, from = s.period.from, to = s.period.to)
    else Filter(category = part.id, direct = part.direct, from = s.period.from, to = s.period.to)

/** The period, with the ones on its sides. */
@Composable
private fun Stepper(period: Period, onChange: (Period) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Pictures.Previous, if (period.isYear) tr("Año anterior") else tr("Mes anterior"), enabled = period.from > "1991") { onChange(period.step(-1)) }
        Text(period.title().capital(), Modifier.weight(1f).testTag("period"), fontWeight = Strong, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        IconAction(Pictures.Next, if (period.isYear) tr("Año siguiente") else tr("Mes siguiente"), enabled = period.to < today()) { onChange(period.step(1)) }
    }
}

@Composable
private fun Spending(m: CurrencySummary, shown: Shown, first: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Muted(tr("Gastos"))
        BigFigure(m.expenses, m.currency, first = first)
        Comparison(m, shown.period, shown.summary)
    }
}

@Composable
internal fun Comparison(m: CurrencySummary, period: Period, s: Summary) {
    if (m.previousExpenses == 0L) return
    val d = m.expenses - m.previousExpenses
    val pair = period.pair(s.previous).let { if (s.period.to < period.to) tr("{period} a esta altura", "period" to it) else it }
    val amount = said(abs(d), m.currency)
    Muted(
        when {
            d == 0L -> tr("Igual que en {period}.", "period" to pair)
            d > 0 -> tr("{amount} más que en {period}.", "amount" to amount, "period" to pair)
            else -> tr("{amount} menos que en {period}.", "amount" to amount, "period" to pair)
        },
    )
}

/** The soft color of what is about spending. */
internal const val SPENDING = 5

/** What was spent inside a main category. It can be followed from month to month. */
@Composable
fun CategoryScreen(place: Place.CategoryPage) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val figures = rememberFigures(place.period)
    val connection by session.connection.state.collectAsState()
    val categories by session.categories.all.collectAsState()
    val list = categories.orEmpty()
    Header(list.find { it.id == place.id }?.name ?: tr("Categoría"), onBack = navigator::back)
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
                if (top != null && top.total > 0) Muted(tr("{value} de tus gastos. Antes, {value2}.", "value" to percentText(top.percent), "value2" to said(top.previous, place.currency)))
            }
        }
        item("all") {
            val s = shown.summary.period
            Action(tr("Ver sus movimientos"), Modifier.padding(horizontal = Edge, vertical = 8.dp)) { navigator.open(Place.Movements(Filter(category = place.id, from = s.from, to = s.to))) }
        }
        item("parts") {
            Column(Modifier.alpha(if (shown.isOld) 0.5f else 1f).padding(top = 12.dp)) {
                CategoryBreakdown(inside, place.currency, list, shown.period, title = null) { navigator.open(Place.Movements(filterOf(it, shown.summary))) }
            }
        }
    }
}

/** On the first screen: how the month is going, in one look. */
