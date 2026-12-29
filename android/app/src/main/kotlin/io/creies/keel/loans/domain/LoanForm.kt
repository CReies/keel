package io.creies.keel.loans.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.parseRate
import kotlinx.serialization.Serializable

@Serializable
data class LoanForm(
    val direction: LoanDirection = LoanDirection.Borrowed,
    val name: String = "",
    val currency: Currency = mainCurrency(),
    val amount: String = "",
    val date: String = today(),
    val annual: String = "",
    val due: String? = null,
    val money: MoneyForm = MoneyForm(),
    /** Keel found one alike: it is asked whether it is the same. */
    val isRepeated: Boolean = false,
    /** Null until edited: an older cached loan may not know its installment. */
    val installment: String? = null,
)

fun formOf(l: Loan?) = if (l == null) LoanForm() else LoanForm(l.direction, l.name, l.currency, annual = l.annual?.let(::formatDecimal).orEmpty(), due = l.due)

/** What the form of a loan means. Without a [loan] it is a new one. */
class LoanReading(private val form: LoanForm, val loan: Loan?, isNew: Boolean, accounts: List<Account>) {
    val money = MoneyReading(form.money, accounts, form.currency)
    private val value = parseAmount(form.amount)?.takeIf { it > 0 }
    val isBorrowed = form.direction == LoanDirection.Borrowed
    val isBefore = form.money.source == Source.None
    val nameError = (if (!isNew) tr("Escribe un nombre.") else if (isBorrowed) tr("Escribe a quién le debes.") else tr("Escribe quién te debe.")).takeIf { form.name.isBlank() }
    val rateError = tr("Escribe la tasa, como {number}.", "number" to localDecimals("9.5")).takeIf { form.annual.isNotBlank() && parseRate(form.annual) == null }
    private val installment = readInstallment(form.installment, editing = !isNew)
    val installmentError = tr("Ese monto no se puede leer.").takeIf { !form.installment.isNullOrEmpty() && installment == null }
    val amountError = tr("Escribe cuánto.").takeIf { isNew && !money.isExisting && value == null }

    /** Without an account in that currency, the money has to come from somewhere else. */
    val moneyError = if (!isNew || isBefore) null else money.error ?: tr("Elige de dónde salió el dinero.").takeIf { money.money == null }
    val isReady = listOfNotNull(nameError, rateError, installmentError, amountError, moneyError).isEmpty()

    fun edit(l: Loan) = LoanEdit(l.version, form.name.trim(), parseRate(form.annual), form.due, l.archived, installment)

    fun new(id: String) = NewLoan(
        id, form.name.trim(), form.direction, form.currency, if (money.isExisting) 0 else value!!, form.date, parseRate(form.annual), form.due,
        money.money.takeIf { !isBefore }, installment,
    )
}

/** What is typed about a payment. */
@Serializable
data class PayForm(
    val interestId: String = newId(),
    val money: MoneyForm = MoneyForm(),
    val amount: String = "",
    val date: String = today(),
    val interest: String = "",
    val isRepeated: Boolean = false,
)

class PayReading(private val form: PayForm, loan: Loan, accounts: List<Account>) {
    val money = MoneyReading(form.money, accounts, loan.currency)
    private val value = if (money.isExisting) money.moved else parseAmount(form.amount)?.takeIf { it > 0 }
    private val cost = if (form.interest.isEmpty()) 0L else parseAmount(form.interest)
    val amountError = tr("Escribe cuánto.").takeIf { !money.isExisting && value == null }
    val moneyError = money.error ?: tr("Necesitas una cuenta en {inWords}.", "inWords" to loan.currency.inWords).takeIf { money.money == null }
    val isReady = amountError == null && moneyError == null && cost != null

    /** What will be owed after it. */
    val left = if (value != null && cost != null) loan.owed - value + cost else null

    fun payment() = LoanPayment(money.money!!, value ?: 0, form.date, cost!!, form.interestId)
}

/** How much of a payment already recorded was interest. */
@Serializable
data class InterestForm(val id: String = newId(), val text: String = "") {
    val value get() = if (text.isEmpty()) 0L else parseAmount(text)
}

fun formOf(m: LoanMovement?) = InterestForm(text = m?.interest?.takeIf { it > 0 }?.let(::toInput).orEmpty())
