package io.creies.keel.accounts.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.label
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.sorted
import io.creies.keel.core.language.tr
import io.creies.keel.loans.domain.LoanDirection

enum class Section(val title: String) {
    Accounts(""), Investments(tr("Inversiones")), Lent(tr("Me deben")), Cards(tr("Tarjetas")), Borrowed(tr("Debo en préstamos"))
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

/** The main currency first and, within each currency, what is available, invested, lent and owed. */
fun groupsOf(accounts: List<Account>): List<Group> = sorted(accounts.map { it.currency }).flatMap { currency ->
    Section.entries.mapNotNull { section ->
        val list = accounts.filter { it.currency == currency && sectionOf(it) == section }
        val title = when {
            section == Section.Accounts -> currency.label
            currency == mainCurrency() -> section.title
            else -> tr("{section} en {currency}", "section" to section.title, "currency" to currency.inWords)
        }
        if (list.isEmpty()) null else Group(title, currency, list)
    }
}

/** Those in use, the main currency first. */
fun currenciesOf(accounts: List<Account>, chosen: Currency = mainCurrency()): List<Currency> =
    sorted(accounts.filter { !it.archived }.map { it.currency } + chosen)

/** Where money can come from or arrive: not a card, an investment nor another loan. */
fun cashAccounts(accounts: List<Account>, currency: Currency): List<Account> =
    accounts.filter { !it.archived && it.currency == currency && it.kind != AccountKind.Card && it.kind != AccountKind.Investment && it.kind != AccountKind.Loan }
