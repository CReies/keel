package io.creies.keel.goals.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.CardAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.titleColor
import io.creies.keel.core.design.effects.turningOn
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.OnCard
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.edgeOf
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.percentOf
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.GoalList
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.panel.ui.ReadRow
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.rememberAsked
import kotlin.math.abs

/** What there is to say of a section in one look. */
private class Figure(val cents: Long, val currency: Currency, val caption: String, val fraction: Float? = null, val isOver: Boolean = false)

private fun portion(part: Long, whole: Long) = if (whole > 0) (part.toDouble() / whole).toFloat() else 0f

private fun figureOf(list: GoalList?): Figure? {
    val total = list?.totals?.firstOrNull { it.assigned > 0 } ?: return null
    val own = list.goals.filter { it.currency == total.currency }
    return Figure(total.assigned, total.currency, tr("Ahorrado"), portion(own.sumOf { minOf(it.saved, it.target) }, own.sumOf { it.target }))
}

private fun figureOf(month: BudgetMonth?): Figure? {
    val c = month?.currencies?.firstOrNull() ?: return null
    val left = c.limit - c.spent
    return Figure(abs(left), c.currency, if (left < 0) tr("Te pasaste este mes") else tr("Te queda este mes"), portion(c.spent, c.limit), isOver = left < 0)
}

private fun figureOf(loans: List<Loan>?): Figure? {
    val open = loans.orEmpty().filter { !it.archived && it.owed > 0 }
    // What is owed weighs more than what is to be received.
    val first = open.firstOrNull { it.direction == LoanDirection.Borrowed } ?: open.firstOrNull() ?: return null
    val own = open.filter { it.direction == first.direction && it.currency == first.currency }
    return Figure(own.sumOf { it.owed }, first.currency, if (first.direction == LoanDirection.Borrowed) tr("Debes") else tr("Te deben"), portion(own.sumOf { it.repaid }, own.sumOf { it.total }))
}

private fun figureOf(p: Portfolio?): Figure? {
    val t = p?.totals?.firstOrNull() ?: return null
    return Figure(t.value, t.currency, if (t.gain == 0L) tr("Valen hoy") else percentOf(abs(t.gain), t.value - t.gain).let { if (t.gain > 0) tr("Has ganado {amount}", "amount" to it) else tr("Has perdido {amount}", "amount" to it) }.trimEnd())
}

/** On the first screen: the way into what is planned, with how it is going. */
@Composable
fun PlansBlock(modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val goals by session.goals.all.collectAsState()
    val months by session.budgets.months.collectAsState()
    val loans by session.loans.all.collectAsState()
    val portfolio by session.investments.portfolio.collectAsState()
    val p = palette
    Column(modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        Title(tr("Mis planes"), Modifier.padding(bottom = 2.dp))
        Side {
            Tile(tr("Objetivos"), Pictures.Savings, p.income, figureOf(goals), tr("Ahorra para algo"), 1, 2, Modifier.weight(1f).testTag("goals")) { navigator.open(Place.Goals) }
            Tile(tr("Presupuestos"), Pictures.Pie, p.accent, figureOf(months[monthOffset(today(), 0)]), tr("Cuánto gastar al mes"), 0, 0, Modifier.weight(1f).testTag("budgets")) { navigator.open(Place.Budgets()) }
        }
        Side {
            Tile(tr("Inversiones"), Pictures.Growth, p.inflow, figureOf(portfolio), tr("CDT, fondos y acciones"), 3, 3, Modifier.weight(1f).testTag("investments")) { navigator.open(Place.Investments) }
            Tile(tr("Préstamos"), Pictures.Loan, p.spend, figureOf(loans), tr("Lo que debes y te deben"), 4, 1, Modifier.weight(1f).testTag("loans")) { navigator.open(Place.Loans) }
        }
        CardAction(tr("Ver cuotas"), Pictures.Card, 2, Modifier.testTag("installments"), note = tr("De tus tarjetas y préstamos")) { navigator.open(Place.Installments) }
    }
}

/** Both as tall as the tallest. */
@Composable
private fun Side(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun Tile(name: String, icon: ImageVector, own: Color, figure: Figure?, invitation: String, soft: Int, tube: Int, modifier: Modifier, onClick: () -> Unit) {
    val p = palette
    val lit = finish.cards == Cards.Lit
    val place = if (lit) tube else soft
    val color = if (lit) edgeOf(tube) else own
    Column(
        modifier.fillMaxHeight().turningOn().card(place).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        OnCard(place) {
            Badge(icon, color)
            Text(name, Modifier.padding(top = 4.dp), titleColor, fontWeight = Strong)
            if (figure == null) Muted(invitation)
            else {
                Amount(rolling(figure.cents), figure.currency, color = if (figure.isOver) p.alert else p.ink)
                Muted(figure.caption)
                figure.fraction?.let { Gauge(it, if (figure.isOver) p.alert else color, Modifier.padding(top = 4.dp)) }
            }
        }
    }
}

/** In the panel: what is left of the month to spend, and the way to the goals. */
@Composable
fun PlansLines(month: String, modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val months by session.budgets.months.collectAsState()
    val goals by session.goals.all.collectAsState()
    rememberAsked(month) { session.budgets.refresh(month) }
    val list = months[month]?.currencies.orEmpty()
    Column(modifier) {
        list.forEach { c ->
            val left = c.limit - c.spent
            Sheet(Modifier.padding(bottom = 12.dp).testTag("budget-card"), onClick = { navigator.open(Place.Budgets(month)) }) {
                Muted(tr("Presupuesto de {name}", "name" to monthName(month)))
                Text(if (left < 0) tr("Te pasaste por {amount}", "amount" to said(abs(left), c.currency)) else tr("Te quedan {amount}", "amount" to said(abs(left), c.currency)), fontWeight = Strong)
                Gauge(portion(c.spent, c.limit), if (left < 0) palette.alert else palette.chart(), height = 8.dp)
            }
        }
        if (list.isEmpty()) Action(tr("Presupuestos"), Modifier.padding(start = 10.dp), Look.Quiet) { navigator.open(Place.Budgets(month)) }
        val saved = goals?.totals.orEmpty().filter { it.assigned > 0 }
        saved.forEach { t -> ReadRow(if (t.currency == mainCurrency()) tr("Ahorrado para objetivos") else tr("Ahorrado para objetivos, aparte"), t.assigned, t.currency) { navigator.open(Place.Goals) } }
        if (saved.isEmpty()) Action(tr("Objetivos de ahorro"), Modifier.padding(start = 10.dp), Look.Quiet) { navigator.open(Place.Goals) }
    }
}
