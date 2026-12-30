package io.creies.keel.investments

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.AssetInput
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.AssetPrice
import io.creies.keel.investments.domain.AssetQuote
import io.creies.keel.investments.domain.PriceSource
import io.creies.keel.investments.ui.asset.AssetForm
import io.creies.keel.investments.ui.asset.AssetFormReading
import io.creies.keel.investments.ui.asset.AssetWriter
import io.creies.keel.investments.ui.asset.EditAssetViewModel
import io.creies.keel.investments.ui.asset.QuoteViewModel
import io.creies.keel.navigation.Place
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginPrices
import io.creies.keel.plugins.domain.PluginSource
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.session.FakeTools
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** The price that a plugin brings. */
class QuoteTest {
    @get:Rule
    val fake = FakeTools()
    private val demo = AssetQuote("demo", "DEMO")

    @Test
    fun `a price comes from a single place`() {
        assertEquals(AssetInput("A", AssetKind.Fund, "1", null), AssetForm(AssetKind.Fund, " A ", "1", demo).input())
        // What was found only counts for a fund.
        assertEquals(AssetInput("A", AssetKind.Stock, null, demo), AssetForm(AssetKind.Stock, "A", "1", demo.copy(code = " DEMO ")).input())
        assertEquals("Escribe el código.", AssetFormReading(AssetForm(name = "A", quote = demo.copy(code = " ")), null, isNew = true, emptyList()).codeError)
    }

    @Test
    fun `saving a new code asks for its price`() {
        val sent = mutableListOf<AssetInput>()
        var asked = 0
        val model = EditAssetViewModel(
            Place.EditAsset("n", isNew = true, null, 0, AssetKind.Stock), MutableStateFlow(emptyMap()), MutableStateFlow(emptyList()), fake.tools, null,
            AssetWriter({ _, _, d -> sent += d }, { _, _ -> error("new") }) { asked++ },
        )
        model.edit { copy(name = "Shares", quote = demo.copy(code = ""), holder = holder.copy(name = "Broker")) }
        model.save()
        assertEquals(0, sent.size)
        model.edit { copy(quote = demo) }
        model.save()
        assertEquals(listOf(AssetInput("Shares", AssetKind.Stock, null, demo)), sent)
        assertEquals(1, asked)
    }

    @Test
    fun `what was answered about a code is not said of another`() {
        val bank = Plugin("bank", "Bank", "1.0.0", "", "", PluginSource.File, emptyList(), emptyList())
        val asked = mutableListOf<String>()
        val model = QuoteViewModel({ Plugins(listOf(bank, bank.copy(id = "demo", prices = PluginPrices(listOf("a.example.com"), "DEMO"))), missing = false) }) { q, currency ->
            asked += "${q.code} $currency"
            if (q.code != "DEMO") throw ApiError("quote_not_found", "No")
            AssetPrice("2026-12-01", "12.25", PriceSource.Official)
        }
        runBlocking { model.load() }
        assertEquals(listOf("demo"), model.state.value.sources.map { it.id })
        model.tryIt(demo.copy(code = " DEMO "), Currency.USD)
        assertEquals("12.25", model.state.value.found?.price)
        model.forget()
        assertNull(model.state.value.found)
        model.tryIt(demo.copy(code = "OTHER"), Currency.USD)
        assertEquals("No", model.state.value.error)
        assertEquals(listOf("DEMO USD", "OTHER USD"), asked)
        assertEquals(1, model.state.value.sources.size)
    }
}
