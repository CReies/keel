package io.creies.keel.loans

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.LoanMoney
import io.creies.keel.loans.domain.LoanMovement
import io.creies.keel.loans.domain.LoanMovementKind
import io.creies.keel.loans.domain.LoanPayment
import io.creies.keel.loans.domain.NewLoan
import io.creies.keel.loans.domain.Source
import io.creies.keel.loans.ui.EditLoanViewModel
import io.creies.keel.loans.ui.LoanInterestViewModel
import io.creies.keel.loans.ui.LoanViewModel
import io.creies.keel.loans.ui.PayLoanViewModel
import io.creies.keel.navigation.Place
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.account
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoanViewModelsTest {
    @get:Rule
    val fake = FakeTools()
    private val owed = Loan("l", 2, "Ana", LoanDirection.Borrowed, Currency.COP, archived = false, owed = 100_00, repaid = 0, interest = 0, movements = emptyList(), untouched = true)
    private val loans = MutableStateFlow<List<Loan>?>(listOf(owed))
    private val accounts = MutableStateFlow(listOf(account("a")))

    @Test
    fun `a new loan says where the money went, unless it is from before`() {
        val sent = mutableListOf<NewLoan>()
        val model = EditLoanViewModel(Place.EditLoan("n", isNew = true, 0), loans, accounts, fake.tools, null, { sent += it }, { _, _ -> error("not new") })
        model.save()
        assertTrue(sent.isEmpty())
        model.edit { copy(name = " Eva ", amount = "50") }
        model.save()
        model.edit { copy(money = money.copy(source = Source.None)) }
        model.save()
        assertEquals(listOf("Eva" to 50_00L, "Eva" to 50_00L), sent.map { it.name to it.amount })
        assertEquals("a", (sent[0].money as LoanMoney.New).accountId)
        assertNull(sent[1].money)
    }

    @Test
    fun `an edited loan goes with its version of now`() {
        val sent = mutableListOf<LoanEdit>()
        val model = EditLoanViewModel(Place.EditLoan("l", isNew = false, 0), loans, accounts, fake.tools, null, { error("new") }, { _, d -> sent += d })
        loans.value = listOf(owed.copy(version = 3))
        model.edit { copy(annual = "9,5") }
        model.save()
        assertEquals(listOf(LoanEdit(3, "Ana", "9.5", null, archived = false)), sent)
        model.edit { copy(installment = "x") }
        model.save()
        assertEquals(1, sent.size)
        model.edit { copy(installment = "35") }
        model.save()
        model.edit { copy(installment = "") }
        model.save()
        assertEquals(listOf(null, 35_00L, 0L), sent.map { it.installment })
    }

    @Test
    fun `if Keel has one alike it is asked whether it is another, and the same payment is not sent twice`() {
        val sent = mutableListOf<LoanPayment>()
        val model = PayLoanViewModel(owed, loans, accounts, fake.tools, null) { _, d ->
            sent += d
            if (!(d.money as LoanMoney.New).repeated) throw ApiError("loan_money_recorded", "Ya hay uno igual.")
        }
        fake.watch(model.submit)
        model.edit { copy(amount = "30", interest = "10") }
        assertEquals(80_00L, model.state.value.read.left)
        assertFalse(model.state.value.form.isRepeated)
        model.save()
        assertTrue(model.state.value.form.isRepeated)
        model.edit { copy(money = money.copy(repeated = true)) }
        model.save()
        assertEquals(listOf("Saved"), fake.ends)
        assertEquals(1, sent.map { it.interestId to (it.money as LoanMoney.New).transactionId }.distinct().size)
    }

    @Test
    fun `the interest starts with what it was, and empty takes it away`() {
        val sent = mutableListOf<Long>()
        val payment = LoanMovement("t", "2027-01-01", LoanMovementKind.Payment, amount = 30_00, interest = 10_00, accountId = "a")
        val model = LoanInterestViewModel(Place.LoanInterest("l", "t", 0), payment, fake.tools, null) { _, _, interest, _ -> sent += interest }
        assertEquals("10", model.state.value.form.text)
        model.edit { copy(text = "x") }
        model.save()
        model.edit { copy(text = "") }
        model.save()
        assertEquals(listOf(0L), sent)
    }

    @Test
    fun `each payment is taken away on its own`() {
        val answer = CompletableDeferred<Unit>()
        val model = LoanViewModel(fake.tools, { _, _ -> }, {}, { _, _ -> answer.await() })
        model.forget(owed, "one")
        val state = model.state.value
        assertEquals(listOf(false, true, true), listOf(state.can("one"), state.can("two"), state.can("archive", "delete")))
        answer.complete(Unit)
        assertTrue(model.state.value.can("one"))
    }
}
