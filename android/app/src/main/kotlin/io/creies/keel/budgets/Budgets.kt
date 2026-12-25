package io.creies.keel.budgets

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.currenciesOf
import io.creies.keel.api.BudgetInput
import io.creies.keel.api.BudgetMonth
import io.creies.keel.api.CurrencyBudget
import io.creies.keel.cards.Fact
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pick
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
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.categoryOptions
import kotlin.math.abs

@Composable
fun BudgetsScreen(month: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val months by session.plans.budgets.collectAsState()
    val asked = rememberAsked(month) { session.plans.refreshBudgets(month) }
    val b = months[month]
    fun add() = navigator.open(Place.EditBudget(month, null, Currency.COP, now()))
    Header("Presupuestos", onBack = navigator::back) {
        if (b != null) IconAction(Pictures.Plus, "Agregar presupuesto", Modifier.testTag("add-budget")) { add() }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val last = monthOffset(today(), AHEAD)
        IconAction(Pictures.Previous, "Mes anterior") { navigator.replace(Place.Budgets(monthOffset(month, -1))) }
        Text(monthName(month).replaceFirstChar(Char::uppercase), Modifier.weight(1f).testTag("budget-month"), fontWeight = Strong, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        IconAction(Pictures.Next, "Mes siguiente", enabled = month < last) { navigator.replace(Place.Budgets(monthOffset(month, 1))) }
    }
    if (b == null) return Unseen(asked)
    if (b.currencies.isEmpty()) return Empty("Pon cuánto quieres gastar al mes en una categoría y mira cuánto te queda.", action = "Agregar presupuesto", look = Look.Strong) { add() }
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
                if (left < 0) "Es lo que te pasaste." else "Es lo que te queda.",
                "Has gastado ${said(c.spent, c.currency)} de ${said(c.limit, c.currency)}.",
                if (daily > 0) "Son ${said(daily, c.currency)} al día hasta fin de mes." else null,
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
            val open = Modifier.clickable(onClickLabel = "Editar", role = Role.Button) { navigator.open(Place.EditBudget(month, l.categoryId, c.currency, now())) }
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
                        val text = "${if (over) "Te pasaste por" else "Quedan"} ${said(abs(l.limit - l.spent), c.currency)} de ${said(l.limit, c.currency)}"
                        if (over) Problem(text) else Muted(text)
                    }
                }
            }
        }
        if (c.outside != 0L) Fact("Gastado en lo que no tiene presupuesto", c.currency, c.outside)
    }
}

@Composable
fun EditBudgetScreen(place: Place.EditBudget) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val months by session.plans.budgets.collectAsState()
    val categories by session.categories.all.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val b = months[place.month]
    val line = remember { b?.currencies?.find { it.currency == place.currency }?.lines?.find { it.categoryId == place.category } }
    var category by rememberSaveable { mutableStateOf(place.category) }
    var currency by rememberSaveable { mutableStateOf(place.currency) }
    var amount by rememberSaveable { mutableStateOf(line?.let { toInput(it.limit) }.orEmpty()) }
    val value = parseAmount(amount)?.takeIf { it > 0 }
    val name = categories?.find { it.id == category }?.name.orEmpty()
    val average = category?.let { averageOf(it, currency, b?.averages.orEmpty(), categories.orEmpty()) } ?: 0
    val isReady = value != null && category != null
    suspend fun send(limit: Long?) {
        val month = session.client.budgets.budget(BudgetInput(category!!, currency, place.month, limit))
        session.plans.saw(place.month, month)
        session.notices.say(if (limit == null) "Presupuesto quitado" else "Presupuesto guardado")
    }
    FormPage(
        if (line == null) "Agregar presupuesto" else "Presupuesto de $name", "Guardar presupuesto", navigator::back,
        { saving.save(isReady, { navigator.leave(place) }) { send(value) } },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        if (line == null) {
            val spending = inOrder(categories.orEmpty().filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick("Categoría", listOf(Option<String?>(null, "Elige…")) + categoryOptions(spending), category, { category = it }, "category", error = saving.said("Elige una categoría.".takeIf { category == null }))
            val currencies = currenciesOf(accounts.orEmpty())
            if (currencies.size > 1) Pick("Moneda", currencies.map { Option(it, it.label) }, currency, { currency = it }, "currency")
        }
        AmountEntry(
            "Al mes en ${currency.label.lowercase()}", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe cuánto quieres gastar.".takeIf { value == null }),
            help = if (average > 0) "Gastas en promedio ${said(average, currency)} al mes." else null,
        )
        // One tap away from what it really costs.
        if (average > 0 && value == null) Action("Usar el promedio", Modifier.testTag("use-average")) { amount = toInput((average + 50) / 100 * 100) }
        Muted("Vale desde ${monthName(place.month)}. Los meses anteriores no cambian.")
        if (line != null) Action("Quitar desde ${monthName(place.month)}", Modifier.testTag("remove-budget"), Look.Danger, !saving.busy && connection.online) {
            saving.save(isReady = true, { navigator.leave(place) }) { send(null) }
        }
    }
}
