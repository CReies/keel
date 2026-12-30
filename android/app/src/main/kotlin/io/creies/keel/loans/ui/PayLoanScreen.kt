package io.creies.keel.loans.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun PayLoanScreen(place: Place.PayLoan) {
    val navigator = LocalNavigator.current
    val l = loanOf(place.id, tr("Registrar abono")) ?: return
    val model = screenModel { draft -> PayLoanViewModel(l, loans.all, accounts, tools, draft, loans::pay) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    val read = state.read
    val left = read.left
    val borrowed = l.direction == LoanDirection.Borrowed
    FormPage(
        tr("Registrar abono"), tr("Registrar abono"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        if (!read.money.isExisting) AmountEntry(
            if (borrowed) tr("Pagaste en total") else tr("Te pagaron en total"), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, error = state.said(read.amountError),
            currency = l.currency,
        )
        MoneyFields(
            read.money, { v -> model.edit { copy(money = v) } }, if (borrowed) tr("Pagaste desde") else tr("Te pagaron en"), l.currency,
            if (borrowed) TransactionKind.Expense else TransactionKind.Income, state.said(read.moneyError), form.isRepeated,
        )
        if (!read.money.isExisting) DateEntry(tr("Fecha"), form.date, { v -> model.edit { copy(date = v) } }, "date", last = today())
        InterestEntry(l, form.interest, { v -> model.edit { copy(interest = v) } }, l.suggestedInterest)
        if (left != null && left >= 0) Muted(tr("Después faltarán {amount}.", "amount" to said(left, l.currency)), Modifier.testTag("left"))
    }
}

@Composable
private fun InterestEntry(l: Loan, value: String, onChange: (String) -> Unit, suggested: Long?) {
    AmountEntry(
        tr("De eso, intereses"), value, onChange, "interest-amount", error = tr("Ese monto no se puede leer.").takeIf { value.isNotEmpty() && parseAmount(value) == null },
        help = if (l.direction == LoanDirection.Borrowed) tr("Solo esta parte cuenta como gasto. El resto baja la deuda.") else tr("Solo esta parte cuenta como ingreso. El resto baja lo que te deben."),
        currency = l.currency,
    )
    if (suggested != null && suggested > 0 && value.isEmpty()) Action(tr("Usar {amount}, según la tasa", "amount" to said(suggested, l.currency))) { onChange(toInput(suggested)) }
}

@Composable
fun LoanInterestScreen(place: Place.LoanInterest) {
    val navigator = LocalNavigator.current
    val l = loanOf(place.loan, tr("Intereses del abono")) ?: return
    val m = remember { l.movements.find { it.transactionId == place.payment } }
    val model = screenModel { draft -> LoanInterestViewModel(place, m, tools, draft, loans::setInterest) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    FormPage(
        tr("Intereses del abono"), tr("Guardar intereses"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isOffline = !state.isOnline,
    ) {
        if (m != null) Muted(tr("El abono fue de {amount}.", "amount" to said(m.amount, l.currency)))
        InterestEntry(l, state.form.text, { v -> model.edit { copy(text = v) } }, suggested = null)
    }
}
