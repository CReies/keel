package io.creies.keel.categories

import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryForm
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.ui.EditCategoryEvent
import io.creies.keel.categories.ui.EditCategoryViewModel
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.Attempt
import io.creies.keel.session.form.Outcome
import io.creies.keel.session.form.Writer
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.server.Link
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditCategoryViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(main)
    private val all = MutableStateFlow<List<Category>?>(listOf(category("home"), category("light", "home"), category("trips")))
    private val sent = mutableListOf<Triple<String?, CategoryForm, Boolean>>()
    private val told = mutableListOf<String>()
    private val outcomes = mutableListOf<Outcome>()
    private val notices = Notices(null)
    private var send: suspend () -> Unit = {}

    @Before
    fun start() {
        Dispatchers.setMain(main)
        scope.launch { notices.all.collect { told += it.text } }
    }

    @After
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun open(id: String?, draft: String? = null) = EditCategoryViewModel(
        Place.EditCategory(id, CategoryKind.Expense, 0), all, MutableStateFlow(Link()), Writer(scope, notices, onFailure = {}, onDone = {}), notices, draft,
    ) { category, form, archived ->
        send()
        sent += Triple(category, form, archived)
    }

    /** As the screen does while it is there. */
    private fun watch(model: EditCategoryViewModel) = scope.launch { model.submit.outcomes.collect { outcomes += it } }

    @Test
    fun `without a name it is not sent, and only then is it told`() {
        val model = open(null)
        watch(model)
        assertNull(model.state.value.attempt.said(model.state.value.form!!.nameError))
        model.on(EditCategoryEvent.Save)
        assertNotNull(model.state.value.attempt.said(model.state.value.form!!.nameError))
        assertEquals(listOf(Outcome.Refused), outcomes)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `it is saved once and the screen leaves`() {
        val answer = CompletableDeferred<Unit>()
        send = { answer.await() }
        val model = open(null)
        watch(model)
        model.on(EditCategoryEvent.Parent("home"))
        model.on(EditCategoryEvent.Kind(CategoryKind.Income))
        model.on(EditCategoryEvent.Name("Aquarium"))
        model.on(EditCategoryEvent.Save)
        model.on(EditCategoryEvent.Save)
        assertTrue(model.state.value.attempt.busy)
        answer.complete(Unit)
        // Of another kind, it is no longer inside the one it was.
        assertEquals(listOf(Triple(null, CategoryForm("Aquarium", CategoryKind.Income, null), false)), sent)
        assertEquals(listOf(Outcome.Saved), outcomes)
        assertEquals(listOf("Categoría guardada"), told)
    }

    @Test
    fun `if it fails it stays, with what was typed and why`() {
        send = { throw ApiError(ErrorDetail("internal")) }
        val model = open("trips")
        watch(model)
        model.on(EditCategoryEvent.Archive)
        assertEquals("trips", model.state.value.form?.name)
        assertNotNull(model.state.value.attempt.error)
        assertTrue(outcomes.isEmpty())
    }

    @Test
    fun `archiving and back say so`() {
        val model = open("trips")
        model.on(EditCategoryEvent.Archive)
        all.value = listOf(category("trips", archived = true))
        model.on(EditCategoryEvent.Archive)
        assertEquals(listOf(true, false), sent.map { it.third })
        assertEquals(listOf("Categoría archivada", "Categoría reactivada"), told)
    }

    @Test
    fun `locking the app while it is saved does not close the form that comes back`() {
        val answer = CompletableDeferred<Unit>()
        send = { answer.await() }
        val model = open(null)
        val screen = watch(model)
        model.on(EditCategoryEvent.Name("Aquarium"))
        model.on(EditCategoryEvent.Save)
        screen.cancel()
        model.submit.leave()
        watch(model)
        answer.complete(Unit)
        assertEquals(1, sent.size)
        assertTrue(outcomes.isEmpty())
        assertEquals(Attempt(), model.state.value.attempt)
        assertEquals("Aquarium", model.state.value.form?.name)
    }

    @Test
    fun `what was typed comes back, and what arrives later does not replace it`() {
        val first = open("trips")
        first.on(EditCategoryEvent.Name("Journeys"))
        assertEquals("Journeys", open("trips", first.draft()).state.value.form?.name)
        all.value = listOf(category("trips").copy(name = "Holidays"))
        assertEquals("Journeys", first.state.value.form?.name)
        assertEquals("Holidays", open("trips", "not a draft").state.value.form?.name)
    }

    @Test
    fun `it waits for the categories, and says when there is no such one`() {
        all.value = null
        val model = open("trips")
        assertTrue(model.state.value.isLoading)
        assertNull(model.draft())
        all.value = listOf(category("trips"))
        assertEquals("trips", model.state.value.form?.name)
        val none = open("none").state.value
        assertTrue(!none.isLoading && none.form == null)
    }
}
