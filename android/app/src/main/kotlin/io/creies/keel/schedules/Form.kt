package io.creies.keel.schedules

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.api.FrequencyUnit
import io.creies.keel.api.Schedule
import io.creies.keel.api.ScheduleData
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.today
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.Serializable

/** What is typed about a schedule. */
@Serializable
data class ScheduleForm(
    val kind: TransactionKind = TransactionKind.Expense,
    val name: String = "",
    /** Only of a new one: later it is changed on its own, with its date. */
    val amount: String = "",
    val account: String? = null,
    val target: String? = null,
    val category: String? = null,
    val subscription: Boolean = false,
    val automatic: Boolean = false,
    /** Without choosing, that of the account. */
    val gmf: Boolean? = null,
    val dates: DatesForm = datesOf(null, today()),
    /** As they were when it opened. */
    val initial: DatesForm = dates,
)

fun formOf(s: Schedule?, today: String): ScheduleForm {
    val dates = datesOf(s, today)
    if (s == null) return ScheduleForm(dates = dates)
    return ScheduleForm(
        kind = s.kind, name = s.name, account = s.accountId, target = s.toAccountId, category = s.categoryId,
        subscription = s.subscription, automatic = s.automatic, gmf = s.chargesGmf, dates = dates,
    )
}

/** What it means with the accounts there are: what it shows, what is missing and what is sent. */
class ScheduleReading(private val form: ScheduleForm, private val before: Schedule?, all: List<Account>, categories: List<Category>, suggestions: Suggestions?) {
    val isTransfer = form.kind == TransactionKind.Transfer

    // The payment of a card is already in the calendar, with what is due each month.
    val accounts = all.filter {
        (!it.archived || it.id == before?.accountId || it.id == before?.toAccountId) &&
            it.kind != (if (isTransfer) AccountKind.Card else AccountKind.Loan) && (before == null || it.currency == before.currency)
    }
    val account: Account? = accounts.find { it.id == (form.account ?: suggestions?.accountId) } ?: accounts.firstOrNull()
    val targets = accounts.filter { it.id != account?.id && it.currency == account?.currency }
    val target: Account? = if (isTransfer) targets.find { it.id == form.target } ?: targets.firstOrNull() else null
    val currency = account?.currency ?: Currency.COP
    val categories = inOrder(
        categories.filter {
            it.kind == (if (form.kind == TransactionKind.Income) CategoryKind.Income else CategoryKind.Expense) && !it.system && (!it.archived || it.id == form.category)
        },
    )

    val paysGmf = form.kind != TransactionKind.Income && account?.currency == Currency.COP && (account.kind != AccountKind.Card || account.chargesGmf)
    val gmf = paysGmf && (form.gmf ?: account?.chargesGmf ?: false)
    val question = monthEndQuestion(form.dates.unit, form.dates.start)
    val everyLabel = everyLabel(form.dates.unit)
    private val recurrence = recurrenceOf(form.dates, form.initial, before)
    val amount = parseAmount(form.amount)?.takeIf { it > 0 }

    val nameError = "Escribe un nombre.".takeIf { form.name.isBlank() }
    val amountError = "Escribe el monto.".takeIf { before == null && amount == null }
    val targetError = "Necesitas otra cuenta con la misma moneda.".takeIf { isTransfer && target == null }
    val everyError = "Entre 1 y 366.".takeIf { everyLabel != null && everyOf(form.dates.every) == null }
    val untilError = "No puede ser antes de la próxima fecha.".takeIf { form.dates.unit != FrequencyUnit.Once && form.dates.until != null && form.dates.until < form.dates.start }
    val isReady = account != null && recurrence != null && listOfNotNull(nameError, amountError, targetError, everyError, untilError).isEmpty()

    fun data() = ScheduleData(
        name = form.name.trim(),
        kind = form.kind,
        accountId = account!!.id,
        toAccountId = target?.id,
        categoryId = form.category.takeIf { !isTransfer },
        chargesGmf = gmf,
        subscription = form.kind == TransactionKind.Expense && form.subscription,
        automatic = form.automatic,
        recurrence = recurrence!!,
    )
}
