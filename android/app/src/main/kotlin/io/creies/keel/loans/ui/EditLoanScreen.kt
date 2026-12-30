package io.creies.keel.loans.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import io.creies.keel.accounts.domain.currenciesOf
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.label
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanForm
import io.creies.keel.loans.domain.LoanReading
import io.creies.keel.loans.domain.label
import io.creies.keel.loans.domain.writtenInstallment
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.FormState
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun EditLoanScreen(place: Place.EditLoan) {
    val navigator = LocalNavigator.current
    if (!place.isNew) loanOf(place.id, tr("Editar préstamo")) ?: return
    val model = screenModel { draft -> EditLoanViewModel(place, loans.all, accounts, tools, draft, loans::add, loans::change) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { if (!place.isNew) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.LoanPage(place.id)) }
    val form = state.form
    val read = state.read
    FormPage(
        if (place.isNew) tr("Agregar préstamo") else tr("Editar préstamo"), tr("Guardar préstamo"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        if (place.isNew) Segment(LoanDirection.entries.reversed().map { it to it.label }, form.direction, { v -> model.edit { copy(direction = v, money = money.copy(movement = null)) } })
        TextEntry(
            if (!place.isNew) tr("Nombre") else if (read.isBorrowed) tr("A quién") else tr("Quién"), form.name, { v -> model.edit { copy(name = v) } }, "name",
            error = state.said(read.nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words),
        )
        if (place.isNew) NewLoanFields(state, model)
        val l = read.loan
        AmountEntry(
            tr("Cuota de cada mes (opcional)"), form.installment ?: l?.writtenInstallment().orEmpty(), { v -> model.edit { copy(installment = v) } }, "installment", error = state.said(read.installmentError),
            help = if (l != null && l.installmentGuessed && l.installment != null) tr("Según tus abonos es de {amount}.", "amount" to said(l.installment, l.currency))
            else tr("Con ella Keel dice cuántas cuotas faltan."),
            currency = l?.currency ?: form.currency,
        )
        TextEntry(
            tr("Tasa E.A. %"), form.annual, { v -> model.edit { copy(annual = v) } }, "rate", help = tr("Vacía si no cobra intereses."), error = state.said(read.rateError),
            placeholder = localDecimals("9.5"), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        DateEntry(tr("Se termina de pagar"), form.due, { v -> model.edit { copy(due = v) } }, "due", help = tr("Déjalo sin elegir si no tiene fecha."), onClear = { model.edit { copy(due = null) } })
    }
}

/** What cannot be changed later. */
@Composable
private fun NewLoanFields(state: FormState<LoanForm, LoanReading>, model: EditLoanViewModel) {
    val accounts by model.accounts.collectAsState()
    val form = state.form
    val read = state.read
    val currencies = currenciesOf(accounts.orEmpty())
    if (currencies.size > 1) Pick(tr("Moneda"), currencies.map { Option(it, it.label) }, form.currency, { v -> model.edit { copy(currency = v, money = money.copy(movement = null)) } }, "currency")
    MoneyFields(
        read.money, { v -> model.edit { copy(money = v) } }, if (read.isBorrowed) tr("El dinero llegó a") else tr("El dinero salió de"), form.currency,
        if (read.isBorrowed) TransactionKind.Income else TransactionKind.Expense, state.said(read.moneyError), form.isRepeated, none = tr("Es de antes: anotar solo lo que falta"),
    )
    if (read.money.isExisting) return
    AmountEntry(if (read.isBefore) tr("Falta por pagar") else tr("Monto"), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, error = state.said(read.amountError), currency = form.currency)
    DateEntry(if (read.isBefore) tr("A la fecha") else tr("Fecha"), form.date, { v -> model.edit { copy(date = v) } }, "date", last = today())
}
