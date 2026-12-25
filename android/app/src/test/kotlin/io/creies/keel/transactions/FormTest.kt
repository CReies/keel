package io.creies.keel.transactions

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.json
import io.creies.keel.transactions.domain.CardDetail
import io.creies.keel.transactions.domain.CardNature
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.Split
import io.creies.keel.transactions.domain.SplitForm
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.UsedDescription
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.domain.describe
import io.creies.keel.transactions.domain.formOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormTest {
    private val accounts = listOf(
        account("a", gmf = true), account("b"), account("card", kind = AccountKind.Card), account("usd", currency = Currency.USD),
        account("loan", kind = AccountKind.Loan), account("old").copy(archived = true),
    )
    private fun category(id: String, parent: String? = null, kind: CategoryKind = CategoryKind.Expense) = Category(id, id, kind, parent, archived = false, system = false)
    private val categories = listOf(category("daily"), category("food", "daily"), category("fun"), category("pay", kind = CategoryKind.Income))
    private val suggestions = Suggestions("b", listOf("fun", "pay"), listOf(UsedDescription("Lunch", TransactionKind.Expense, "a", "food")))
    private fun read(f: Form) = Reading(f, accounts, categories, suggestions)
    private val expense = Form(id = "t", amount = "12.500", date = "2027-03-10")

    @Test
    fun `an expense needs only the amount`() {
        assertEquals("Escribe el monto.", read(Form()).amountError)
        val r = read(expense)
        assertTrue(r.isReady)
        assertEquals(TransactionInput("t", "2027-03-10", TransactionKind.Expense, "b", amount = 12_500_00), r.input())
        assertEquals(listOf("fun", "food"), r.quick.map { it.id })
        assertEquals(listOf("a", "b", "card", "usd"), r.accounts.map { it.id })
    }

    @Test
    fun `a known description brings its category and account, without replacing what was chosen`() {
        val f = expense.describedAs("Lunch", suggestions)
        assertEquals("food" to "a", f.category to f.account)
        val chosen = expense.copy(category = "fun", account = "b").describedAs("Lunch", suggestions)
        assertEquals("fun" to "b", chosen.category to chosen.account)
    }

    @Test
    fun `the 4x1000 follows the account unless it is chosen`() {
        assertTrue(read(expense.copy(account = "a")).input().chargesGmf)
        assertFalse(read(expense.copy(account = "a", gmf = false)).input().chargesGmf)
        assertFalse(read(expense.copy(account = "a", refund = true)).input().chargesGmf)
        assertFalse(read(expense.copy(account = "usd", gmf = true)).input().chargesGmf)
    }

    @Test
    fun `a transfer never goes to its own account and asks what arrived in another currency`() {
        val f = expense.ofKind(TransactionKind.Transfer)
        assertEquals("a", read(f).target?.id)
        assertEquals("b", read(f.copy(account = "a", target = "a")).target?.id)
        val dollars = f.copy(account = "a", target = "usd")
        assertEquals("Escribe cuánto llegó.", read(dollars).toAmountError)
        assertEquals(3_12L, read(dollars.copy(toAmount = "3,12")).input().toAmount)
        assertNull(read(f).input().toAmount)
        assertTrue(read(f).accounts.any { it.id == "loan" })
    }

    @Test
    fun `the parts must add up`() {
        val f = expense.copy(splits = listOf(SplitForm("1", "food", "10.000"), SplitForm("2", null, "2.000")))
        assertEquals(500_00L, read(f).remaining)
        assertFalse(read(f).isReady)
        val whole = f.copy(splits = f.splits.dropLast(1) + SplitForm("2", null, "2.500"), refund = true)
        assertEquals(listOf(Split("food", -10_000_00), Split(null, -2_500_00)), read(whole).input().splits)
        assertEquals(-12_500_00L, read(whole).input().amount)
    }

    @Test
    fun `a purchase with a card is deferred with interest, and a payment goes to the card`() {
        val f = expense.copy(account = "card")
        assertEquals(CardDetail(CardNature.Purchase, 1, false), read(f).input().card)
        val deferred = f.copy(card = f.card.copy(installments = "6", rate = "25,5"))
        assertEquals(CardDetail(CardNature.Purchase, 6, true, "25.5"), read(deferred).input().card)
        assertEquals("Entre 1 y 120 cuotas.", read(f.copy(card = f.card.copy(installments = "0"))).installmentsError)
        val payment = expense.ofKind(TransactionKind.Transfer).copy(target = "card")
        assertEquals(CardNature.Payment, read(payment).input().card?.nature)
        assertEquals("card", read(payment).card?.id)
        assertEquals(CardNature.Refund, read(f.copy(refund = true)).input().card?.nature)
    }

    @Test
    fun `editing without touching anything sends the same`() {
        val all = listOf(
            input().copy(categoryId = "food", description = "Lunch", note = "n", tags = listOf("x", "y"), chargesGmf = true),
            input(amount = -30_05),
            input(kind = TransactionKind.Income).copy(categoryId = "pay"),
            input(kind = TransactionKind.Transfer).copy(toAccountId = "usd", toAmount = 1_50, toDate = "2027-03-12"),
            input().copy(splits = listOf(Split("food", 60_00), Split("fun", 40_00))),
            input(amount = -100_00).copy(splits = listOf(Split("food", -60_00), Split(null, -40_00))),
            input(kind = TransactionKind.Adjustment, amount = -5_00),
            input().copy(accountId = "card", card = CardDetail(CardNature.Purchase, 12, true, "28.59")),
            input().copy(accountId = "card", card = CardDetail(CardNature.Purchase, 1, true)),
            input(kind = TransactionKind.Transfer).copy(toAccountId = "card", card = CardDetail(CardNature.Payment, 1, false, null, "p")),
        )
        // It survives being kept as text while the phone uses the camera.
        for (d in all) {
            val kept = json.decodeFromString<Form>(json.encodeToString(Form.serializer(), formOf(asTransaction(d))))
            assertEquals(d, read(kept).input())
        }
    }

    @Test
    fun `describes each kind`() {
        val byId = accounts.associateBy { it.id }
        val names = categories.associateBy { it.id }
        fun line(d: TransactionInput) = describe(asTransaction(d), byId, names)
        assertEquals("food, a", line(input().copy(categoryId = "food", description = "Lunch")).detail)
        assertEquals("food (devolución)", line(input(amount = -1_00).copy(categoryId = "food")).title)
        assertEquals("a a b", line(input(kind = TransactionKind.Transfer).copy(toAccountId = "b")).account)
        assertFalse(line(input(kind = TransactionKind.Transfer).copy(toAccountId = "b")).signed)
    }
}
