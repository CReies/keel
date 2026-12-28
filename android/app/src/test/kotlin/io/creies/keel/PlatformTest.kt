package io.creies.keel

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.json
import io.creies.keel.importing.domain.ImportRecord
import io.creies.keel.importing.domain.NewIds
import io.creies.keel.importing.domain.OperationStatus
import io.creies.keel.importing.domain.ParsedStatements
import io.creies.keel.importing.domain.PlatformDraft
import io.creies.keel.importing.domain.PlatformReading
import io.creies.keel.importing.domain.PlatformResult
import io.creies.keel.importing.domain.RowStatus
import io.creies.keel.importing.domain.assetFor
import io.creies.keel.importing.domain.readingOf
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetKind
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The statements of a made-up investment platform. */
class PlatformTest {
    private val statement = """{"platform":"demo_broker","from":"2026-11-01","to":"2026-11-30","opening_cash":100000,"final_cash":null,
        "cash":[{"date":"2026-11-04","description":"Deposit","amount":50000,"kind":"transfer"}],
        "assets":[{"code":"DEMO","name":"Demo Corp","kind":"stock","units":"35"}],
        "operations":[{"asset":"DEMO","date":"2026-11-05","kind":"buy","units":"40","amount":40000,"fee":100},{"asset":"DEMO","date":"2026-11-12","kind":"sell","units":"5","amount":5500,"fee":100}],
        "unexplained":0}"""
    private val answer = """{"products":[],"platforms":[{"platform":"demo_broker","name":"Demo Broker","currency":"USD","account_id":"known","statements":[$statement],"duplicates":0,"gaps":[],
        "assets":[{"code":"DEMO","name":"Demo Corp","kind":"stock","asset_id":"recognized"}]}],"unread":[]}"""
    private val demo = json.decodeFromString(ParsedStatements.serializer(), answer).platforms.single()

    private fun held(id: String, name: String) =
        Asset(id, "other", name, AssetKind.Stock, Currency.USD, version = 1, units = "1", stale = false, value = 0, cost = 0, unrealized = 0, realized = 0, dividends = 0, gain = 0)

    @Test
    fun `what an operation moves has its commission`() {
        assertEquals(listOf(-40_100L, 5_400L), demo.statements.single().operations.map { it.cash })
    }

    @Test
    fun `each one of the platform is one of Keel`() {
        val here = PlatformDraft("known", "")
        val other = PlatformDraft("other", "")
        assertEquals("recognized", demo.assetFor(here, emptyList(), "DEMO"))
        // What was recognized belongs to its account: in another, only the name counts.
        assertEquals("a", demo.assetFor(other, listOf(held("b", "Other"), held("a", "demo corp")), "DEMO"))
        assertNull(demo.assetFor(other, listOf(held("b", "Other")), "DEMO"))
        assertEquals("b", demo.assetFor(here.copy(assets = mapOf("DEMO" to "b")), emptyList(), "DEMO"))
        assertNull(demo.assetFor(here.copy(assets = mapOf("DEMO" to null)), listOf(held("a", "Demo Corp")), "DEMO"))
    }

    @Test
    fun `the statements go back as they came`() {
        val ids = NewIds(demo)
        val d = demo.readingOf(PlatformDraft(null, " Mine ", skipCash = setOf(3, 1)), emptyList(), ids)
        assertEquals(listOf("Demo Broker, 1 extracto", ids.account, "Mine", Currency.USD), listOf(d.file, d.place.accountId, d.place.name, d.place.currency))
        assertEquals(ids.assets["DEMO"], d.assets.single().assetId)
        assertEquals(listOf(1, 3), d.skipCash)
        val sent = json.encodeToJsonElement(PlatformReading.serializer(), d) as JsonObject
        assertEquals("[${json.parseToJsonElement(statement)}]", sent["statements"].toString())
        // Asking again while it is reviewed does not create two.
        assertEquals(d, demo.readingOf(PlatformDraft(null, " Mine ", skipCash = setOf(3, 1)), emptyList(), ids))
    }

    @Test
    fun `what enters is counted together`() {
        val text = """{"account_id":"known","operations":[{"operation":{"asset":"DEMO","date":"2026-11-05","kind":"buy","units":"40","amount":1,"fee":0},"status":"new"},
            {"operation":{"asset":"DEMO","date":"2026-11-06","kind":"sell","units":"50","amount":1,"fee":0},"status":"missing_units"}],
            "cash":[{"row":{"date":"2026-11-04","description":"Deposit","amount":50000,"kind":"transfer"},"status":"new","transaction":null}],"units":[],"comparisons":[]}"""
        val r = json.decodeFromString(PlatformResult.serializer(), text)
        assertEquals(2, r.entering)
        assertEquals(listOf(OperationStatus.New, OperationStatus.MissingUnits), r.operations.map { it.status })
        assertEquals(RowStatus.New to 50_000L, r.cash.single().let { it.status to it.row.amount })
    }

    @Test
    fun `an import says what it created`() {
        fun created(transactions: Int, operations: Int) = ImportRecord("i", "f", 0, undone = false, transactions, operations).created
        assertEquals(listOf("", "1 movimiento", "1 movimiento y 2 operaciones", "1 operación"), listOf(created(0, 0), created(1, 0), created(1, 2), created(0, 1)))
    }
}
