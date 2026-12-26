package io.creies.keel.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.accounts.pageOf
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Goal
import io.creies.keel.api.GoalKind
import io.creies.keel.api.GoalTotal
import io.creies.keel.api.Milestone
import io.creies.keel.api.Share
import io.creies.keel.cards.Fact
import io.creies.keel.now
import io.creies.keel.schedules.rememberDoing
import io.creies.keel.shared.Action
import io.creies.keel.shared.Amount
import io.creies.keel.shared.Badge
import io.creies.keel.shared.BigFigure
import io.creies.keel.shared.ChartKind
import io.creies.keel.shared.DeleteAction
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Empty
import io.creies.keel.shared.Entry
import io.creies.keel.shared.Fold
import io.creies.keel.shared.Gauge
import io.creies.keel.shared.Header
import io.creies.keel.shared.IconAction
import io.creies.keel.shared.Icons
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Page
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Portions
import io.creies.keel.shared.Problem
import io.creies.keel.shared.Ring
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Strong
import io.creies.keel.shared.Title
import io.creies.keel.shared.Tone
import io.creies.keel.shared.Unseen
import io.creies.keel.shared.finish
import io.creies.keel.shared.formatDecimal
import io.creies.keel.shared.iconOf
import io.creies.keel.shared.monthName
import io.creies.keel.shared.newId
import io.creies.keel.shared.palette
import io.creies.keel.shared.rememberAsked
import io.creies.keel.shared.said
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.toneOf
import io.creies.keel.transactions.Buttons

/** The color of each open goal, always the same while the list does not change. */
@Composable
fun colorOf(g: Goal, goals: List<Goal>): Color {
    val p = palette
    // Where there is a single accent, it is not for this: a gauge in red would be an alert.
    if (finish.chart.kind == ChartKind.Dots) return p.chart()
    return if (g.isDone) p.income else p.hues[goals.indexOfFirst { it.id == g.id }.coerceAtLeast(0) % p.hues.size]
}

@Composable
private fun toneOf(g: Goal, goals: List<Goal>) = if (g.isDone) Tone(palette.income) else palette.toneOf(goals.indexOfFirst { it.id == g.id }.coerceAtLeast(0))

private fun pictureOf(g: Goal): ImageVector = if (g.kind == GoalKind.Emergency) Pictures.Shield else Pictures.Savings

/** How far along it is, around its drawing. */
@Composable
fun GoalRing(g: Goal, color: Color, modifier: Modifier = Modifier, size: Dp = 46.dp) =
    Ring(g.progress(), color, modifier, size) { Icon(if (g.isDone) Icons.Check else pictureOf(g), null, Modifier.size(size * 0.42f), color) }

@Composable
fun GoalsScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val list by keel.plans.goals.collectAsState()
    val asked = rememberAsked { keel.plans.refreshGoals() }
    var showsClosed by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditGoal(newId(), isNew = true, now()))
    Header("Objetivos", onBack = navigator::back) { IconAction(Pictures.Plus, "Agregar objetivo", Modifier.testTag("add-goal")) { add() } }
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
            Title("Sin objetivo", Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp))
            accounts.forEach { Fact(it.name, it.currency, it.free) }
        }
        if (closed.isNotEmpty()) {
            item("closed") { Fold("los terminados", closed.size, showsClosed) { showsClosed = it } }
            if (showsClosed) items(closed, { it.id }) { ClosedRow(it, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun NoGoals(onAdd: () -> Unit) = Empty(
    "Di para qué ahorras y qué parte de tus cuentas es para eso. El dinero no se mueve: Keel solo cuida que no lo cuentes dos veces.",
    action = "Agregar objetivo", look = Look.Strong, onClick = onAdd,
)

/** What is saved for something, and what is still for nothing in particular. */
@Composable
private fun Assigned(t: GoalTotal, own: List<Goal>, goals: List<Goal>, first: Boolean, modifier: Modifier) {
    val parts = own.filter { it.saved > 0 }.map { it.saved to toneOf(it, goals) }
    val whole = parts.sumOf { it.first } + maxOf(0, t.free)
    Column(modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
        BigFigure(t.assigned, t.currency, first = first)
        Text("Ahorrado para tus objetivos. Tienes ${said(t.free, t.currency)} sin objetivo.")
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
            Muted("Terminó el ${shortDate(closing.date)}")
        }
    }
}

/** What is left, by when and what does not add up. */
@Composable
fun GoalStatus(g: Goal) {
    g.covers?.let(::lastsText)?.let { Text("Te alcanza para $it de gastos.", fontWeight = Strong) }
    nextStage(g)?.let { next ->
        Text("Próxima etapa, ${stageName(next, g.currency, LocalHidden.current)}: faltan ${said(next.amount - g.saved, g.currency)}.")
    }
    Muted(
        listOfNotNull(
            if (g.isDone) "Completo: la meta es ${said(g.target, g.currency)}." else "Faltan ${said(g.missing, g.currency)} de ${said(g.target, g.currency)}.",
            if (!g.isDone && g.deadline != null && g.monthly != null) "Ahorra ${said(g.monthly, g.currency)} al mes para llegar en ${monthName(g.deadline)}." else null,
        ).joinToString(" "),
    )
    if (g.short > 0) Problem("Sus cuentas ya no tienen ${said(g.short, g.currency)} de lo que le asignaste.")
}

@Composable
private fun GoalGauge(g: Goal, color: Color) {
    val mark = palette.ink
    val edge = palette.sheet
    Gauge(g.progress(), color, Modifier.drawWithContent {
        drawContent()
        if (g.target > 0) g.milestones.forEach { stage ->
            val x = (size.width * stage.amount.toDouble() / g.target).toFloat()
            drawLine(edge, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
            drawLine(mark, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }, height = 14.dp)
}

@Composable
private fun Stages(g: Goal) {
    Title("Etapas", Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp))
    val last = Milestone(months = g.months, amount = g.target, reached = g.isDone)
    (g.milestones + last).forEach { stage ->
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { if (stage.months != null || stage === last) Amount(stage.amount, g.currency) }) {
            when {
                stage.months != null -> Text(stageName(stage, g.currency))
                stage === last -> Text("Meta")
                else -> Amount(stage.amount, g.currency)
            }
            if (stage.reached) Text("Lista", color = palette.income) else Muted("Faltan ${said(stage.amount - g.saved, g.currency)}")
        }
    }
}

@Composable
fun GoalScreen(id: String) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val list by keel.plans.goals.collectAsState()
    val accounts by keel.accounts.collectAsState(null)
    val asked = rememberAsked { keel.plans.refreshGoals() }
    val g = list?.run { goals + closed }?.find { it.id == id }
    Header(g?.name.orEmpty(), onBack = navigator::back) {
        if (g != null && g.closing == null) Action("Editar", Modifier.testTag("edit-goal"), Look.Quiet) { navigator.open(Place.EditGoal(g.id, isNew = false, now())) }
    }
    val all = list ?: return Unseen(asked)
    if (g == null) return Empty("Ese objetivo no existe.")
    val color = colorOf(g, all.goals)
    Page(Modifier.fillMaxSize().testTag("goal-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                val closing = g.closing
                BigFigure(closing?.amount ?: g.saved, g.currency)
                if (closing != null) {
                    Text("Es lo que tenías ahorrado al terminar, el ${shortDate(closing.date)}.${closing.spent?.let { " La compra costó ${said(it, g.currency)}." }.orEmpty()}")
                } else {
                    GoalGauge(g, color)
                    GoalStatus(g)
                }
            }
        }
        if (g.closing == null && g.milestones.isNotEmpty()) item("stages") { Stages(g) }
        if (g.closing == null) item("places") {
            Title("Dónde está", Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp))
            if (g.places.isEmpty()) Muted("Todavía no has dicho qué dinero es para este objetivo.", Modifier.padding(horizontal = Edge))
            g.places.forEach { place ->
                val account = accounts?.find { it.id == place.accountId }
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    onClick = account?.let { { navigator.open(pageOf(it)) } },
                    icon = { Badge(iconOf(account?.kind ?: AccountKind.Bank), palette.accent) },
                    end = { Amount(place.covered, g.currency) },
                ) {
                    Text(account?.name.orEmpty())
                    (place.share as? Share.Part)?.let { Muted("El ${formatDecimal(it.percent)}\u00a0%") }
                    if (place.covered < place.wanted) Problem("Le asignaste ${said(place.wanted, g.currency)}")
                }
            }
        }
        item("actions") { GoalActions(g, canShare = all.accounts.any { it.currency == g.currency }) }
    }
}

@Composable
private fun GoalActions(g: Goal, canShare: Boolean) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    val enabled = !doing.busy && connection.online
    Column(Modifier.padding(horizontal = Edge, vertical = 12.dp)) {
        Buttons {
            if (g.closing != null) {
                Action("Volver a abrir", Modifier.testTag("reopen-goal"), enabled = enabled) {
                    doing.run {
                        keel.plans.saw(keel.client.reopenGoal(g.id))
                        keel.notify("Objetivo abierto de nuevo")
                    }
                }
            } else {
                val isNew = g.places.isEmpty()
                Action(if (isNew) "Asignar dinero" else "Cambiar el reparto", Modifier.testTag("share-goal"), if (isNew) Look.Strong else Look.Plain, canShare) { navigator.open(Place.ShareGoal(g.id, now())) }
                Action("Terminar", Modifier.testTag("close-goal")) { navigator.open(Place.CloseGoal(g.id, now())) }
            }
            DeleteAction(g.name, enabled) {
                doing.run(then = { navigator.leave(Place.GoalPage(g.id)) }) {
                    keel.client.deleteGoal(g)
                    keel.plans.forget(g)
                    keel.notify("${g.name} eliminado")
                }
            }
        }
        if (!connection.online) Muted("Para cambiarlo necesitas conexión con Keel.")
    }
}
