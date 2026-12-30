package io.creies.keel.budgets.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.budgets.domain.AHEAD
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.budgets.domain.CurrencyBudget
import io.creies.keel.budgets.domain.perDay
import io.creies.keel.budgets.domain.sortLines
import io.creies.keel.cards.ui.Fact
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked
import kotlin.math.abs

@Composable
fun BudgetsScreen(month: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val months by session.budgets.months.collectAsState()
    val asked = rememberAsked(month) { session.budgets.refresh(month) }
    val b = months[month]
    fun add() = navigator.open(Place.EditBudget(month, null, mainCurrency(), now()))
    Header(tr("Presupuestos"), onBack = navigator::back) {
        if (b != null) IconAction(Pictures.Plus, tr("Agregar presupuesto"), Modifier.testTag("add-budget")) { add() }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val last = monthOffset(today(), AHEAD)
        IconAction(Pictures.Previous, tr("Mes anterior")) { navigator.replace(Place.Budgets(monthOffset(month, -1))) }
        Text(monthName(month).replaceFirstChar(Char::uppercase), Modifier.weight(1f).testTag("budget-month"), fontWeight = Strong, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        IconAction(Pictures.Next, tr("Mes siguiente"), enabled = month < last) { navigator.replace(Place.Budgets(monthOffset(month, 1))) }
    }
    if (b == null) return Unseen(asked)
    if (b.currencies.isEmpty()) return Empty(tr("Pon cuánto quieres gastar al mes en una categoría y mira cuánto te queda."), action = tr("Agregar presupuesto"), look = Look.Strong) { add() }
    Page(Modifier.fillMaxSize().testTag("budget-list"), 32.dp) {
        b.currencies.forEach { c ->
            item("head ${c.currency}") { Head(c, b, Modifier.padding(bottom = 16.dp)) }
            item("lines ${c.currency}") { Lines(c, month) }
        }
    }
}

@Composable
private fun Head(c: CurrencyBudget, month: BudgetMonth, modifier: Modifier) {
    val left = c.limit - c.spent
    val daily = perDay(left, month.daysLeft)
    Column(modifier.padding(horizontal = Edge, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        BigFigure(abs(left), c.currency, first = c == month.currencies.first())
        Text(
            listOfNotNull(
                if (left < 0) tr("Es lo que te pasaste.") else tr("Es lo que te queda."),
                tr("Has gastado {amount} de {limit}.", "amount" to said(c.spent, c.currency), "limit" to said(c.limit, c.currency)),
                if (daily > 0) tr("Son {amount} al día hasta fin de mes.", "amount" to said(daily, c.currency)) else null,
            ).joinToString(" "),
        )
        Used(c.spent, c.limit, palette.chart(), 14.dp)
    }
}

/** In red once it is over. */
@Composable
private fun Used(spent: Long, limit: Long, color: Color, height: Dp, modifier: Modifier = Modifier) =
    Gauge(if (limit > 0) (spent.toDouble() / limit).toFloat() else 0f, if (spent > limit) palette.alert else color, modifier, height)

@Composable
private fun Lines(c: CurrencyBudget, month: String) {
    val navigator = LocalNavigator.current
    val categories by LocalSession.current.categories.all.collectAsState()
    val marks = remember(categories) { marksOf(categories.orEmpty()) }
    val rows = remember(c, categories) { sortLines(c.lines, categories.orEmpty()) }
    Column {
        rows.forEach { (l, name) ->
            val mark = marks[l.categoryId]
            val over = l.spent > l.limit
            val open = Modifier.clickable(onClickLabel = tr("Editar"), role = Role.Button) { navigator.open(Place.EditBudget(month, l.categoryId, c.currency, now())) }
            val inner = if (l.inside) 24.dp else 0.dp
            val around = if (finish.cards == Cards.Plain) open.padding(start = Edge + inner, end = Edge)
            else Modifier.padding(start = Edge + inner, end = Edge, bottom = 10.dp).card(mark?.soft ?: 0).then(open).padding(horizontal = 16.dp)
            Column(around.testTag("budget")) {
                if (finish.cards == Cards.Plain) Rule()
                Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    MarkBadge(mark)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(name, Modifier.weight(1f))
                            Amount(l.spent, c.currency)
                        }
                        Used(l.spent, l.limit, mark?.hue?.takeIf { finish.chart.kind != ChartKind.Dots }?.let(palette.hues::get) ?: palette.chart(), 8.dp)
                        val (left, limit) = said(abs(l.limit - l.spent), c.currency) to said(l.limit, c.currency)
                        val text = if (over) tr("Te pasaste por {amount} de {limit}", "amount" to left, "limit" to limit) else tr("Quedan {count} de {amount}", "count" to left, "amount" to limit)
                        if (over) Problem(text) else Muted(text)
                    }
                }
            }
        }
        if (c.outside != 0L) Fact(tr("Gastado en lo que no tiene presupuesto"), c.currency, c.outside)
    }
}
