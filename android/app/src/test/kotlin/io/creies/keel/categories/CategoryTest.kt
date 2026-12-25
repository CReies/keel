package io.creies.keel.categories

import io.creies.keel.categories.data.CategoriesApi
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.formOf
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.categories.domain.parentsFor
import io.creies.keel.core.network.Credentials
import io.creies.keel.core.network.Http
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun category(id: String, parent: String? = null, kind: CategoryKind = CategoryKind.Expense, archived: Boolean = false) =
    Category(id, id, kind, parent, archived, system = false)

class CategoryTest {
    @Test
    fun `each main category is followed by the ones inside`() {
        assertEquals(listOf("home", "light", "gas", "trips"), inOrder(listOf(category("light", "home"), category("home"), category("trips"), category("gas", "home"))).map { it.id })
    }

    @Test
    fun `it only goes inside a main one of its kind`() {
        val old = category("old", archived = true)
        val all = listOf(category("home"), category("light", "home"), category("pay", kind = CategoryKind.Income), old, category("trips"))
        assertEquals(listOf("home"), parentsFor(all, formOf(category("trips"), CategoryKind.Expense), "trips").map { it.id })
        // The one it already has is offered although it is archived.
        assertEquals(listOf("home", "old", "trips"), parentsFor(all, formOf(category("gas", "old"), CategoryKind.Expense), "gas").map { it.id })
        assertEquals(listOf("pay"), parentsFor(all, formOf(null, CategoryKind.Income), null).map { it.id })
    }

    @Test
    fun `what is sent has the shape of the API`() = runBlocking {
        val answer = """{"id":"a","name":"Aquarium","kind":"expense","parent_id":null,"archived":false,"system":false}"""
        MockWebServer().use { server ->
            server.start()
            repeat(2) { server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(answer).build()) }
            val api = CategoriesApi(Http(object : Credentials {
                override val address = server.url("/").toString().trimEnd('/')
                override val token = "made-up"
                override val user = null
            }))
            api.add("Aquarium", CategoryKind.Expense, null)
            assertEquals("""{"name":"Aquarium","kind":"expense","parent_id":null}""", server.takeRequest().body!!.utf8())
            api.change("a", "Aquarium", archived = true, parent = "home")
            val sent = server.takeRequest()
            assertEquals("PUT /api/categories/a", "${sent.method} ${sent.url.encodedPath}")
            assertEquals("""{"name":"Aquarium","archived":true,"place":{"parent_id":"home"}}""", sent.body!!.utf8())
        }
    }
}
