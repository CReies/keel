package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.ui.iconOf
import io.creies.keel.accounts.ui.pageOf
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.Milestone
import io.creies.keel.goals.domain.Share
import io.creies.keel.goals.domain.find
import io.creies.keel.goals.domain.lastsText
import io.creies.keel.goals.domain.nextStage
import io.creies.keel.goals.domain.progress
import io.creies.keel.goals.domain.stageName
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

/** What is left, by when and what does not add up. */
@Composable
fun GoalStatus(g: Goal) {
    g.covers?.let(::lastsText)?.let { Text(tr("Te alcanza para {lasts} de gastos.", "lasts" to it), fontWeight = Strong) }
    nextStage(g)?.let { next ->
        Text(tr("Próxima etapa, {stageName}: faltan {amount}.", "stageName" to stageName(next, g.currency, LocalHidden.current), "amount" to said(next.amount - g.saved, g.currency)))
    }
    Muted(
        listOfNotNull(
            if (g.isDone) tr("Completo: la meta es {amount}.", "amount" to said(g.target, g.currency)) else tr("Faltan {amount} de {amount2}.", "amount" to said(g.missing, g.currency), "amount2" to said(g.target, g.currency)),
            if (!g.isDone && g.deadline != null && g.monthly != null) tr("Ahorra {amount} al mes para llegar en {date}.", "amount" to said(g.monthly, g.currency), "date" to monthName(g.deadline)) else null,
        ).joinToString(" "),
    )
    if (g.short > 0) Problem(tr("Sus cuentas ya no tienen {amount} de lo que le asignaste.", "amount" to said(g.short, g.currency)))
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
    Title(tr("Etapas"), Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp))
    val last = Milestone(months = g.months, amount = g.target, reached = g.isDone)
    (g.milestones + last).forEach { stage ->
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { if (stage.months != null || stage === last) Amount(stage.amount, g.currency) }) {
            when {
                stage.months != null -> Text(stageName(stage, g.currency))
                stage === last -> Text(tr("Meta"))
                else -> Amount(stage.amount, g.currency)
            }
            if (stage.reached) Text(tr("Lista"), color = palette.income) else Muted(tr("Faltan {amount}", "amount" to said(stage.amount - g.saved, g.currency)))
        }
    }
}

@Composable
fun GoalScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val list by session.goals.all.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val asked = rememberAsked { session.goals.refresh() }
    val model = screenModel { GoalViewModel(tools, goals::reopen, goals::delete) }
    WhenEnded(model.tasks) { if (it == DELETE) navigator.leave(Place.GoalPage(id)) }
    val g = list?.find(id)
    Header(g?.name.orEmpty(), onBack = navigator::back) {
        if (g != null && g.closing == null) Action(tr("Editar"), Modifier.testTag("edit-goal"), Look.Quiet) { navigator.open(Place.EditGoal(g.id, isNew = false, now())) }
    }
    val all = list ?: return Unseen(asked)
    if (g == null) return Empty(tr("Ese objetivo no existe."))
    val color = colorOf(g, all.goals)
    Page(Modifier.fillMaxSize().testTag("goal-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                val closing = g.closing
                BigFigure(closing?.amount ?: g.saved, g.currency)
                if (closing != null) {
                    Text(listOfNotNull(
                        tr("Es lo que tenías ahorrado al terminar, el {date}.", "date" to shortDate(closing.date)),
                        closing.spent?.let { tr("La compra costó {amount}.", "amount" to said(it, g.currency)) },
                    ).joinToString(" "))
                } else {
                    GoalGauge(g, color)
                    GoalStatus(g)
                }
            }
        }
        if (g.closing == null && g.milestones.isNotEmpty()) item("stages") { Stages(g) }
        if (g.closing == null) item("places") {
            Title(tr("Dónde está"), Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp))
            if (g.places.isEmpty()) Muted(tr("Todavía no has dicho qué dinero es para este objetivo."), Modifier.padding(horizontal = Edge))
            g.places.forEach { place ->
                val account = accounts?.find { it.id == place.accountId }
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    onClick = account?.let { { navigator.open(pageOf(it)) } },
                    icon = { Badge(iconOf(account?.kind ?: AccountKind.Bank), palette.accent) },
                    end = { Amount(place.covered, g.currency) },
                ) {
                    Text(account?.name.orEmpty())
                    (place.share as? Share.Part)?.let { Muted(tr("El {value}\u00a0%", "value" to formatDecimal(it.percent))) }
                    if (place.covered < place.wanted) Problem(tr("Le asignaste {amount}", "amount" to said(place.wanted, g.currency)))
                }
            }
        }
        item("actions") { GoalActions(g, canShare = all.accounts.any { it.currency == g.currency }, model) }
    }
}

@Composable
private fun GoalActions(g: Goal, canShare: Boolean, model: GoalViewModel) {
    val navigator = LocalNavigator.current
    val state by model.state.collectAsState()
    val enabled = state.can(REOPEN, DELETE)
    Column(Modifier.padding(horizontal = Edge, vertical = 12.dp)) {
        Buttons {
            if (g.closing != null) {
                Action(tr("Volver a abrir"), Modifier.testTag("reopen-goal"), enabled = enabled) { model.reopen(g) }
            } else {
                val isNew = g.places.isEmpty()
                Action(if (isNew) tr("Asignar dinero") else tr("Cambiar el reparto"), Modifier.testTag("share-goal"), if (isNew) Look.Strong else Look.Plain, canShare) { navigator.open(Place.ShareGoal(g.id, now())) }
                Action(tr("Terminar"), Modifier.testTag("close-goal")) { navigator.open(Place.CloseGoal(g.id, now())) }
            }
            DeleteAction(g.name, enabled) { model.delete(g) }
        }
        if (!state.isOnline) Muted(tr("Para cambiarlo necesitas conexión con Keel."))
    }
}
