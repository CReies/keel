package io.creies.keel.accounts.domain

import io.creies.keel.api.Transaction
import io.creies.keel.core.format.parseAmount
import io.creies.keel.loans.domain.LoanDirection

/** What a transaction moves in an account. */
fun amountIn(m: Transaction, account: String): Long = m.entries.filter { it.accountId == account }.sumOf { it.amount }

/** The balance the bank shows. Of what is owed, the debt is typed as positive. */
fun balanceOf(text: String, owes: Boolean): Long? = parseAmount(text)?.let { if (owes) -it else it }

val Account.owes get() = kind == AccountKind.Card || loan == LoanDirection.Borrowed
