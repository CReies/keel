package io.creies.keel.goals

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.json
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalData
import io.creies.keel.goals.domain.GoalForm
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.GoalReading
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.Milestone
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.goals.domain.Share
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.draftOf
import io.creies.keel.goals.domain.formOf
import io.creies.keel.goals.domain.lastsText
import io.creies.keel.goals.domain.monthsText
import io.creies.keel.goals.domain.nextStage
import io.creies.keel.goals.domain.readShare
import io.creies.keel.goals.domain.readShares
import io.creies.keel.goals.domain.readStages
import io.creies.keel.goals.domain.stageName
import io.creies.keel.loans.domain.LoanMoney
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the model of goals in the web, and those of the app. */
class GoalsTest {
    @Test
    fun `a share is read as an amount or as a percentage`() {
        assertEquals(Share.Fixed(125_000_050), readShare(ShareDraft(text = "1.250.000,5")).share)
        assertEquals(Share.Part("33.3333"), readShare(ShareDraft(true, "33,3333")).share)
        assertEquals(Share.Part("100"), readShare(ShareDraft(true, "100")).share)
        for (text in listOf("", " ", "0", "0,00")) readShare(ShareDraft(text = text)).let { assertTrue(it.isReadable && it.share == null) }
        for (text in listOf("100,1", "101", "1,23456", "x", "-5")) assertFalse(text, readShare(ShareDraft(true, text)).isReadable)
        assertFalse(readShare(ShareDraft(text = "-5")).isReadable)
    }

    @Test
    fun `what cannot be read stops everything, and what is empty is left out`() {
        assertEquals(listOf(GoalShare("a", Share.Fixed(1000))), readShares(mapOf("a" to ShareDraft(text = "10"), "b" to ShareDraft(true, ""))))
        assertNull(readShares(mapOf("a" to ShareDraft(text = "10"), "b" to ShareDraft(true, "200"))))
    }

    @Test
    fun `a saved share comes back to the form as it was`() {
        for (s in listOf(Share.Fixed(125_000_050), Share.Part("12.5"))) assertEquals(s, readShare(draftOf(s)).share)
    }

    @Test
    fun `what is sent has the shape of the API`() {
        val shares = listOf(GoalShare("a", Share.Fixed(5)), GoalShare("b", Share.Part("2.5")))
        assertEquals(
            """[{"account_id":"a","share":{"by":"amount","amount":5}},{"account_id":"b","share":{"by":"percent","percent":"2.5"}}]""",
            json.encodeToString(ListSerializer(GoalShare.serializer()), shares),
        )
        assertEquals("""{"source":"existing","transaction_id":"x"}""", json.encodeToString(Purchase.serializer(), Purchase.Existing("x")))
        assertEquals(
            """{"source":"new","transaction_id":"x","account_id":"a","charges_gmf":true,"repeated":false}""",
            json.encodeToString(LoanMoney.serializer(), LoanMoney.New("x", "a", chargesGmf = true, repeated = false)),
        )
    }

    @Test
    fun `months in words`() {
        assertEquals(listOf("0 meses", "0,5 meses", "1 mes", "2,5 meses", "12 meses"), listOf(0L, 5L, 10L, 25L, 120L).map(::monthsText))
    }

    @Test
    fun `an emergency fund proposes what its months cost until something is typed`() {
        val form = GoalForm(kind = GoalKind.Emergency, months = 3)
        val read = GoalReading(form, 1_000_033)
        assertEquals("30.001", read.target)
        assertTrue(read.isReady)
        assertEquals("Fondo de emergencia", read.data().name)
        assertEquals(3, read.data().months)
        assertEquals("5", GoalReading(form.copy(target = "5"), 1_000_033).target)
        assertNotNull(GoalReading(form, null).targetError)
        val saving = GoalReading(GoalForm(name = " Trip ", target = "100"), 1_000_033).data()
        assertEquals("Trip" to null, saving.name to saving.months)
        assertNotNull(GoalReading(GoalForm(target = "100"), null).nameError)
    }

    @Test
    fun `coverage under a month is shown in days`() {
        assertEquals(
            listOf(null, null, "unos 3 días", "unos 15 días", "unos 27 días", "1 mes", "2,5 meses"),
            listOf(-1L, 0L, 1L, 5L, 9L, 10L, 25L).map(::lastsText),
        )
    }

    @Test
    fun `stages are positive amounts below the goal and empty rows are ignored`() {
        assertEquals(listOf(100_000L, 250_050L), readStages(listOf("1.000", "", " ", "2.500,5"), 500_000))
        assertEquals(emptyList<Long>(), readStages(emptyList(), null))
        for (text in listOf("0", "-1", "5.000", "5.001", "x")) {
            val form = GoalForm(name = "Trip", target = "5.000", amounts = listOf("1", text))
            assertFalse(text, GoalReading(form, null).isReady)
        }
    }

    @Test
    fun `only months before the final month are sent for a fund`() {
        val first = Milestone(1, 100_000, true)
        val second = Milestone(3, 300_000, false)
        val fund = Goal(
            "fund", 1, "Reserve", GoalKind.Emergency, Currency.COP, 600_000, months = 6, places = emptyList(),
            saved = 120_000, missing = 480_000, short = 0, milestones = listOf(first, second),
        )
        assertEquals("1 mes", stageName(first, fund.currency))
        assertEquals("3 meses", stageName(second, fund.currency))
        assertEquals(second, nextStage(fund))
        assertNull(nextStage(fund.copy(milestones = listOf(first))))
        val form = formOf(fund)
        assertEquals(listOf(1L, 3L), GoalReading(form, null).data().milestones)
        assertNull(GoalReading(form.copy(months = 3), null).data(editing = true).milestones)
        assertEquals(listOf(1L), GoalReading(form.copy(months = 3, stagesChanged = true), null).data(editing = true).milestones)
        assertEquals(emptyList<Long>(), GoalReading(form.copy(months = 1), null).data().milestones)
    }

    @Test
    fun `old goals open without stages and a saved amount survives editing`() {
        val old = """{"id":"g","version":1,"name":"Trip","kind":"saving","currency":"COP","target":500000,"places":[],"saved":0,"missing":500000,"short":0}"""
        val goal = json.decodeFromString(Goal.serializer(), old)
        assertTrue(goal.milestones.isEmpty())
        assertNull(GoalReading(formOf(goal), null).data(editing = true).milestones)
        val stage = Milestone(amount = 250_050, reached = false)
        assertEquals("$ 2.500,50", stageName(stage, goal.currency).replace('\u00a0', ' '))
        assertEquals("monto oculto", stageName(stage, goal.currency, hidden = true))
        val form = formOf(goal.copy(milestones = listOf(stage)))
        assertEquals(listOf("2.500,50"), form.amounts)
        val data = GoalReading(form.copy(stagesChanged = true), null).data(editing = true)
        assertTrue(json.encodeToString(GoalData.serializer(), data).contains("\"milestones\":[250050]"))
        val cleared = form.copy(amounts = emptyList(), stagesChanged = true)
        assertEquals(emptyList<Long>(), GoalReading(cleared, null).data(editing = true).milestones)
    }
}
