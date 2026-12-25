package io.creies.keel.accounts.domain

import io.creies.keel.core.format.parseAmount
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.entriesOf

/** What a transaction moves in an account. */
fun amountIn(m: Transaction, account: String): Long = m.entries.filter { it.accountId == account }.sumOf { it.amount }

/** The balance the bank shows. Of what is owed, the debt is typed as positive. */
fun balanceOf(text: String, owes: Boolean): Long? = parseAmount(text)?.let { if (owes) -it else it }

val Account.owes get() = kind == AccountKind.Card || loan == LoanDirection.Borrowed

/** The balances with what is still to be sent, up to today. */
fun withQueued(accounts: List<Account>, queued: List<Queued>, today: String): List<Account> {
    val change = HashMap<String, Long>()
    for (q in queued.filter { it.isWaiting }) {
        for (e in entriesOf(q.input)) {
            if ((e.date ?: q.input.date) <= today) change.merge(e.accountId, e.amount, Long::plus)
        }
    }
    if (change.isEmpty()) return accounts
    return accounts.map { a -> change[a.id]?.let { a.copy(balance = a.balance + it, value = a.value + it) } ?: a }
}
