package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.ui.Fact
import io.creies.keel.core.design.charts.Portions
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Entry
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalTotal
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked

@Composable
fun GoalsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val list by session.goals.all.collectAsState()
    val asked = rememberAsked { session.goals.refresh() }
    var showsClosed by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditGoal(newId(), isNew = true, now()))
    Header(tr("Objetivos"), onBack = navigator::back) { IconAction(Pictures.Plus, tr("Agregar objetivo"), Modifier.testTag("add-goal")) { add() } }
    val all = list ?: return Unseen(asked)
    val (goals, closed) = all
    if (goals.isEmpty() && closed.isEmpty()) return NoGoals(::add)
    val used = all.totals.filter { t -> goals.any { it.currency == t.currency } }
    Page(Modifier.fillMaxSize().testTag("goal-list"), 32.dp) {
        if (goals.isEmpty()) item("none") { NoGoals(::add) }
        used.forEach { t ->
            val own = goals.filter { it.currency == t.currency }
            item("total ${t.currency}") { Assigned(t, own, goals, t == used.first(), Modifier.padding(bottom = 12.dp)) }
            itemsIndexed(own, { _, it -> it.id }) { i, it -> GoalRow(it, i, colorOf(it, goals), Modifier.animateItem()) }
        }
        val accounts = all.accounts.filter { a -> used.any { it.currency == a.currency } }
        if (accounts.isNotEmpty()) item("free") {
            Title(tr("Sin objetivo"), Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp))
            accounts.forEach { Fact(it.name, it.currency, it.free) }
        }
        if (closed.isNotEmpty()) {
            item("closed") { Fold(tr("Ver los terminados ({count})", "count" to closed.size), tr("Ocultar los terminados ({count})", "count" to closed.size), showsClosed) { showsClosed = it } }
            if (showsClosed) items(closed, { it.id }) { ClosedRow(it, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun NoGoals(onAdd: () -> Unit) = Empty(
    tr("Di para qué ahorras y qué parte de tus cuentas es para eso. El dinero no se mueve: Keel solo cuida que no lo cuentes dos veces."),
    action = tr("Agregar objetivo"), look = Look.Strong, onClick = onAdd,
)

/** What is saved for something, and what is still for nothing in particular. */
@Composable
private fun Assigned(t: GoalTotal, own: List<Goal>, goals: List<Goal>, first: Boolean, modifier: Modifier) {
    val parts = own.filter { it.saved > 0 }.map { it.saved to toneOf(it, goals) }
    val whole = parts.sumOf { it.first } + maxOf(0, t.free)
    Column(modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
        BigFigure(t.assigned, t.currency, first = first)
        Text(tr("Ahorrado para tus objetivos. Tienes {amount} sin objetivo.", "amount" to said(t.free, t.currency)))
        Portions(parts, whole)
    }
}

@Composable
private fun GoalRow(g: Goal, index: Int, color: Color, modifier: Modifier) {
    val navigator = LocalNavigator.current
    Entry(index, modifier.testTag("goal")) {
        LineRow(onClick = { navigator.open(Place.GoalPage(g.id)) }, icon = { GoalRing(g, color) }, end = { Amount(g.saved, g.currency) }) {
            Text(g.name)
            GoalStatus(g)
        }
    }
}

@Composable
private fun ClosedRow(g: Goal, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val closing = g.closing ?: return
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(onClick = { navigator.open(Place.GoalPage(g.id)) }, icon = { Badge(Icons.Check, palette.muted) }, end = { Amount(closing.amount, g.currency) }) {
            Text(g.name)
            Muted(tr("Terminó el {date}", "date" to shortDate(closing.date)))
        }
    }
}
