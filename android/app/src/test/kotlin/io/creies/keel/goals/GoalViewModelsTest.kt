package io.creies.keel.goals

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalAccount
import io.creies.keel.goals.domain.GoalData
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.GoalList
import io.creies.keel.goals.domain.GoalPlace
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.GoalTotal
import io.creies.keel.goals.domain.How
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.goals.domain.Share
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.ui.CloseGoalViewModel
import io.creies.keel.goals.ui.EditGoalViewModel
import io.creies.keel.goals.ui.GoalViewModel
import io.creies.keel.goals.ui.ShareGoalViewModel
import io.creies.keel.navigation.Place
import io.creies.keel.session.FakeTools
import io.creies.keel.transactions.account
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GoalViewModelsTest {
    @get:Rule
    val fake = FakeTools()
    private val trip = Goal(
        "g", 4, "Trip", GoalKind.Saving, Currency.COP, target = 500_00, places = listOf(GoalPlace("a", Share.Fixed(100_00), 100_00, 100_00)), saved = 100_00, missing = 400_00, short = 0,
    )
    private val goals = MutableStateFlow<GoalList?>(
        GoalList(listOf(trip), emptyList(), listOf(GoalAccount("a", "Bank", Currency.COP, 0), GoalAccount("u", "Dollars", Currency.USD, 0)), listOf(GoalTotal(Currency.COP, 0, 0, 1_000_00))),
    )
    private val accounts = MutableStateFlow(listOf(account("a", gmf = true), account("card", kind = AccountKind.Card), account("loan", kind = AccountKind.Loan)))

    @Test
    fun `a new goal is sent with what was typed, and an edited one with its version of now`() {
        val sent = mutableListOf<Triple<Long?, String, GoalData>>()
        fun open(place: Place.EditGoal) = EditGoalViewModel(place, goals, accounts, fake.tools, null) { g, id, _, d -> sent += Triple(g?.version, id, d) }
        val new = open(Place.EditGoal("new", isNew = true, 0))
        fake.watch(new.submit)
        new.save()
        new.edit { copy(kind = GoalKind.Emergency) }
        // What three months cost, until something is typed.
        assertEquals("3.000", new.state.value.read.read.target)
        new.save()
        val edited = open(Place.EditGoal("g", isNew = false, 0))
        goals.value = goals.value?.copy(goals = listOf(trip.copy(version = 5)))
        edited.edit { copy(name = "Beach") }
        edited.save()
        assertEquals(listOf(null to "Fondo de emergencia", 5L to "Beach"), sent.map { it.first to it.third.name })
        assertEquals(listOf("new", "g"), sent.map { it.second })
        assertEquals(emptyList<Long>(), sent.first().third.milestones)
        assertNull(sent.last().third.milestones)
        assertEquals(listOf("Refused", "Saved"), fake.ends)
        assertEquals(listOf("Objetivo guardado", "Objetivo guardado"), fake.said)
    }

    @Test
    fun `only the accounts in its currency are asked, and nothing is sent if one cannot be read`() {
        val sent = mutableListOf<List<GoalShare>>()
        val model = ShareGoalViewModel(trip, goals, fake.tools, null) { _, shares -> sent += shares }
        assertEquals(mapOf("a" to ShareDraft(text = "100")), model.state.value.form)
        model.change("a", ShareDraft(text = "-1"))
        model.save()
        assertTrue(sent.isEmpty())
        model.change("a", ShareDraft(byPart = true, text = "50"))
        model.save()
        assertEquals(listOf(listOf(GoalShare("a", Share.Part("50")))), sent)
    }

    @Test
    fun `the purchase is paid from its account, and undoing opens the goal again`() {
        val sent = mutableListOf<Purchase?>()
        val reopened = mutableListOf<String>()
        val model = CloseGoalViewModel(trip, goals, accounts, fake.tools, null, { _, _, purchase -> sent += purchase }, { reopened += it })
        assertEquals(listOf("a", "card"), model.state.value.read.payable.map { it.id })
        model.save()
        // Repeating it is the same purchase.
        model.save()
        val (first, second) = sent.map { (it as Purchase.New).transaction }
        assertEquals(first, second)
        assertEquals(listOf("a", 100_00L, "Trip", true), listOf(first.accountId, first.amount, first.description, first.chargesGmf))
        model.edit { copy(how = How.Existing) }
        model.save()
        model.edit { copy(how = How.None) }
        model.save()
        assertEquals(3, sent.size)
        assertNull(sent.last())
        fake.undo("Trip terminado")
        assertEquals(listOf("g"), reopened)
        assertEquals("Objetivo abierto de nuevo", fake.said.last())
    }

    @Test
    fun `its page says whether it was deleted`() {
        var works = false
        val model = GoalViewModel(fake.tools, {}, { if (!works) throw ApiError("no", "No se pudo.") })
        fake.watch(model.tasks)
        model.delete(trip)
        works = true
        model.delete(trip)
        assertEquals(listOf("not delete", "delete"), fake.ends)
        assertEquals(listOf("No se pudo.", "Trip eliminado"), fake.said)
        fake.link.value = fake.link.value.copy(online = false)
        assertFalse(model.state.value.can("delete"))
    }
}
