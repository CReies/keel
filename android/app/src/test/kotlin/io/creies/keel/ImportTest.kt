package io.creies.keel

import io.creies.keel.api.AmountColumns
import io.creies.keel.settings.inTree
import io.creies.keel.offline.asTransaction
import io.creies.keel.api.TransactionKind
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.Category
import io.creies.keel.accounts.balanceOf
import io.creies.keel.accounts.amountIn
import io.creies.keel.api.AssistantStatus
import io.creies.keel.api.CategoryKind
import io.creies.keel.api.ChosenCategory
import io.creies.keel.api.CsvOptions
import io.creies.keel.api.DateFormat
import io.creies.keel.api.DecimalMark
import io.creies.keel.api.Filter
import io.creies.keel.api.FoundCategory
import io.creies.keel.api.FoundChild
import io.creies.keel.api.KeyState
import io.creies.keel.api.KnownModel
import io.creies.keel.api.ModelPrice
import io.creies.keel.api.ParsedCsv
import io.creies.keel.api.Product
import io.creies.keel.api.Provider
import io.creies.keel.api.Statement
import io.creies.keel.api.StatementRow
import io.creies.keel.api.Target
import io.creies.keel.api.AssistantInput
import io.creies.keel.api.deviceOf
import io.creies.keel.api.exportPath
import io.creies.keel.api.json
import io.creies.keel.banker.SetupReading
import io.creies.keel.banker.formOf
import io.creies.keel.banker.originOf
import io.creies.keel.importing.NamedFile
import io.creies.keel.importing.choose
import io.creies.keel.importing.decode
import io.creies.keel.importing.isCashew
import io.creies.keel.importing.openingFor
import io.creies.keel.importing.readingFor
import io.creies.keel.importing.sort
import io.creies.keel.settings.megabytes
import io.creies.keel.shared.parseUsd
import io.creies.keel.shared.usdInput
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What comes in from files, and what is set up. */
class ImportTest {
    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            names.forEach {
                z.putNextEntry(ZipEntry(it))
                z.write("x".toByteArray())
                z.closeEntry()
            }
        }
    }.toByteArray()

    @Test
    fun `each file is told by what it is`() {
        val s = sort(
            listOf(
                NamedFile("all.ZIP", zip("2026/one.pdf", "two.PDF", "note.txt")), NamedFile("history.zip", zip("metadata.json", "db.sqlite")), NamedFile("empty.zip", zip("a.txt")),
                NamedFile("broken.zip", "nothing".toByteArray()), NamedFile("bank.csv", "a,b".toByteArray()), NamedFile("three.pdf", ByteArray(1)), NamedFile("photo.jpg", ByteArray(1)),
            ),
        )
        assertEquals("history.zip", s.actual?.name)
        assertEquals(listOf("one.pdf", "two.PDF", "three.pdf"), s.pdfs.map { it.name })
        assertEquals(listOf("bank.csv" to "a,b"), s.csv.map { it.name to it.text })
        assertEquals(listOf("empty.zip", "broken.zip", "photo.jpg"), s.unrecognized)
    }

    @Test
    fun `text is read in both encodings the banks use`() {
        assertEquals("Descripción", decode("Descripción".toByteArray()))
        assertEquals("Descripción", decode("Descripción".toByteArray(charset("windows-1252"))))
        assertEquals("a", decode("\ufeffa".toByteArray()))
    }

    @Test
    fun `the file of Cashew is told by its columns`() {
        assertTrue(isCashew("account,amount,category name,subcategory name,color\nx"))
        assertFalse(isCashew("date,amount\ncategory name,subcategory name"))
    }

    @Test
    fun `a new account starts so that its first statement matches`() {
        val s = Statement(Product.Nequi, "2026-11-01", "2026-11-30", 50_000, listOf(StatementRow("2026-11-05", "Shop", -20_000), StatementRow("2026-11-09", "Pay", 30_000)), 5_000)
        assertEquals(35_000L to "2026-10-31", openingFor(s))
        assertEquals(45_000L to "2026-11-30", openingFor(s.copy(rows = emptyList())))
    }

    @Test
    fun `the columns of a CSV and the destinations have the shape of the API`() {
        val o = CsvOptions(";", 1, 0, null, AmountColumns.Split(2, 3), null, DateFormat.Dmy, DecimalMark.Comma)
        assertEquals(
            """{"separator":";","skip":1,"date":0,"description":null,"amount":{"layout":"split","outflow":2,"inflow":3},"balance":null,"date_format":"dmy","decimal":"comma"}""",
            json.encodeToString(CsvOptions.serializer(), o),
        )
        assertEquals("""{"action":"skip"}""", json.encodeToString(Target.serializer(), Target.Skip))
        val d = ParsedCsv(emptyList(), emptyList(), o, null, listOf(StatementRow("2026-11-09", "b", 1), StatementRow("2026-11-05", "a", 2)), emptyList(), 700)
        assertEquals(listOf("2026-11-09" to 700L), readingFor(d, "x").cutoffs.map { it.to to it.balance })
        // The nature is only sent when the row had one.
        assertEquals("""{"date":"2026-11-09","description":"b","amount":1}""", json.encodeToString(StatementRow.serializer(), d.rows[0]))
    }

    @Test
    fun `what is exported is what the filters show`() {
        assertEquals("/transactions/export", exportPath(Filter()))
        assertEquals("/transactions/export?text=caf%C3%A9%20%26%20t%C3%A9&account_id=a", exportPath(Filter(text = " café & té ", account = "a")))
    }

    @Test
    fun `the subcategories that are missing begin chosen and the main ones do not`() {
        val found = listOf(
            FoundCategory("Home", CategoryKind.Expense, true, children = listOf(FoundChild("Light", false), FoundChild("Water", true), FoundChild("Gas", false))),
            FoundCategory("Travel", CategoryKind.Expense, false, children = emptyList()),
        )
        assertEquals(listOf(ChosenCategory("Home", CategoryKind.Expense, listOf("Light", "Gas"))), choose(found, emptySet()))
        val gas = "Expense\u0000Home\u0000Gas"
        assertEquals(emptyList<ChosenCategory>(), choose(found, setOf(gas, "Expense\u0000Home\u0000Light")))
        assertEquals(listOf("Home", "Travel"), choose(found, setOf(gas, "Expense\u0000Travel\u0000")).map { it.name })
    }

    @Test
    fun `a debt is typed as positive and each account sees its side`() {
        assertEquals(listOf(-150_000L, 150_000L, -5_000L), listOf(balanceOf("1.500", owes = true), balanceOf("1.500", owes = false), balanceOf("-50", owes = false)))
        assertNull(balanceOf("", owes = true))
        val m = asTransaction(TransactionInput(id = "t", date = "2026-11-05", kind = TransactionKind.Transfer, accountId = "a", toAccountId = "b", amount = 9_000))
        assertEquals(listOf(-9_000L, 9_000L, 0L), listOf("a", "b", "c").map { amountIn(m, it) })
    }

    @Test
    fun `this phone is found among the devices`() {
        // The one of "abc", as anyone can check.
        assertEquals("ba7816bf8f01cfea", deviceOf("abc"))
    }

    @Test
    fun `each main category is followed by the ones inside`() {
        fun c(id: String, parent: String? = null) = Category(id, id, CategoryKind.Expense, parent, archived = false, system = false)
        assertEquals(listOf("home", "light", "gas", "trips"), inTree(listOf(c("light", "home"), c("home"), c("trips"), c("gas", "home"))).map { it.id })
    }

    @Test
    fun `dollars go back and forth without losing a millionth`() {
        for ((text, micros) in listOf("5" to 5_000_000L, "0,10" to 100_000L, "0,0045" to 4_500L, "12,5" to 12_500_000L)) {
            assertEquals(micros, parseUsd(text))
            assertEquals(micros, parseUsd(usdInput(micros)))
        }
        assertEquals(listOf("0,10", "5"), listOf(100_000L, 5_000_000L).map(::usdInput))
        for (bad in listOf("", "-1", "1.000,5", "a", "0,1234567")) assertNull(parseUsd(bad))
        assertEquals(listOf("12,3 MB", "1 MB"), listOf(12_345_678L, 1_000_000L).map(::megabytes))
    }

    @Test
    fun `a key is only good for the service it was given for`() {
        val price = ModelPrice(1_000_000, 100_000, 5_000_000)
        val models = listOf(KnownModel(Provider.OpenAi, "https://api.openai.com/v1", "one", price), KnownModel(Provider.Anthropic, "https://api.anthropic.com/v1", "two", price.copy(input = 2_000_000)))
        val status = AssistantStatus(null, ready = false, listens = false, spent = 0, stopped = false, models = models)
        val form = formOf(status).copy(accepted = true)
        assertNotNull(SetupReading(form, "", "", null).keyError)
        val first = SetupReading(form, " key ", "", null)
        assertTrue(first.isReady)
        assertEquals("key", first.input().key)
        // Without a new one it is not sent, and the saved one stays.
        assertFalse("\"key\"" in json.encodeToString(AssistantInput.serializer(), SetupReading(form, "", "", null).input()))
        val saved = io.creies.keel.api.AssistantSettings(Provider.OpenAi, "https://api.openai.com/v1", "one", KeyState.Saved, true, price, null, 5_000_000)
        assertTrue(SetupReading(form, "", "", saved).isReady)
        val other = form.withProvider(Provider.Anthropic, models)
        assertEquals("two" to "2", other.model to other.input)
        assertNotNull(SetupReading(other, "", "", saved).keyError)
        assertNotNull(SetupReading(other, "key", "", saved).voiceKeyError)
        assertEquals("https://a.example:8443", originOf("https://a.example:8443/v1"))
        assertEquals("", originOf("not an address"))
    }
}
