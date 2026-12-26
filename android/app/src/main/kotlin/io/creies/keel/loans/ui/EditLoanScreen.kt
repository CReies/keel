package io.creies.keel.loans.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.LoanForm
import io.creies.keel.loans.domain.MoneyReading
import io.creies.keel.loans.domain.NewLoan
import io.creies.keel.loans.domain.Source
import io.creies.keel.loans.domain.label
import io.creies.keel.loans.domain.readInstallment
import io.creies.keel.loans.domain.writtenInstallment
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.parseRate

@Composable
fun EditLoanScreen(place: Place.EditLoan) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val l = if (place.isNew) null else loanOf(place.id, "Editar préstamo") ?: return
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    var repeated by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = jsonSaver(LoanForm.serializer())) {
        mutableStateOf(if (l == null) LoanForm() else LoanForm(l.direction, l.name, l.currency, annual = l.annual?.let(::formatDecimal).orEmpty(), due = l.due))
    }
    val borrowed = form.direction == LoanDirection.Borrowed
    val money = remember(form, accounts) { MoneyReading(form.money, accounts.orEmpty(), form.currency) }
    val value = parseAmount(form.amount)?.takeIf { it > 0 }
    val isBefore = form.money.source == Source.None
    val nameError = (if (l != null) "Escribe un nombre." else if (borrowed) "Escribe a quién le debes." else "Escribe quién te debe.").takeIf { form.name.isBlank() }
    val rateError = "Escribe la tasa, como 9,5.".takeIf { form.annual.isNotBlank() && parseRate(form.annual) == null }
    val installment = readInstallment(form.installment, editing = l != null)
    val installmentError = "Ese monto no se puede leer.".takeIf { !form.installment.isNullOrEmpty() && installment == null }
    val amountError = "Escribe cuánto.".takeIf { l == null && !money.isExisting && value == null }
    // Without an account in that currency, the money has to come from somewhere else.
    val moneyError = if (l != null || isBefore) null else money.error ?: "Elige de dónde salió el dinero.".takeIf { money.money == null }
    val isReady = listOfNotNull(nameError, rateError, installmentError, amountError, moneyError).isEmpty()
    FormPage(
        if (l == null) "Agregar préstamo" else "Editar préstamo", "Guardar préstamo", navigator::back,
        {
            saving.save(isReady, { if (l != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.LoanPage(place.id)) }) {
                val rate = parseRate(form.annual)
                try {
                    session.loans.saw(
                        if (l != null) session.client.loans.changeLoan(l.id, LoanEdit(l.version, form.name.trim(), rate, form.due, l.archived, installment))
                        else session.client.loans.addLoan(NewLoan(place.id, form.name.trim(), form.direction, form.currency, if (money.isExisting) 0 else value!!, form.date, rate, form.due, money.money.takeIf { !isBefore }, installment)),
                    )
                } catch (e: ApiError) {
                    if (e.code == ALREADY) repeated = true
                    throw e
                }
                session.notices.say("Préstamo guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        if (l == null) Segment(LoanDirection.entries.reversed().map { it to it.label }, form.direction, { v -> form = form.copy(direction = v, money = form.money.copy(movement = null)) })
        TextEntry(
            if (l != null) "Nombre" else if (borrowed) "A quién" else "Quién", form.name, { v -> form = form.copy(name = v) }, "name",
            error = saving.said(nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words),
        )
        if (l == null) {
            val currencies = currenciesOf(accounts.orEmpty())
            if (currencies.size > 1) Pick("Moneda", currencies.map { Option(it, it.label) }, form.currency, { v -> form = form.copy(currency = v, money = form.money.copy(movement = null)) }, "currency")
            MoneyFields(
                money, { v -> form = form.copy(money = v) }, if (borrowed) "El dinero llegó a" else "El dinero salió de", form.currency, if (borrowed) TransactionKind.Income else TransactionKind.Expense,
                saving.said(moneyError), repeated, none = "Es de antes: anotar solo lo que falta",
            )
            if (!money.isExisting) {
                AmountEntry(if (isBefore) "Falta por pagar" else "Monto", form.amount, { v -> form = form.copy(amount = v) }, "amount", large = true, error = saving.said(amountError))
                DateEntry(if (isBefore) "A la fecha" else "Fecha", form.date, { v -> form = form.copy(date = v) }, "date", last = today())
            }
        }
        AmountEntry(
            "Cuota de cada mes (opcional)", form.installment ?: l?.writtenInstallment().orEmpty(), { v -> form = form.copy(installment = v) }, "installment", error = saving.said(installmentError),
            help = if (l != null && l.installmentGuessed && l.installment != null) "Según tus abonos es de ${said(l.installment, l.currency)}."
            else "Con ella Keel dice cuántas cuotas faltan.",
        )
        TextEntry(
            "Tasa E.A. %", form.annual, { v -> form = form.copy(annual = v) }, "rate", help = "Vacía si no cobra intereses.", error = saving.said(rateError),
            placeholder = "9,5", limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        DateEntry("Se termina de pagar", form.due, { v -> form = form.copy(due = v) }, "due", help = "Déjalo sin elegir si no tiene fecha.", onClear = { form = form.copy(due = null) })
    }
}
