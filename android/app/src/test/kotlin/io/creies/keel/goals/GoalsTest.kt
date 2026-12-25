package io.creies.keel.goals

import io.creies.keel.core.network.json
import io.creies.keel.goals.domain.GoalForm
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.GoalReading
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.goals.domain.Share
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.draftOf
import io.creies.keel.goals.domain.monthsText
import io.creies.keel.goals.domain.readShare
import io.creies.keel.goals.domain.readShares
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
}
