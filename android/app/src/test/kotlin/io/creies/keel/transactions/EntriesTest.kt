package io.creies.keel.transactions

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.withQueued
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Split
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.domain.filterRecent
import io.creies.keel.transactions.domain.gmfOf
import org.junit.Assert.assertEquals
import org.junit.Test

fun account(id: String, balance: Long = 0, kind: AccountKind = AccountKind.Bank, currency: Currency = Currency.COP, gmf: Boolean = false) =
    Account(id, id, kind, null, currency, gmf, archived = false, balance = balance, value = balance)

fun input(id: String = "t", kind: TransactionKind = TransactionKind.Expense, amount: Long = 100_00, date: String = "2027-03-10") =
    TransactionInput(id, date, kind, "a", amount = amount)

fun queued(d: TransactionInput) = Queued(d.id, d, "1")

/** The same cases as `web/src/offline/entries.test.ts`. */
class EntriesTest {
    private val accounts = listOf(account("a", 1_000_00), account("b"))
    private fun balances(vararg list: Queued, today: String = "2027-03-15") = withQueued(accounts, list.toList(), today).map { it.balance }

    @Test
    fun `the 4x1000 rounds like the server`() {
        assertEquals(listOf(4_00L, 5_000_00, 0, 1, 359_60, 0, 0), listOf(1_000_00L, 1_250_000_00, 1_24, 1_25, 89_900_50, 0, -500_00).map(::gmfOf))
    }

    @Test
    fun `balances include what is waiting`() {
        val transfer = input(kind = TransactionKind.Transfer).copy(toAccountId = "b", chargesGmf = true)
        assertEquals(listOf(900_00L, 0L), balances(queued(input())))
        assertEquals(listOf(1_100_00L, 0L), balances(queued(input(kind = TransactionKind.Income))))
        assertEquals(listOf(1_100_00L, 0L), balances(queued(input(amount = -100_00))))
        assertEquals(listOf(899_60L, 100_00L), balances(queued(transfer)))
        assertEquals(listOf(900_00L, 0L), balances(queued(input().copy(splits = listOf(Split("x", 60_00), Split(null, 40_00))))))
    }

    @Test
    fun `each side of a transfer counts on its day, and nothing before its date`() {
        val t = queued(input(kind = TransactionKind.Transfer).copy(toAccountId = "b", toAmount = 30_00, toDate = "2027-03-20"))
        assertEquals(listOf(900_00L, 0L), balances(t))
        assertEquals(listOf(900_00L, 30_00L), balances(t, today = "2027-03-20"))
        assertEquals(listOf(1_000_00L, 0L), balances(t, today = "2027-03-09"))
    }

    @Test
    fun `does not count what was discarded or Keel already has`() {
        val theirs = asTransaction(input())
        assertEquals(listOf(1_000_00L, 0L), balances(queued(input()).copy(discarded = true), queued(input("u")).copy(theirs = theirs)))
    }

    @Test
    fun `filters what is kept here like the server`() {
        val categories = listOf(
            Category("daily", "Daily", CategoryKind.Expense, null, archived = false, system = false),
            Category("comida", "Comida", CategoryKind.Expense, "daily", archived = false, system = false),
        )
        val list = listOf(
            asTransaction(input("1").copy(description = "Café", categoryId = "comida", tags = listOf("trip"))),
            asTransaction(input("2", date = "2027-03-01").copy(note = "con CAFÉ")),
            asTransaction(input("3", TransactionKind.Transfer).copy(toAccountId = "b", chargesGmf = true)),
        )
        fun ids(f: Filter) = filterRecent(list, f, categories).map { it.id }
        assertEquals(listOf("1", "2", "3"), ids(Filter()))
        assertEquals(listOf("1", "2"), ids(Filter(text = " cafe ")))
        assertEquals(listOf("1"), ids(Filter(category = "daily")))
        assertEquals(listOf("2"), ids(Filter(category = Filter.NO_CATEGORY)))
        assertEquals(listOf("3"), ids(Filter(category = "gmf")))
        assertEquals(listOf("3"), ids(Filter(account = "b")))
        assertEquals(listOf("1"), ids(Filter(from = "2027-03-02", kind = TransactionKind.Expense)))
        assertEquals(listOf("2"), ids(Filter(to = "2027-03-01")))
        assertEquals(listOf("1"), ids(Filter(tag = "trip")))
    }
}
