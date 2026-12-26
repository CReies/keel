package io.creies.keel.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.Loan
import io.creies.keel.api.LoanDirection
import io.creies.keel.api.LoanEdit
import io.creies.keel.api.LoanMovement
import io.creies.keel.api.LoanMovementKind
import io.creies.keel.cards.Fact
import io.creies.keel.cards.rateText
import io.creies.keel.now
import io.creies.keel.schedules.rememberDoing
import io.creies.keel.shared.Action
import io.creies.keel.shared.Amount
import io.creies.keel.shared.Badge
import io.creies.keel.shared.BigFigure
import io.creies.keel.shared.DeleteAction
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Empty
import io.creies.keel.shared.Fold
import io.creies.keel.shared.Gauge
import io.creies.keel.shared.Header
import io.creies.keel.shared.IconAction
import io.creies.keel.shared.Icons
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Page
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Problem
import io.creies.keel.shared.Ring
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Strong
import io.creies.keel.shared.Title
import io.creies.keel.shared.Unseen
import io.creies.keel.shared.newId
import io.creies.keel.shared.palette
import io.creies.keel.shared.relativeDay
import io.creies.keel.shared.rememberAsked
import io.creies.keel.shared.said
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.today
import io.creies.keel.transactions.Buttons

@Composable
fun LoansScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val loans by keel.plans.loans.collectAsState()
    val asked = rememberAsked { keel.plans.refreshLoans() }
    var showsArchived by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditLoan(newId(), isNew = true, now()))
    Header("Préstamos", onBack = navigator::back) {
        Action("Cuotas", Modifier.testTag("installments"), Look.Quiet) { navigator.open(Place.Installments) }
        IconAction(Pictures.Plus, "Agregar préstamo", Modifier.testTag("add-loan")) { add() }
    }
    val list = loans ?: return Unseen(asked)
    val groups = remember(list) { groupsOf(list) }
    val archived = list.filter { it.archived }
    Page(Modifier.fillMaxSize().testTag("loan-list"), 32.dp) {
        if (groups.isEmpty()) item("none") {
            Empty("Anota lo que debes y lo que te deben. Los abonos no son gastos ni ingresos: solo los intereses.", action = "Agregar préstamo", look = Look.Strong) { add() }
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
            item("archived") { Fold("los archivados", archived.size, showsArchived) { showsArchived = it } }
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
private fun colorOf(l: Loan) = if (l.direction == LoanDirection.Borrowed) palette.spend else palette.income

@Composable
private fun LoanRow(l: Loan, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val late = l.due != null && l.due < today() && l.owed > 0
    val text = listOfNotNull(
        if (l.owed <= 0) "Pagado." else "Pagado ${said(l.repaid, l.currency)} de ${said(l.total, l.currency)}.",
        l.due?.takeIf { l.owed > 0 }?.let { "${if (late) "Debía terminar" else "Termina"} el ${shortDate(it)}." },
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
        if (l.direction == LoanDirection.Borrowed) Muted("Escribe el valor de la cuota al editar el préstamo y Keel dirá cuántas faltan.")
        return
    }
    Text(termText(l.installmentsLeft, said(l.installment, l.currency)), fontWeight = Strong)
    if (l.installmentsLeft == null) Muted("No alcanza a cubrir los intereses: así la deuda no termina.")
    if (l.installmentGuessed) Muted("Calculado con tus abonos. Al editar el préstamo puedes escribir la cuota exacta.")
}

@Composable
fun LoanScreen(id: String) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val loans by keel.plans.loans.collectAsState()
    val asked = rememberAsked { keel.plans.refreshLoans() }
    val l = loans?.find { it.id == id }
    Header(l?.name.orEmpty(), onBack = navigator::back) {
        if (l != null && !l.archived) Action("Editar", Modifier.testTag("edit-loan"), Look.Quiet) { navigator.open(Place.EditLoan(l.id, isNew = false, now())) }
    }
    if (loans == null) return Unseen(asked)
    if (l == null) return Empty("Ese préstamo no existe.")
    Page(Modifier.fillMaxSize().testTag("loan-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(l.owed, l.currency)
                Gauge(l.progress(), colorOf(l), height = 14.dp)
                Text(
                    listOfNotNull(
                        if (l.owed <= 0) "Está pagado." else if (l.direction == LoanDirection.Borrowed) "Es lo que debes." else "Es lo que te deben.",
                        l.due?.takeIf { l.owed > 0 }?.let { "${if (it < today()) "Debía terminar" else "Termina"} el ${shortDate(it)}, ${relativeDay(it)}." },
                    ).joinToString(" "),
                )
                LoanTerm(l)
            }
        }
        item("actions") { LoanActions(l) }
        item("figures") {
            Column(Modifier.padding(top = 8.dp)) {
                Fact("Pagado", l.currency, l.repaid)
                Fact("Intereses", l.currency, l.interest)
                l.annual?.let { Muted("Tasa del ${rateText(it)}", Modifier.padding(horizontal = Edge, vertical = 8.dp)) }
            }
        }
        item("history") { Title("Movimientos", Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 10.dp)) }
        items(l.movements, { it.transactionId }) { MovementRow(l, it, Modifier.animateItem()) }
    }
}

@Composable
private fun LoanActions(l: Loan) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    val enabled = !doing.busy && connection.online
    fun archive(archived: Boolean) = doing.run {
        keel.plans.saw(keel.client.changeLoan(l.id, LoanEdit(l.version, l.name, l.annual, l.due, archived)))
        keel.notify(if (archived) "Préstamo archivado" else "Préstamo reactivado")
    }
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            when {
                l.archived -> Action("Reactivar", enabled = enabled) { archive(false) }
                l.owed > 0 -> Action("Registrar abono", Modifier.testTag("pay-loan"), Look.Strong) { navigator.open(Place.PayLoan(l.id, now())) }
                l.owed == 0L -> Action("Archivar", Modifier.testTag("archive-loan"), enabled = enabled) { archive(true) }
            }
            if (!l.archived) Action("Cuadrar", look = Look.Quiet) { navigator.open(Place.Reconcile(l.id)) }
            if (l.untouched) DeleteAction(l.name, enabled) {
                doing.run(then = { navigator.leave(Place.LoanPage(l.id)) }) {
                    keel.client.deleteLoan(l)
                    keel.plans.forget(l)
                    keel.notify("${l.name} eliminado")
                }
            }
        }
        if (!connection.online) Muted("Para cambiarlo necesitas conexión con Keel.")
    }
}

@Composable
private fun MovementRow(l: Loan, m: LoanMovement, modifier: Modifier) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val accounts by keel.accounts.collectAsState(null)
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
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
            Muted(listOfNotNull(shortDate(m.date), accounts?.find { it.id == m.accountId }?.name).joinToString(", ") + if (m.interest > 0) ". Intereses: ${said(m.interest, l.currency)}" else "")
        }
        if (m.kind == LoanMovementKind.Payment && !l.archived) Row(Modifier.padding(start = 60.dp, bottom = 6.dp)) {
            Action("Intereses", Modifier.testTag("interest"), Look.Quiet) { navigator.open(Place.LoanInterest(l.id, m.transactionId, now())) }
            Action("Quitar", Modifier.testTag("forget-payment"), Look.Quiet, !doing.busy && connection.online) {
                doing.run {
                    keel.plans.saw(keel.client.forgetPayment(l.id, m.transactionId))
                    keel.notify("Abono quitado")
                }
            }
        }
    }
}
