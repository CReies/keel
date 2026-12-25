package io.creies.keel.accounts.domain

import io.creies.keel.api.Account
import io.creies.keel.api.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.Loan

/** Where money can come from or arrive: not a card, an investment nor another loan. */
fun cashAccounts(accounts: List<Account>, currency: Currency): List<Account> =
    accounts.filter { !it.archived && it.currency == currency && it.kind != AccountKind.Card && it.kind != AccountKind.Investment && it.kind != AccountKind.Loan }
