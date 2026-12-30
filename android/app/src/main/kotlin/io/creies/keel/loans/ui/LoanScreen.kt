package io.creies.keel.loans.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.rateText
import io.creies.keel.cards.ui.Fact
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
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanMovement
import io.creies.keel.loans.domain.LoanMovementKind
import io.creies.keel.loans.domain.label
import io.creies.keel.loans.domain.progress
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

@Composable
fun LoanScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val loans by session.loans.all.collectAsState()
    val asked = rememberAsked { session.loans.refresh() }
    val model = screenModel { LoanViewModel(tools, this.loans::change, this.loans::delete, this.loans::forgetPayment) }
    WhenEnded(model.tasks) { if (it == DELETE) navigator.leave(Place.LoanPage(id)) }
    val l = loans?.find { it.id == id }
    Header(l?.name.orEmpty(), onBack = navigator::back) {
        if (l != null && !l.archived) Action(tr("Editar"), Modifier.testTag("edit-loan"), Look.Quiet) { navigator.open(Place.EditLoan(l.id, isNew = false, now())) }
    }
    if (loans == null) return Unseen(asked)
    if (l == null) return Empty(tr("Ese préstamo no existe."))
    Page(Modifier.fillMaxSize().testTag("loan-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(l.owed, l.currency)
                Gauge(l.progress(), colorOf(l), height = 14.dp)
                Text(
                    listOfNotNull(
                        if (l.owed <= 0) tr("Está pagado.") else if (l.direction == LoanDirection.Borrowed) tr("Es lo que debes.") else tr("Es lo que te deben."),
                        l.due?.takeIf { l.owed > 0 }?.let { if (it < today()) tr("Debía terminar el {date}, {when}.", "date" to shortDate(it), "when" to relativeDay(it)) else tr("Termina el {date}, {when}.", "date" to shortDate(it), "when" to relativeDay(it)) },
                    ).joinToString(" "),
                )
                LoanTerm(l)
            }
        }
        item("actions") { LoanActions(l, model) }
        item("figures") {
            Column(Modifier.padding(top = 8.dp)) {
                Fact(tr("Pagado"), l.currency, l.repaid)
                Fact(tr("Intereses"), l.currency, l.interest)
                l.annual?.let { Muted(tr("Tasa del {value}", "value" to rateText(it)), Modifier.padding(horizontal = Edge, vertical = 8.dp)) }
            }
        }
        item("history") { Title(tr("Movimientos"), Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp)) }
        items(l.movements, { it.transactionId }) { MovementRow(l, it, model, Modifier.animateItem()) }
    }
}

@Composable
private fun LoanActions(l: Loan, model: LoanViewModel) {
    val navigator = LocalNavigator.current
    val state by model.state.collectAsState()
    val enabled = state.can(ARCHIVE, DELETE)
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            when {
                l.archived -> Action(tr("Reactivar"), enabled = enabled) { model.archive(l, false) }
                l.owed > 0 -> Action(tr("Registrar abono"), Modifier.testTag("pay-loan"), Look.Strong) { navigator.open(Place.PayLoan(l.id, now())) }
                l.owed == 0L -> Action(tr("Archivar"), Modifier.testTag("archive-loan"), enabled = enabled) { model.archive(l, true) }
            }
            if (!l.archived) Action(tr("Cuadrar"), look = Look.Quiet) { navigator.open(Place.Reconcile(l.id)) }
            if (l.untouched) DeleteAction(l.name, enabled) { model.delete(l) }
        }
        if (!state.isOnline) Muted(tr("Para cambiarlo necesitas conexión con Keel."))
    }
}

@Composable
private fun MovementRow(l: Loan, m: LoanMovement, model: LoanViewModel, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val accounts by LocalSession.current.accounts.collectAsState(null)
    val state by model.state.collectAsState()
    val color = if (m.kind == LoanMovementKind.Payment) palette.income else palette.muted
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            icon = {
                Badge(
                    when (m.kind) {
                        LoanMovementKind.Disbursement -> Pictures.Loan
                        LoanMovementKind.Payment -> Pictures.Cash
                        LoanMovementKind.Interest -> Pictures.Percent
                        LoanMovementKind.Adjustment -> Pictures.Balance
                    },
                    color,
                )
            },
            end = { Amount(m.amount, l.currency, signed = m.kind == LoanMovementKind.Adjustment) },
        ) {
            Text(m.kind.label)
            Muted(listOfNotNull(shortDate(m.date), accounts?.find { it.id == m.accountId }?.name).joinToString(", ") + if (m.interest > 0) ". " + tr("Intereses: {amount}", "amount" to said(m.interest, l.currency)) else "")
        }
        if (m.kind == LoanMovementKind.Payment && !l.archived) Row(Modifier.padding(start = 60.dp, bottom = 6.dp)) {
            Action(tr("Intereses"), Modifier.testTag("interest"), Look.Quiet) { navigator.open(Place.LoanInterest(l.id, m.transactionId, now())) }
            Action(tr("Quitar"), Modifier.testTag("forget-payment"), Look.Quiet, state.can(m.transactionId)) { model.forget(l, m.transactionId) }
        }
    }
}
