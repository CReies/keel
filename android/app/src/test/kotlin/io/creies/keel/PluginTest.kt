package io.creies.keel

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.bank.domain.Rule
import io.creies.keel.bank.domain.newBank
import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.listed
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.errorText
import io.creies.keel.core.network.json
import io.creies.keel.importing.domain.ParsedStatements
import io.creies.keel.plugins.domain.NoticeRule
import io.creies.keel.plugins.domain.NoticeRules
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.PluginKey
import io.creies.keel.plugins.domain.PluginPrices
import io.creies.keel.plugins.domain.PluginSource
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.plugins.domain.does
import io.creies.keel.plugins.domain.installAll
import io.creies.keel.plugins.domain.missesKey
import io.creies.keel.plugins.domain.originOf
import io.creies.keel.plugins.domain.summary
import io.creies.keel.plugins.domain.updateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What teaches Keel to read each bank. */
class PluginTest {
    private val answer = """{"installed":[{"id":"demo","kind":"bank","name":"Demo","version":"1.0.0","author":"Keel","description":"El banco de las pruebas.","source":"file",
        "products":[{"code":"demo","name":"Demo","kind":"wallet","currency":"COP"}],
        "notices":[{"app":"com.demo.bank","label":"Demo","rules":[{"says":["tarjeta"],"source":"Demo crédito"}],"ignores_rest":true}]}],"missing":true}"""
    private val demo = json.decodeFromString(Plugins.serializer(), answer).installed.single()
    private fun offer(id: String, update: Boolean) = OfferedPlugin(id, id, "1.1.0", "Keel", "", if (update) "1.0.0" else null, update, used = false)

    @Test
    fun `says what each one is`() {
        assertEquals("El banco de las pruebas. Versión 1.0.0", demo.summary())
        assertEquals("El banco de las pruebas. Hay una versión nueva, la 1.1.0", demo.summary("1.1.0"))
        assertEquals("Versión 1.0.0", demo.copy(description = "").summary())
        assertEquals("Versión 1.0.0, desde un archivo. Hecho por Alice.", originOf("1.0.0", "Alice", demo.source))
        assertEquals("Versión 1.0.0, de la lista oficial. Revisado. Hecho por Keel.", originOf("1.0.0", "Keel", PluginSource.Official))
        assertEquals(listOf("Instalar", "Instalar los dos", "Instalar los cinco", "Instalar todos"), listOf(1, 2, 5, 6).map(::installAll))
        assertEquals(listOf("", "Nu", "Nu e Itaú", "Nequi, Nu y Rappi"), listOf(emptyList(), listOf("Nu"), listOf("Nu", "Itaú"), listOf("Nequi", "Nu", "Rappi")).map { it.listed() })
    }

    @Test
    fun `only a newer version of the same one is an update`() {
        assertEquals("1.1.0", listOf(offer("other", true), offer("demo", true)).updateOf(demo)?.version)
        assertNull(listOf(offer("other", true), offer("demo", false)).updateOf(demo))
    }

    @Test
    fun `one that brings prices says so, and that its key is missing`() {
        val prices = PluginPrices(listOf("prices.example.com"), "DEMO", PluginKey("Token", KeyState.Missing))
        val both = demo.copy(platforms = listOf("Demo Broker"), prices = prices)
        assertEquals("Lee Demo y Demo Broker. Trae precios de códigos como DEMO.", both.does())
        assertEquals("Trae precios de códigos como DEMO.", both.copy(products = emptyList(), platforms = emptyList()).does())
        assertEquals("El banco de las pruebas. Falta su clave. Versión 1.0.0", both.summary())
        val saved = both.copy(prices = prices.copy(key = PluginKey("Token", KeyState.Saved)))
        assertEquals(listOf(true, false, false), listOf(both, saved, demo).map { it.missesKey })
    }

    @Test
    fun `a new version that asks another site is seen before it is installed`() {
        val http = json.decodeFromString(OfferedPlugin.serializer(), """{"id":"demo","name":"Demo","version":"1.1.0","author":"","description":"","installed":"1.0.0","update":true,"used":true,
            "statements":false,"sites":["a.example.com","b.example.com"],"new_sites":["b.example.com"]}""")
        assertEquals(listOf("b.example.com"), http.newSites)
        // An older Keel does not say any of it.
        assertEquals(emptyList<String>(), offer("demo", true).newSites)
        val said = errorText(ErrorDetail("plugin_new_sites", sites = http.sites))
        assertEquals("Ese plugin ahora pregunta a a.example.com y b.example.com, que no has aceptado. Ciérralo y ábrelo otra vez para revisarlo.", said)
    }

    @Test
    fun `an app that a plugin knows comes with its rules`() {
        val known = BankApp("com.demo.bank", "Demo", listOf(Rule(listOf("tarjeta"), "Demo crédito")), ignoresRest = true)
        assertEquals(known, newBank("com.demo.bank", "The app of Demo", BankApp.Known, demo.notices))
        assertEquals(BankApp("made.up", "Other"), newBank("made.up", "Other", BankApp.Known, demo.notices))
        // Keel remembers the accounts by these names: two apps cannot share them.
        val taken = listOf(NoticeRules("made.up", "Mine", listOf(NoticeRule(listOf("x"), "nu cuenta")), ignoresRest = false))
        assertEquals(BankApp("made.up", "Other"), newBank("made.up", "Other", BankApp.Known, taken))
    }

    @Test
    fun `a statement says what account it is`() {
        val text = """{"products":[{"product":"mine","name":"My Bank","kind":"card","currency":"USD","account_id":null,"statements":[],"duplicates":0,"gaps":[]}],"unread":[]}"""
        val p = json.decodeFromString(ParsedStatements.serializer(), text).products.single()
        assertEquals(listOf("mine", "My Bank", AccountKind.Card, Currency.USD), listOf(p.product, p.name, p.kind, p.currency))
    }
}
