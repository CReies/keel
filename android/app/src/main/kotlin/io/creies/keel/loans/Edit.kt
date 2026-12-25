package io.creies.keel.loans

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import io.creies.keel.accounts.currenciesOf
import io.creies.keel.api.Loan
import io.creies.keel.api.LoanDirection
import io.creies.keel.api.LoanEdit
import io.creies.keel.api.LoanPayment
import io.creies.keel.api.NewLoan
import io.creies.keel.api.TransactionKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.MovementPicker
import io.creies.keel.transactions.parseRate
import kotlinx.serialization.Serializable

/** The money may already be in an account: then it is said whether it is the same. */
private const val ALREADY = "loan_money_recorded"

@Composable
private fun loanOf(id: String, title: String): Loan? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.plans.loans.collectAsState()
    val l = list?.find { it.id == id }
    if (l == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty("Ese préstamo no existe.")
    }
    return l
}

/** Which account the money moved from or to, or which movement it already is. */
@Composable
private fun MoneyFields(
    read: MoneyReading, onChange: (MoneyForm) -> Unit, label: String, currency: Currency, kind: TransactionKind, error: String?, isRepeated: Boolean,
    /** The answer when the money did not go through any account. */
    none: String? = null,
) {
    val form = read.form
    val options = read.options.map { Option<Pair<Source, String?>>(Source.Account to it.id, it.name) } +
        Option(Source.Existing to null, "Ya está en mis movimientos") +
        listOfNotNull(none?.let { Option(Source.None to null, it) })
    val chosen = if (form.source == Source.Account && read.account == null) null else form.source to read.account?.id
    Pick(label, listOfNotNull(Option<Pair<Source, String?>?>(null, "Elige…").takeIf { chosen == null }) + options, chosen, { v -> if (v != null) onChange(form.copy(source = v.first, account = v.second, repeated = false)) }, "money")
    if (read.isExisting) MovementPicker(kind, currency, form.movement?.id, { onChange(form.copy(movement = it)) }, error)
    else if (isRepeated || form.repeated) Check("Es otro movimiento distinto", form.repeated, Modifier.testTag("repeated")) { onChange(form.copy(repeated = it)) }
}

@Serializable
private data class LoanForm(
    val direction: LoanDirection = LoanDirection.Borrowed,
    val name: String = "",
    val currency: Currency = Currency.COP,
    val amount: String = "",
    val date: String = today(),
    val annual: String = "",
    val due: String? = null,
    val money: MoneyForm = MoneyForm(),
)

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
    val amountError = "Escribe cuánto.".takeIf { l == null && !money.isExisting && value == null }
    // Without an account in that currency, the money has to come from somewhere else.
    val moneyError = if (l != null || isBefore) null else money.error ?: "Elige de dónde salió el dinero.".takeIf { money.money == null }
    val isReady = listOfNotNull(nameError, rateError, amountError, moneyError).isEmpty()
    FormPage(
        if (l == null) "Agregar préstamo" else "Editar préstamo", "Guardar préstamo", navigator::back,
        {
            saving.save(isReady, { if (l != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.LoanPage(place.id)) }) {
                val rate = parseRate(form.annual)
                try {
                    session.plans.saw(
                        if (l != null) session.client.loans.changeLoan(l.id, LoanEdit(l.version, form.name.trim(), rate, form.due, l.archived))
                        else session.client.loans.addLoan(NewLoan(place.id, form.name.trim(), form.direction, form.currency, if (money.isExisting) 0 else value!!, form.date, rate, form.due, money.money.takeIf { !isBefore })),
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
        TextEntry(
            "Tasa E.A. %", form.annual, { v -> form = form.copy(annual = v) }, "rate", help = "Vacía si no cobra intereses.", error = saving.said(rateError),
            placeholder = "9,5", limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        DateEntry("Se termina de pagar", form.due, { v -> form = form.copy(due = v) }, "due", help = "Déjalo sin elegir si no tiene fecha.", onClear = { form = form.copy(due = null) })
    }
}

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
