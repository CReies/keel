package io.creies.keel.goals.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.Serializable

enum class How(val label: String) { New(tr("Registrar la compra")), Existing(tr("Ya la registré")), None(tr("Sin compra")) }

/** What is typed to end a goal. */
@Serializable
data class CloseForm(
    /** Repeating it does not record the purchase twice. */
    val id: String = newId(),
    val how: How = How.New,
    val amount: String = "",
    val date: String = today(),
    /** The one chosen. Empty: the first one of the goal. */
    val account: String? = null,
    val category: String? = null,
    val movement: String? = null,
)

fun closeFormOf(g: Goal) = CloseForm(amount = toInput(g.saved))

/** What it means with the accounts there are. */
class CloseReading(private val form: CloseForm, private val goal: Goal, accounts: List<Account>) {
    val payable = accounts.filter { !it.archived && it.currency == goal.currency && it.kind != AccountKind.Loan && it.kind != AccountKind.Investment }
    val from: Account? = payable.find { it.id == (form.account ?: goal.places.firstOrNull()?.accountId) } ?: payable.firstOrNull()
    private val value = parseAmount(form.amount)?.takeIf { it > 0 }
    val movementError = tr("Elige la compra.").takeIf { form.movement == null }
    val amountError = tr("Escribe cuánto costó.").takeIf { value == null }
    val accountError = tr("Necesitas una cuenta en {inWords}.", "inWords" to goal.currency.inWords).takeIf { from == null }
    val isReady = when (form.how) {
        How.New -> amountError == null && accountError == null
        How.Existing -> movementError == null
        How.None -> true
    }

    fun purchase(): Purchase? = when (form.how) {
        How.None -> null
        How.Existing -> Purchase.Existing(form.movement!!)
        How.New -> Purchase.New(
            TransactionInput(form.id, form.date, TransactionKind.Expense, from!!.id, amount = value!!, categoryId = form.category, description = goal.name, chargesGmf = from.chargesGmf),
        )
    }
}
