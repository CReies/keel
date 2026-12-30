package io.creies.keel.loans.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.Ring
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.here
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.groupsOf
import io.creies.keel.loans.domain.label
import io.creies.keel.loans.domain.progress
import io.creies.keel.loans.domain.termText
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked

@Composable
fun LoansScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val loans by session.loans.all.collectAsState()
    val asked = rememberAsked { session.loans.refresh() }
    var showsArchived by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditLoan(newId(), isNew = true, now()))
    Header(tr("Préstamos"), onBack = navigator::back) {
        Action(tr("Cuotas"), Modifier.testTag("installments"), Look.Quiet) { navigator.open(Place.Installments) }
        IconAction(Pictures.Plus, tr("Agregar préstamo"), Modifier.testTag("add-loan")) { add() }
    }
    val list = loans ?: return Unseen(asked)
    val groups = remember(list, here) { groupsOf(list) }
    val archived = list.filter { it.archived }
    Page(Modifier.fillMaxSize().testTag("loan-list"), 32.dp) {
        if (groups.isEmpty()) item("none") {
            Empty(tr("Anota lo que debes y lo que te deben. Los abonos no son gastos ni ingresos: solo los intereses."), action = tr("Agregar préstamo"), look = Look.Strong) { add() }
        }
        groups.forEachIndexed { i, g ->
            item(g.title) {
                Column(Modifier.padding(start = Edge, end = Edge, top = if (i == 0) 0.dp else 28.dp, bottom = 12.dp)) {
                    Title(g.title)
                    BigFigure(g.loans.sumOf { it.owed }, g.currency, first = i == 0)
                }
            }
            items(g.loans, { it.id }) { LoanRow(it, Modifier.animateItem()) }
        }
        if (archived.isNotEmpty()) {
            item("archived") { Fold(tr("Ver los archivados ({count})", "count" to archived.size), tr("Ocultar los archivados ({count})", "count" to archived.size), showsArchived) { showsArchived = it } }
            if (showsArchived) items(archived, { it.id }) { l ->
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(onClick = { navigator.open(Place.LoanPage(l.id)) }, icon = { Badge(Pictures.Loan, palette.muted) }, end = { Amount(l.repaid, l.currency) }) {
                    Text(l.name)
                    Muted(l.direction.label)
                }
            }
        }
    }
}

@Composable
internal fun colorOf(l: Loan) = if (l.direction == LoanDirection.Borrowed) palette.spend else palette.income

@Composable
private fun LoanRow(l: Loan, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val late = l.due != null && l.due < today() && l.owed > 0
    val text = listOfNotNull(
        if (l.owed <= 0) tr("Pagado.") else tr("Pagado {amount} de {amount2}.", "amount" to said(l.repaid, l.currency), "amount2" to said(l.total, l.currency)),
        l.due?.takeIf { l.owed > 0 }?.let { if (late) tr("Debía terminar el {date}.", "date" to shortDate(it)) else tr("Termina el {date}.", "date" to shortDate(it)) },
    ).joinToString(" ")
    Column(modifier.testTag("loan")) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            onClick = { navigator.open(Place.LoanPage(l.id)) },
            icon = { Ring(l.progress(), colorOf(l)) { Icon(if (l.owed <= 0) Icons.Check else Pictures.Loan, null, Modifier.size(20.dp), colorOf(l)) } },
            end = { Amount(l.owed, l.currency) },
        ) {
            Text(l.name)
            if (l.installment != null) LoanTerm(l)
            if (late) Problem(text) else Muted(text)
        }
    }
}

@Composable
fun LoanTerm(l: Loan) {
    if (l.owed <= 0) return
    if (l.installment == null) {
        if (l.direction == LoanDirection.Borrowed) Muted(tr("Escribe el valor de la cuota al editar el préstamo y Keel dirá cuántas faltan."))
        return
    }
    Text(termText(l.installmentsLeft, said(l.installment, l.currency)), fontWeight = Strong)
    if (l.installmentsLeft == null) Muted(tr("No alcanza a cubrir los intereses: así la deuda no termina."))
    if (l.installmentGuessed) Muted(tr("Calculado con tus abonos. Al editar el préstamo puedes escribir la cuota exacta."))
}
