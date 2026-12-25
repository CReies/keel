package io.creies.keel.loans.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanPayment
import io.creies.keel.loans.domain.MoneyForm
import io.creies.keel.loans.domain.MoneyReading
import io.creies.keel.loans.domain.label
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun PayLoanScreen(place: Place.PayLoan) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val l = loanOf(place.id, "Registrar abono") ?: return
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val interestId = rememberSaveable { newId() }
    var repeated by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = jsonSaver(MoneyForm.serializer())) { mutableStateOf(MoneyForm()) }
    var amount by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today()) }
    var interest by rememberSaveable { mutableStateOf("") }
    val borrowed = l.direction == LoanDirection.Borrowed
    val money = remember(form, accounts) { MoneyReading(form, accounts.orEmpty(), l.currency) }
    val value = if (money.isExisting) money.moved else parseAmount(amount)?.takeIf { it > 0 }
    val cost = if (interest.isEmpty()) 0L else parseAmount(interest)
    val amountError = "Escribe cuánto.".takeIf { !money.isExisting && value == null }
    val moneyError = money.error ?: "Necesitas una cuenta en ${l.currency.label.lowercase()}.".takeIf { money.money == null }
    val isReady = amountError == null && moneyError == null && cost != null
    val left = if (value != null && cost != null) l.owed - value + cost else null
    FormPage(
        "Registrar abono", "Registrar abono", navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                try {
                    session.plans.saw(session.client.loans.payLoan(l.id, LoanPayment(money.money!!, value ?: 0, date, cost!!, interestId)))
                } catch (e: ApiError) {
                    if (e.code == ALREADY) repeated = true
                    throw e
                }
                session.notices.say("Abono registrado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        if (!money.isExisting) AmountEntry(if (borrowed) "Pagaste en total" else "Te pagaron en total", amount, { amount = it }, "amount", large = true, error = saving.said(amountError))
        MoneyFields(money, { form = it }, if (borrowed) "Pagaste desde" else "Te pagaron en", l.currency, if (borrowed) TransactionKind.Expense else TransactionKind.Income, saving.said(moneyError), repeated)
        if (!money.isExisting) DateEntry("Fecha", date, { date = it }, "date", last = today())
        InterestEntry(l, interest, { interest = it }, l.suggestedInterest)
        if (left != null && left >= 0) Muted("Después faltarán ${said(left, l.currency)}.", Modifier.testTag("left"))
    }
}

@Composable
private fun InterestEntry(l: Loan, value: String, onChange: (String) -> Unit, suggested: Long?) {
    AmountEntry(
        "De eso, intereses", value, onChange, "interest-amount", error = "Ese monto no se puede leer.".takeIf { value.isNotEmpty() && parseAmount(value) == null },
        help = if (l.direction == LoanDirection.Borrowed) "Solo esta parte cuenta como gasto. El resto baja la deuda." else "Solo esta parte cuenta como ingreso. El resto baja lo que te deben.",
    )
    if (suggested != null && suggested > 0 && value.isEmpty()) Action("Usar ${said(suggested, l.currency)}, según la tasa") { onChange(toInput(suggested)) }
}

@Composable
fun LoanInterestScreen(place: Place.LoanInterest) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val l = loanOf(place.loan, "Intereses del abono") ?: return
    val m = remember { l.movements.find { it.transactionId == place.payment } }
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val id = rememberSaveable { newId() }
    var text by rememberSaveable { mutableStateOf(m?.interest?.takeIf { it > 0 }?.let(::toInput).orEmpty()) }
    val value = if (text.isEmpty()) 0L else parseAmount(text)
    FormPage(
        "Intereses del abono", "Guardar intereses", navigator::back,
        {
            saving.save(value != null, { navigator.leave(place) }) {
                session.plans.saw(session.client.loans.setInterest(l.id, place.payment, value!!, id))
                session.notices.say("Intereses guardados")
            }
        },
        saving.busy, saving.error, isOffline = !connection.online,
    ) {
        if (m != null) Muted("El abono fue de ${said(m.amount, l.currency)}.")
        InterestEntry(l, text, { text = it }, suggested = null)
    }
}
