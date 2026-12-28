package io.creies.keel.loans.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.toInput
import io.creies.keel.transactions.domain.EntryRole
import io.creies.keel.transactions.domain.Transaction
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** The same rules as the web. */

val LoanDirection.label get() = if (this == LoanDirection.Borrowed) "Debo" else "Me deben"

/** How much of everything that was owed is already paid, from 0 to 1. */
fun Loan.progress(): Float = if (total > 0) (repaid.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f

/** A guess stays a suggestion, so future payments can change it. */
fun Loan.writtenInstallment(): String = installment?.takeUnless { installmentGuessed }?.let(::toInput).orEmpty()

/** On an edit, zero clears the written installment and null keeps it. */
fun readInstallment(text: String?, editing: Boolean): Long? = when {
    text == null -> null
    editing && text.isEmpty() -> 0L
    else -> parseAmount(text)?.takeIf { it >= 0 }
}

fun termText(left: Int?, amount: String): String = when (left) {
    null -> "Cuota de $amount"
    1 -> "Queda 1 cuota de $amount"
    else -> "Quedan ${pluralize(left, "cuota")} de $amount"
}

data class LoanGroup(val title: String, val currency: Currency, val loans: List<Loan>)

/** What is lent first and, inside, each currency on its own. */
fun groupsOf(loans: List<Loan>): List<LoanGroup> = loans.filter { !it.archived }
    .groupBy { it.direction to it.currency }.toList().sortedBy { (k, _) -> k.first }
    .map { (k, list) -> LoanGroup(k.first.label + if (k.second == mainCurrency()) "" else " en ${k.second.inWords}", k.second, list) }

@Serializable
enum class Source { Account, Existing, None }

/** What is typed about where the money moved. */
@Serializable
data class MoneyForm(
    /** Repeating the request with it does not move the money twice. */
    val id: String = newId(),
    val source: Source = Source.Account,
    val account: String? = null,
    val movement: Transaction? = null,
    val repeated: Boolean = false,
)

/** What it means with the accounts there are. */
class MoneyReading(val form: MoneyForm, accounts: List<Account>, currency: Currency) {
    val options = cashAccounts(accounts, currency)
    val account: Account? = if (form.source == Source.Account) options.find { it.id == form.account } ?: options.firstOrNull() else null
    val isExisting = form.source == Source.Existing
    val money: LoanMoney? = when {
        isExisting -> form.movement?.let { LoanMoney.Existing(it.id) }
        else -> account?.let { LoanMoney.New(form.id, it.id, it.chargesGmf, form.repeated) }
    }

    /** That of the chosen movement. */
    val moved: Long? = form.movement?.takeIf { isExisting }?.entries?.firstOrNull { it.role == EntryRole.Main }?.let { abs(it.amount) }
    val error = "Elige el movimiento.".takeIf { isExisting && form.movement == null }
}
