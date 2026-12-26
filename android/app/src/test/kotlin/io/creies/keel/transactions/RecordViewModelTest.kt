package io.creies.keel.transactions

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.data.NewFile
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.domain.formOf
import io.creies.keel.transactions.ui.PickerViewModel
import io.creies.keel.transactions.ui.RecordViewModel
import io.creies.keel.transactions.ui.RecordWriter
import io.creies.keel.transactions.ui.choosable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val DAY = "2027-03-10"

class RecordViewModelTest {
    @get:Rule
    val fake = FakeTools()
    private val accounts = MutableStateFlow<List<Account>?>(listOf(account("a"), account("usd", currency = Currency.USD), account("card", kind = AccountKind.Card)))

    private val attachments = mutableListOf<Pair<List<NewFile>, List<String>>>()
    private val sent = mutableListOf<TransactionInput>()
    private val removed = mutableListOf<Pair<String, Boolean>>()
    private val dates = mutableListOf<String>()
    private var typed = 0
    private var fails = false

    private fun record(form: Form, draft: String? = null): RecordViewModel {
        val writer = RecordWriter(
            send = { _, input, added, removed ->
                if (fails) throw ApiError("internal", "Keel falló.")
                sent += input
                attachments += added to removed
            },
            remove = { m, isWaiting -> if (fails) throw ApiError("internal", "Keel falló.") else removed += m.id to isWaiting },
            onTyped = { typed++ },
        )
        val model = RecordViewModel(form, accounts, MutableStateFlow(emptyList()), MutableStateFlow(null), fake.tools, draft, writer) { date ->
            dates += date
            emptyList()
        }
        fake.watch(model.submit)
        fake.watch(model.removing)
        return model
    }

    @Test
    fun `it says what is missing once it was tried, and is saved with what is typed`() {
        val model = record(Form(id = "t", date = DAY))
        model.save()
        assertTrue(model.state.value.attempt.submitted)
        model.edit { copy(amount = "10", description = " Bread ") }
        model.save()
        assertEquals(listOf("t" to 10_00L), sent.map { it.id to it.amount })
        assertEquals("Bread", sent.single().description)
        assertEquals(listOf("Refused", "Saved"), fake.ends)
        assertEquals(1, typed)
    }

    @Test
    fun `saving includes both new and removed attachments`() {
        val file = NewFile(FileView("new", "receipt.pdf", "application/pdf", 42), "draft")
        val model = record(formOf(asTransaction(input("t")).copy(version = 1)))
        model.save(listOf(file), listOf("old"))
        assertEquals(listOf(listOf(file) to listOf("old")), attachments)
    }

    @Test
    fun `what was typed comes back, and nothing is read without the accounts`() {
        accounts.value = null
        val model = record(Form(date = DAY))
        model.edit { copy(amount = "7") }
        assertNull(model.state.value.read)
        val again = record(Form(date = DAY), model.draft())
        accounts.value = listOf(account("a"))
        assertEquals(7_00L, again.state.value.read?.value)
    }

    @Test
    fun `if it cannot be removed it stays, and the form does not say it as its own`() {
        val model = record(formOf(asTransaction(input("t")).copy(version = 1)))
        fails = true
        model.remove()
        assertNull(model.state.value.attempt.error)
        assertFalse(model.state.value.attempt.submitted)
        assertEquals(listOf("Keel falló."), fake.said)
        fails = false
        model.remove()
        assertEquals(listOf("t" to false), removed)
        assertEquals(listOf("not remove", "remove"), fake.ends)
    }

    @Test
    fun `the official rates are only asked if the money changes currency`() {
        val model = record(Form(kind = TransactionKind.Transfer, account = "a", target = "card", date = DAY))
        assertEquals(emptyList<String>(), dates)
        model.edit { copy(target = "usd") }
        model.edit { copy(amount = "5") }
        model.edit { copy(date = "2027-03-11") }
        assertEquals(listOf(DAY, "2027-03-11"), dates)
    }

    @Test
    fun `one already recorded is looked for by pages, and starts over the next time`() {
        val asked = mutableListOf<Pair<String, String?>>()
        val model = PickerViewModel(fake.tools) { filter, before ->
            asked += filter.text to before
            if (fails) throw ApiError("offline", "Sin conexión.")
            TransactionPage(listOf(asTransaction(input(before ?: "first"))), "next".takeIf { before == null })
        }
        fails = true
        fake.scope.launch { model.look(Filter()) }
        assertEquals("Sin conexión.", model.found.value.error)
        fails = false
        model.retry()
        assertNull(model.found.value.error)
        model.more(Filter(), "next")
        assertEquals(listOf("first", "next"), model.found.value.page?.transactions?.map { it.id })
        assertEquals(listOf("" to null, "" to null, "" to "next"), asked)
        model.forget()
        assertNull(model.found.value.page)
    }

    @Test
    fun `only what left an account in that currency can be chosen`() {
        val list = listOf(asTransaction(input("a")), asTransaction(input("card").copy(accountId = "card")), asTransaction(input("usd").copy(accountId = "usd")))
        fun ids(cards: Boolean) = choosable(list, accounts.value!!, TransactionKind.Expense, Currency.COP, cards).map { it.id }
        assertEquals(listOf("a"), ids(cards = false))
        assertEquals(listOf("a", "card"), ids(cards = true))
    }
}
