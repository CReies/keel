package io.creies.keel.accounts

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.Closing
import io.creies.keel.accounts.domain.NewAccount
import io.creies.keel.accounts.domain.Reconciliation
import io.creies.keel.accounts.ui.AccountWriter
import io.creies.keel.accounts.ui.EditAccountViewModel
import io.creies.keel.accounts.ui.Ending
import io.creies.keel.accounts.ui.Question
import io.creies.keel.accounts.ui.ReconcileViewModel
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.Place
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.input
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val DAY = "2027-03-10"

class AccountViewModelsTest {
    @get:Rule
    val fake = FakeTools()
    private val accounts = MutableStateFlow<List<Account>?>(listOf(account("a", gmf = true), account("card", kind = AccountKind.Card)))
    private val changes = MutableStateFlow(0)

    private val asked = mutableListOf<Question>()
    private var compare: (Question) -> Reconciliation = { Reconciliation(100_00, it.balance?.minus(100_00), emptyList(), emptyList(), emptyList()) }
    private var unverified: () -> TransactionPage = { TransactionPage(emptyList()) }

    private fun reconcile(id: String = "a", draft: String? = null) = ReconcileViewModel(
        accounts, id, fake.link, changes, draft,
        compare = {
            asked += it
            compare(it)
        },
        askUnverified = { unverified() }, onFailure = { fake.failures += it.code },
    )

    private fun watched(id: String = "a") = reconcile(id).also { model -> fake.scope.launch { model.watch() } }

    @Test
    fun `it compares when the typing stops, and says when it matches`() {
        val model = watched()
        model.setDate(DAY)
        fake.advanceUntilIdle()
        for (text in listOf("1", "10", "100")) model.type(text)
        assertTrue(model.state.value.isComparing)
        assertFalse(model.state.value.matches)
        fake.advanceUntilIdle()
        assertTrue(model.state.value.matches)
        assertEquals(listOf(null, 100_00L), asked.filter { it.date == DAY }.map { it.balance })
    }

    @Test
    fun `it is asked again when something changes, but not without a connection`() {
        val model = watched()
        fake.link.value = fake.link.value.copy(online = false)
        changes.value++
        assertEquals(1, asked.size)
        fake.link.value = fake.link.value.copy(online = true)
        assertEquals(2, asked.size)
        model.retry()
        assertEquals(3, asked.size)
    }

    @Test
    fun `what is owed is typed as positive, also when an old date is reviewed`() {
        val model = watched("card")
        model.type("50")
        assertEquals(-50_00L, model.state.value.question.balance)
        model.review(Closing(DAY, balance = -70_00, change = 1))
        assertEquals("70" to DAY, model.state.value.form.let { it.text to it.date })
        assertEquals("70", reconcile("card", model.draft()).state.value.form.text)
    }

    @Test
    fun `if it could not be compared even once it says why`() {
        compare = { throw ApiError("no_session", "Entra otra vez.") }
        val model = watched()
        assertEquals("Entra otra vez.", model.state.value.error)
        assertEquals(listOf("no_session"), fake.failures)
    }

    @Test
    fun `a failed comparison replaces the previous verdict until it is tried again`() {
        val model = watched()
        val success = compare
        model.type("100")
        fake.advanceUntilIdle()
        assertTrue(model.state.value.matches)
        compare = { throw ApiError("internal", "Keel falló.") }
        model.type("110")
        fake.advanceUntilIdle()
        assertFalse(model.state.value.isComparing)
        assertFalse(model.state.value.matches)
        assertNull(model.state.value.difference)
        assertEquals("Keel falló.", model.state.value.error)
        compare = success
        model.retry()
        fake.advanceUntilIdle()
        assertNull(model.state.value.error)
        assertEquals(10_00L, model.state.value.difference)
    }

    @Test
    fun `the unverified list reports a closed session independently of the comparison`() {
        unverified = { throw ApiError("no_session", "Entra otra vez.") }
        val model = watched()
        assertEquals(listOf("no_session"), fake.failures)
        assertEquals("Entra otra vez.", model.state.value.unverifiedError)
        assertNull(model.state.value.error)
        unverified = { TransactionPage(emptyList()) }
        model.retry()
        assertNull(model.state.value.unverifiedError)
    }

    private fun edit(isNew: Boolean, sent: MutableList<Any>, opening: Transaction? = null): EditAccountViewModel {
        val a = accounts.value!!.first()
        val writer = AccountWriter({ d -> a.also { sent += d } }, { _, name, _, gmf, archived -> a.also { sent.add(listOf(name, gmf, archived)) } }) { opening }
        val place = Place.EditAccount(if (isNew) "new" else "a", isNew, AccountKind.Wallet, 0)
        return EditAccountViewModel(place, a.takeIf { !isNew }, accounts, fake.tools, null, writer).also { fake.watch(it.submit) }
    }

    @Test
    fun `a new account starts with its balance, and only pesos pay the 4x1000`() {
        val sent = mutableListOf<Any>()
        val model = edit(isNew = true, sent)
        model.edit { copy(name = " Wallet ", balance = "x", chargesGmf = true, currency = Currency.USD, date = DAY) }
        model.save()
        model.edit { copy(balance = "-20") }
        model.save()
        assertEquals(listOf<Any>(NewAccount("new", "Wallet", AccountKind.Wallet, Currency.USD, false, -20_00, DAY)), sent)
        assertEquals(listOf("Refused", "Saved"), fake.ends)
    }

    @Test
    fun `a new platform goes on to what it holds`() {
        val model = edit(isNew = true, mutableListOf())
        model.edit { copy(name = "Broker", kind = AccountKind.Investment) }
        model.save()
        assertEquals(Ending.Holdings("new"), model.ending)
        val old = edit(isNew = false, mutableListOf())
        old.edit { copy(kind = AccountKind.Investment) }
        old.save()
        assertEquals(Ending.Leave, old.ending)
    }

    @Test
    fun `archiving saves the rest, and the initial balance opens as a transaction`() {
        val sent = mutableListOf<Any>()
        val opening = asTransaction(input("opening"))
        val model = edit(isNew = false, sent, opening)
        model.archive(accounts.value!!.first())
        assertEquals(listOf<Any>(listOf("a", true, true)), sent)
        assertEquals(Ending.Leave, model.ending)
        model.fixOpening(accounts.value!!.first())
        assertEquals(Ending.Opening(opening), model.ending)
        val empty = edit(isNew = false, sent)
        empty.fixOpening(accounts.value!!.first())
        assertEquals(Ending.Stay, empty.ending)
        assertNull(empty.state.value.attempt.error)
        assertEquals(listOf("Cuenta archivada", "Esta cuenta empezó en cero, sin saldo inicial."), fake.said)
    }
}
