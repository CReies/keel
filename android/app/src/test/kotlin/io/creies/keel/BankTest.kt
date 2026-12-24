package io.creies.keel

import io.creies.keel.api.Account
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Currency
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.bank.BankApp
import io.creies.keel.bank.Desk
import io.creies.keel.bank.Inbox
import io.creies.keel.bank.Movement
import io.creies.keel.bank.Told
import io.creies.keel.bank.accountOf
import io.creies.keel.bank.centsOf
import io.creies.keel.bank.formOf
import io.creies.keel.bank.readNotice
import io.creies.keel.bank.tidyPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every text is made up. Only the shape of the RappiCard one comes from a real notification. */
class BankTest {
    private val paid = "Tu compra en MADE UP STORE por $ 12.345,67 fue exitosa. Consulta los detalles de tu compra en tus transacciones."
    private fun rappi(text: String, title: String = "RappiCard | Compra exitosa") = readNotice(BankApp.Rappi, title, text)
    private fun nu(text: String, title: String = "Nu") = readNotice(BankApp.Nu, title, text)
    private fun moved(t: Told): Movement = (t as? Told.Moved)?.movement ?: throw AssertionError("Not understood: $t")

    @Test
    fun `reads a purchase of RappiCard`() {
        assertEquals(Movement(TransactionKind.Expense, false, 12_345_67, Currency.COP, "MADE UP STORE", "RappiCard"), moved(rappi(paid)))
    }

    @Test
    fun `reads other ways of saying it`() {
        assertEquals("CAFE LUNA" to 45_900_00L, moved(nu("Compraste $45.900 en CAFE LUNA con tu tarjeta de crédito.")).let { it.place to it.amount })
        assertEquals("Nu crédito", moved(nu("Compraste $45.900 en CAFE LUNA con tu tarjeta de crédito.")).source)
        assertEquals("TIENDA.NET", moved(nu("Tu compra por $ 1.250.000 en TIENDA.NET fue aprobada")).place)
        assertEquals("Ana Example", moved(nu("Enviaste $ 50.000 a Ana Example desde tu cuenta")).place)
        assertEquals(TransactionKind.Income, moved(nu("Recibiste $ 80.000 de Ana Example.")).kind)
        assertEquals(TransactionKind.Income, moved(nu("Ana Example te envió $ 80.000")).kind)
        assertTrue(moved(nu("Recibiste una devolución de $ 20.000 en CAFE LUNA")).refund)
        assertEquals(Currency.USD to 5_99L, moved(nu("Tu compra en GAME SHOP por US$ 5,99 fue aprobada")).let { it.currency to it.amount })
    }

    @Test
    fun `leaves out what did not happen and the advertising`() {
        for (t in listOf(
            "Tu compra en CAFE LUNA por $ 45.900 fue rechazada", "Tu compra en CAFE LUNA por $ 45.900 no fue exitosa", "Tu código para la compra por $ 45.900 es 123456",
            "Aprovecha: 20 % de descuento en tu compra por $ 45.900", "Tu factura por $ 45.900 vence mañana", "Hola, ya puedes ver tu extracto",
        )) assertEquals(t, Told.Nothing, nu(t))
        assertEquals(Told.Nothing, rappi("Tu compra en CAFE LUNA por $ 45.900 va en camino", title = "Rappi"))
        // The name of a shop is not what the bank says.
        assertEquals("LA OFERTA", moved(nu("Tu compra en LA OFERTA por $ 3.000 fue aprobada")).place)
    }

    @Test
    fun `asks about what it does not understand, and about paying the card`() {
        assertEquals(80_000_00L, (nu("Tu movimiento de $ 80.000 ya se ve en la app") as Told.Unclear).amount)
        assertTrue(nu("Recibimos tu pago de tu tarjeta de crédito por $ 300.000") is Told.Unclear)
    }

    @Test
    fun `reads amounts with any mark`() {
        assertEquals(listOf(12_345_67L, 12_345_67, 1_250_000_00, 45_900_00, 45_900_00, 7_50, 900_00), listOf("12.345,67", "12,345.67", "1.250.000", "45,900", "45.900.", "7,5", "900").map(::centsOf))
        assertNull(centsOf("0"))
        assertEquals("Made Up Store", tidyPlace("MADE  UP STORE*"))
        assertEquals("iShop", tidyPlace("iShop"))
    }

    private var kept: Desk? = null
    private fun inbox() = Inbox({ kept }, { kept = it })
    private fun Inbox.open() = load().notices.filter { !it.done }

    @Test
    fun `each notification waits once, also after closing the app`() {
        val inbox = inbox()
        assertNotNull(inbox.add("key", BankApp.Rappi, "RappiCard", paid, 1_000))
        assertNull("The same one", inbox.add("key", BankApp.Rappi, "RappiCard", paid, 1_000))
        assertNull("Posted again", inbox.add("key", BankApp.Rappi, "RappiCard", paid, 5_000))
        assertNotNull("Another purchase", inbox.add("other", BankApp.Rappi, "RappiCard", paid, 5_000))
        assertNotNull("Another one much later", inbox.add("key", BankApp.Rappi, "RappiCard", paid, 500_000))
        inbox.dismiss("key 1000")
        val again = inbox()
        assertEquals(2, again.open().size)
        assertNull("It came back after being dismissed", again.add("key", BankApp.Rappi, "RappiCard", paid, 1_000))
        val before = again.load().notices.first().transaction
        again.reopen("key 1000")
        assertNotEquals(before, again.load().notices.first().transaction)
    }

    private fun account(id: String, name: String, kind: AccountKind) = Account(id, name, kind, null, Currency.COP, false, false, 0, 0)
    private val accounts = listOf(account("a", "Wallet", AccountKind.Bank), account("b", "Nu", AccountKind.Bank), account("c", "Nu card", AccountKind.Card), account("d", "My Rappi", AccountKind.Card))

    @Test
    fun `finds the account by its name and never invents one`() {
        assertEquals("d", accountOf("RappiCard", accounts, Desk())?.id)
        assertEquals("c", accountOf("Nu crédito", accounts, Desk())?.id)
        assertEquals("b", accountOf("Nu cuenta", accounts, Desk())?.id)
        assertNull("There are two", accountOf("Nu", accounts, Desk()))
        assertNull(accountOf("RappiPay", accounts, Desk()))
        assertEquals("a", accountOf("RappiPay", accounts, Desk(accounts = mapOf("RappiPay" to "a")))?.id)
    }

    @Test
    fun `remembers what was chosen for a place`() {
        val inbox = inbox()
        val first = inbox.add("key", BankApp.Rappi, "RappiCard", paid, 1_000)!!
        val form = formOf(first, accounts, inbox.load(), null)
        assertEquals(listOf("12.345,67", "d", "Made Up Store", null), listOf(form.amount, form.account, form.description, form.category))
        inbox.settle(first.id, TransactionInput(id = first.transaction, date = "2027-03-01", kind = TransactionKind.Expense, accountId = "a", amount = 12_345_67, categoryId = "games", description = "Games"))
        val second = inbox.add("key", BankApp.Rappi, "RappiCard", paid.replace("12.345,67", "9.000"), 900_000)!!
        val next = formOf(second, accounts, inbox.load(), null)
        assertEquals(listOf("9.000", "a", "Games", "games"), listOf(next.amount, next.account, next.description, next.category))
        assertEquals(1, inbox.open().size)
    }
}
