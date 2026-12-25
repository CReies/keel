package io.creies.keel.accounts.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.LoanDirection

enum class Section(val title: String) {
    Accounts(""), Investments("Inversiones"), Lent("Me deben"), Cards("Tarjetas"), Borrowed("Debo en préstamos")
}

fun sectionOf(a: Account): Section = when {
    a.loan == LoanDirection.Lent -> Section.Lent
    a.loan == LoanDirection.Borrowed -> Section.Borrowed
    a.kind == AccountKind.Card -> Section.Cards
    a.kind == AccountKind.Investment -> Section.Investments
    else -> Section.Accounts
}

data class Group(val title: String, val currency: Currency, val accounts: List<Account>) {
    val total get() = accounts.sumOf { it.value }
}

/** Pesos first and, within each currency, what is available, invested, lent and owed. */
fun groupsOf(accounts: List<Account>): List<Group> = Currency.entries.flatMap { currency ->
    Section.entries.mapNotNull { section ->
        val list = accounts.filter { it.currency == currency && sectionOf(it) == section }
        val title = when {
            section == Section.Accounts -> currency.label
            currency == Currency.COP -> section.title
            else -> "${section.title} en ${currency.label.lowercase()}"
        }
        if (list.isEmpty()) null else Group(title, currency, list)
    }
}

/** Those in use, pesos first. */
fun currenciesOf(accounts: List<Account>, chosen: Currency = Currency.COP): List<Currency> =
    Currency.entries.filter { c -> c == chosen || accounts.any { it.currency == c && !it.archived } }

/** Where money can come from or arrive: not a card, an investment nor another loan. */
fun cashAccounts(accounts: List<Account>, currency: Currency): List<Account> =
    accounts.filter { !it.archived && it.currency == currency && it.kind != AccountKind.Card && it.kind != AccountKind.Investment && it.kind != AccountKind.Loan }
