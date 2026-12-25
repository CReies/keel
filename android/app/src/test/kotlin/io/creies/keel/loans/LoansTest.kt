package io.creies.keel.loans

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanMoney
import io.creies.keel.loans.domain.MoneyForm
import io.creies.keel.loans.domain.MoneyReading
import io.creies.keel.loans.domain.Source
import io.creies.keel.loans.domain.groupsOf
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.Entry
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LoansTest {
    private fun loan(name: String, direction: LoanDirection, owed: Long, repaid: Long = 0, currency: Currency = Currency.COP, archived: Boolean = false) =
        Loan(name, 1, name, direction, currency, archived, owed = owed, repaid = repaid, interest = 0, movements = emptyList(), untouched = true)

    @Test
    fun `loans are grouped by who owes and by currency`() {
        val list = listOf(
            loan("a", LoanDirection.Borrowed, 5), loan("b", LoanDirection.Lent, 5), loan("c", LoanDirection.Borrowed, 5, currency = Currency.USD), loan("d", LoanDirection.Borrowed, 0, archived = true),
        )
        assertEquals(listOf("Me deben", "Debo", "Debo en dólares"), groupsOf(list).map { it.title })
        // Paying more than what was owed does not lower what it was.
        assertEquals(30, loan("x", LoanDirection.Borrowed, -10, 30).total)
    }

    @Test
    fun `the money of a loan comes from an account or from a movement that already exists`() {
        fun account(id: String, kind: AccountKind, currency: Currency = Currency.COP) = Account(id, id, kind, currency = currency, chargesGmf = true, archived = false, balance = 0, value = 0)
        val accounts = listOf(account("card", AccountKind.Card), account("bank", AccountKind.Bank), account("usd", AccountKind.Bank, Currency.USD))
        val new = MoneyReading(MoneyForm(id = "m"), accounts, Currency.COP)
        assertEquals(listOf("bank"), new.options.map { it.id })
        assertEquals(LoanMoney.New("m", "bank", chargesGmf = true, repeated = false), new.money)
        assertNull(MoneyReading(MoneyForm(source = Source.None), accounts, Currency.COP).money)
        assertNotNull(MoneyReading(MoneyForm(source = Source.Existing), accounts, Currency.COP).error)
        val movement = Transaction("t", "2026-12-01", TransactionKind.Expense, "", "", emptyList(), 1, entries = listOf(Entry("bank", -700)))
        val existing = MoneyReading(MoneyForm(source = Source.Existing, movement = movement), accounts, Currency.COP)
        assertEquals(LoanMoney.Existing("t") to 700L, existing.money to existing.moved)
    }
}
