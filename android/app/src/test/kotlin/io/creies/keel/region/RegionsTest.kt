package io.creies.keel.region

import io.creies.keel.core.format.COLOMBIA
import io.creies.keel.core.format.RegionView
import io.creies.keel.core.format.here
import io.creies.keel.core.network.Credentials
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import io.creies.keel.region.data.RegionApi
import io.creies.keel.region.data.Regions
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class RegionsTest {
    @get:Rule val region = InRegion()
    private val server = MockWebServer()
    private val someone = object : Credentials {
        override val address get() = server.url("/").toString().trimEnd('/')
        override val token = "made-up"
        override val user = null
    }
    private val kept = mutableListOf<RegionView>()
    private val chosen = RegionView(true, MEXICO, MEXICO.currency)

    @Before
    fun open() = server.start()

    @After
    fun close() = server.close()

    private fun answer(v: RegionView) =
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(json.encodeToString(RegionView.serializer(), v)).build())

    private fun regions(before: RegionView? = null) = Regions(before, kept::add, RegionApi(Http(someone)))

    @Test
    fun `what this phone remembers is there at once`() {
        assertTrue(regions(chosen).isKnown)
        assertEquals(chosen, here)
        // Someone else gets in, who has never used this phone.
        assertFalse(regions().isKnown)
        assertEquals(COLOMBIA, here)
    }

    @Test
    fun `what Keel says is kept and used`() = runTest {
        val regions = regions()
        answer(chosen)
        regions.refresh()
        assertTrue(regions.isKnown)
        assertEquals(chosen, here)
        assertEquals(listOf(chosen), kept)
        answer(RegionView(true, PERU, PERU.currency))
        regions.save(PERU)
        assertEquals(PERU, here.region)
        assertEquals("GET", server.takeRequest().method)
        val sent = server.takeRequest()
        assertEquals("PUT /api/region", "${sent.method} ${sent.url.encodedPath}")
    }

    @Test
    fun `an answer that arrives after closing is for nobody`() = runTest {
        val regions = regions()
        answer(chosen)
        regions.close()
        regions.refresh()
        assertEquals(COLOMBIA, here)
        assertEquals(emptyList<RegionView>(), kept)
    }
}
