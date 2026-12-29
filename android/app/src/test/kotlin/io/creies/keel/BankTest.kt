package io.creies.keel

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.bank.data.Inbox
import io.creies.keel.bank.data.InstalledApp
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.bank.domain.BankForm
import io.creies.keel.bank.domain.Concept
import io.creies.keel.bank.domain.Desk
import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.domain.MemoryChange
import io.creies.keel.bank.domain.Movement
import io.creies.keel.bank.domain.Notice
import io.creies.keel.bank.domain.Outcome
import io.creies.keel.bank.domain.Product
import io.creies.keel.bank.domain.Rule
import io.creies.keel.bank.domain.RuleForm
import io.creies.keel.bank.domain.Told
import io.creies.keel.bank.domain.about
import io.creies.keel.bank.domain.accountOf
import io.creies.keel.bank.domain.automaticOf
import io.creies.keel.bank.domain.centsOf
import io.creies.keel.bank.domain.formOf
import io.creies.keel.bank.domain.names
import io.creies.keel.bank.domain.newBank
import io.creies.keel.bank.domain.of
import io.creies.keel.bank.domain.on
import io.creies.keel.bank.domain.outcomeOf
import io.creies.keel.bank.domain.readNotice
import io.creies.keel.bank.domain.tidyPlace
import io.creies.keel.bank.ui.called
import io.creies.keel.banker.domain.Proposal
import io.creies.keel.banker.domain.ProposalStatus
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.json
import io.creies.keel.navigation.now
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.Split
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
        assertEquals("d", accountOf("RappiCard", accounts, Memory())?.id)
        assertEquals("c", accountOf("Nu crédito", accounts, Memory())?.id)
        assertEquals("b", accountOf("Nu cuenta", accounts, Memory())?.id)
        assertNull("There are two", accountOf("Nu", accounts, Memory()))
        assertNull(accountOf("RappiPay", accounts, Memory()))
        assertEquals("a", accountOf("RappiPay", accounts, Memory(products = listOf(Product("RappiPay", "a"))))?.id)
    }

    private val co = BankApp("made.up.bank", "Co-op", listOf(Rule(listOf("crédito"), "Co-op crédito")))

    @Test
    fun `reads any other app with its rules`() {
        fun told(text: String, app: BankApp = co) = readNotice(app, "Aviso", text)
        assertEquals("Co-op crédito", moved(told("Compraste $ 9.000 en CAFE LUNA con tu tarjeta de CREDITO.")).source)
        assertEquals("What fits in no rule is of the app", "Co-op", moved(told("Compraste $ 9.000 en CAFE LUNA.")).source)
        assertEquals("The name of a shop is not a rule", "Co-op", moved(told("Compraste $ 9.000 en CREDITO FACIL.")).source)
        val strict = co.copy(ignoresRest = true)
        assertEquals(Told.Nothing, told("Compraste $ 9.000 en CAFE LUNA.", strict))
        assertEquals("Co-op crédito", moved(told("Compraste $ 9.000 en CAFE LUNA a crédito.", strict)).source)
        assertFalse("Only from the beginning of a word", Rule(listOf("nu"), "x").isIn("Menu del día"))
        assertFalse(Rule(listOf(" "), "x").isIn("Menu del día"))
    }

    @Test
    fun `only the chosen apps are read`() {
        val banks = BankApp.Known.map { if (it == BankApp.Nu) it.copy(reads = false) else it } + co
        assertEquals(listOf(null, BankApp.Rappi, co, null), listOf(BankApp.Nu.id, BankApp.Rappi.id, co.id, "made.up.other").map(banks::of))
        assertEquals("Rappi y Co-op", banks.names())
        assertEquals("Nu e Itaú", listOf(BankApp.Nu, BankApp("i", "Itaú")).names())
        assertEquals("tus bancos", emptyList<BankApp>().names())
    }

    @Test
    fun `the rules of an app keep the name of what they already had`() {
        val memory = Memory(products = listOf(Product("Co-op crédito", "c")))
        val form = formOf(co, accounts, memory)
        assertEquals(BankForm(listOf(RuleForm("crédito", "c", "Co-op crédito")), ignoresRest = false, rest = null), form)
        val more = form.copy(rules = listOf(form.rules.single().copy(words = "tarjeta, cupo")) + RuleForm("crédito, ,crédito") + RuleForm("ahorros"))
        assertEquals(
            listOf(Rule(listOf("tarjeta", "cupo"), "Co-op crédito"), Rule(listOf("crédito"), "Co-op crédito 2"), Rule(listOf("ahorros"), "Co-op ahorros")),
            more.on(co, BankApp.Known + co).rules,
        )
        assertFalse(form.copy(rules = listOf(RuleForm(" , "))).isReady)
        assertFalse("It would read nothing", BankForm(emptyList(), ignoresRest = true, rest = null).isReady)
        assertEquals(listOf("Nu 2", "Other"), listOf("nu", "Other").map { newBank("x", it, BankApp.Known).label }.map { it.replaceFirstChar(Char::uppercase) })
    }

    @Test
    fun `finds the apps by their name`() {
        val apps = listOf(InstalledApp("a", "Itaú"), InstalledApp("b", "Music"))
        assertEquals(listOf("a"), apps.called(" itau").map { it.id })
        assertEquals(apps, apps.called(" "))
    }

    @Test
    fun `what waits is read with the new rules`() {
        val inbox = inbox()
        val text = "Compraste $ 9.000 en CAFE LUNA a crédito."
        val n = inbox.add("key", co.copy(rules = emptyList()), "Aviso", text, 1_000)!!
        val other = inbox.add("other", co.copy(rules = emptyList()), "Aviso", "Compraste $ 7.000 en CAFE LUNA.", 1_000)!!
        inbox.match("Co-op crédito", "c")
        inbox.reread(co.copy(ignoresRest = true))
        assertEquals("c", accountOf(inbox.find(n.id)!!.movement!!.source, accounts, inbox.load().memory)?.id)
        assertEquals("What would now be ignored still waits", "Co-op", inbox.find(other.id)!!.movement!!.source)
        assertEquals("Keel is told", listOf(Product("Co-op crédito", "c")), inbox.load().unsent.products)
    }

    @Test
    fun `the notifications kept before the apps could be chosen are still there`() {
        val old = """{"notices":[{"id":"key 1","transaction":"t","app":"Rappi","title":"RappiCard","text":"$paid","at":1,"done":false,"saved":null,"conversation":null}],"memory":{"concepts":[],"products":[{"name":"RappiCard","account_id":"a"}]}}"""
        val desk = json.decodeFromString(Desk.serializer(), old)
        assertEquals(BankApp.Rappi, desk.notices.single().app)
        assertEquals("RappiCard", desk.notices.single().movement?.source)
        assertEquals("a", desk.memory.account("RappiCard"))
        assertEquals("And from now on with their rules", desk, json.decodeFromString(Desk.serializer(), json.encodeToString(Desk.serializer(), desk)))
    }

    private val games = Category("games", "Games", CategoryKind.Expense, null, false, false)
    private fun bought(id: String, amount: Long = 12_345_67, account: String = "a", date: String = "2027-03-01") =
        TransactionInput(id = id, date = date, kind = TransactionKind.Expense, accountId = account, amount = amount, categoryId = "games", description = "Game mods")

    /** 2027-03-15 at 10:00 in Bogotá. */
    private val noon = 1_805_122_800_000

    @Test
    fun `asks the first time and records the next ones alone`() {
        val inbox = inbox()
        val first = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!
        fun auto(n: Notice, list: List<Account> = accounts, categories: List<Category> = listOf(games), recorded: List<TransactionInput> = emptyList()) =
            automaticOf(n, list, categories, inbox.load().memory, recorded.map(::asTransaction))
        assertNull("Nobody explained it", auto(first))
        val form = formOf(first, accounts, Memory(), null)
        assertEquals(listOf("12.345,67", "d", "Made Up Store", null), listOf(form.amount, form.account, form.description, form.category))

        assertEquals(Concept("MADE UP STORE", TransactionKind.Expense, "Game mods", "games"), inbox.settle(first.id, bought(first.transaction)))
        val second = inbox.add("key", BankApp.Rappi, "RappiCard", paid.replace("12.345,67", "9.000").replace("MADE UP STORE", "Made Up Store"), noon + 900_000)!!
        val saved = auto(second)!!
        assertEquals(listOf(second.transaction, "a", 9_000_00L, "Game mods", "games", "2027-03-15"), listOf(saved.id, saved.accountId, saved.amount, saved.description, saved.categoryId, saved.date))

        assertNull("Already recorded today", auto(second, recorded = listOf(bought("other", 9_000_00, date = "2027-03-15"))))
        assertNotNull("The same price another day", auto(second, recorded = listOf(bought("other", 9_000_00, date = "2027-03-14"))))
        assertNull("The category was archived", auto(second, categories = listOf(games.copy(archived = true))))
        assertNull("The account was archived", auto(second, list = accounts.map { it.copy(archived = true) }))
        assertNull("The day was already reconciled", auto(second, list = accounts.map { it.copy(closedUntil = "2027-03-15") }))
        val back = inbox.add("back", BankApp.Rappi, "RappiCard", "Recibiste una devolución de $ 9.000 en MADE UP STORE", noon)!!
        assertNull("A refund", auto(back))
        val dollars = inbox.add("usd", BankApp.Rappi, "RappiCard", "Tu compra en MADE UP STORE por US$ 5,99 fue exitosa", noon)!!
        assertNull("Another currency", auto(dollars))
        inbox.setAutomatic(inbox.load().memory.concepts.single(), false)
        assertNull("The user prefers to be asked", auto(second))
        assertEquals("Still by hand, but filled in", "Game mods", formOf(second, accounts, inbox.load().memory, null).description)
        inbox.settle(second.id, bought(second.transaction, 9_000_00))
        assertFalse("Confirming it by hand does not turn it on again", inbox.load().memory.concepts.single().automatic)
    }

    @Test
    fun `undoing it asks again`() {
        val inbox = inbox()
        val n = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!
        inbox.settle(n.id, bought(n.transaction))
        inbox.reopen(n.id)
        val again = inbox.open().single()
        assertNull(again.saved)
        assertNotEquals(n.transaction, again.transaction)
        assertEquals(emptyList<Concept>(), inbox.load().memory.concepts)
        assertEquals(listOf("MADE UP STORE"), inbox.load().unsent.forgotten.map { it.place })
    }

    @Test
    fun `a transfer or a divided expense teach nothing about the place`() {
        val inbox = inbox()
        val n = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!
        assertNull(inbox.settle(n.id, bought(n.transaction).copy(kind = TransactionKind.Transfer, toAccountId = "b", categoryId = null)))
        assertEquals(Memory(), inbox.load().memory)
        assertNull(inbox.settle(n.id, bought(n.transaction).copy(splits = listOf(Split("games", 12_345_67)))))
        assertEquals(Memory(products = listOf(Product("RappiCard", "a"))), inbox.load().memory)
    }

    @Test
    fun `tells Keel what it learned and keeps what changes meanwhile`() = runBlocking {
        val inbox = inbox()
        val n = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!
        inbox.settle(n.id, bought(n.transaction))
        val mine = inbox.load().memory.concepts.single()
        val theirs = Concept("CAFE LUNA", TransactionKind.Expense, "Coffee")
        assertThrows(ApiError::class.java) { runBlocking { inbox.sync { throw ApiError(ErrorDetail("internal")) } } }
        assertEquals("It is sent later", listOf(mine), inbox.load().unsent.concepts)
        inbox.sync { sent ->
            assertEquals(listOf(mine), sent.concepts)
            inbox.setAutomatic(mine, false)
            Memory(sent.concepts + theirs, sent.products)
        }
        assertEquals(setOf(theirs, mine.copy(automatic = false)), inbox.load().memory.concepts.toSet())
        assertEquals(MemoryChange(listOf(mine.copy(automatic = false))), inbox.load().unsent)
        inbox.sync { inbox.forgetAll(); Memory(listOf(theirs)) }
        assertEquals("It came back after logging out", Memory(), inbox.load().memory)
    }

    @Test
    fun `learns from the conversation with the Banker`() {
        val inbox = inbox()
        val id = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!.id
        inbox.link(id, "chat")
        fun now() = inbox.find(id)!!
        fun proposal(id: String, status: ProposalStatus, d: TransactionInput = bought(id), changes: Boolean = false) = Proposal(id, status, d, changes)
        assertNull(outcomeOf(now(), listOf(proposal("p1", ProposalStatus.Open))))
        val confirmed = listOf(proposal("p0", ProposalStatus.Confirmed, bought("p0", 500_00)), proposal("p1", ProposalStatus.Confirmed))
        assertEquals("The one with its amount", Outcome.Recorded(bought("p1")), outcomeOf(now(), confirmed))
        inbox.settle(id, bought("p1"))
        assertNull("Only once", outcomeOf(now(), confirmed))
        val better = bought("p2").copy(description = "Mods")
        assertEquals(Outcome.Recorded(better), outcomeOf(now(), listOf(proposal("p1", ProposalStatus.Replaced), proposal("p2", ProposalStatus.Confirmed, better, true))))
        assertEquals(Outcome.Reopened, outcomeOf(now(), listOf(proposal("p1", ProposalStatus.Undone))))
        inbox.dismiss(id)
        assertNull("Dismissed", outcomeOf(now(), confirmed))
    }

    @Test
    fun `tells the Banker only what it needs`() {
        val inbox = inbox()
        val n = inbox.add("key", BankApp.Rappi, "RappiCard", paid, noon)!!
        assertEquals("Aviso de RappiCard: MADE UP STORE\nGasto de 12.345,67 COP, el 2027-03-15. Cuenta: My Rappi.\nEsto fue: Game mods", about(n, accounts.last(), "Game mods"))
    }
}
