package io.creies.keel

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.cards.domain.CardStatus
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.network.json
import io.creies.keel.schedules.domain.Calendar
import io.creies.keel.schedules.domain.CalendarFlow
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.CalendarStatus
import io.creies.keel.schedules.domain.CalendarTotal
import io.creies.keel.schedules.domain.DatesForm
import io.creies.keel.schedules.domain.FrequencyUnit
import io.creies.keel.schedules.domain.NextOccurrence
import io.creies.keel.schedules.domain.PendingOccurrence
import io.creies.keel.schedules.domain.Recurrence
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleForm
import io.creies.keel.schedules.domain.ScheduleReading
import io.creies.keel.schedules.domain.ScheduleStatus
import io.creies.keel.schedules.domain.datesOf
import io.creies.keel.schedules.domain.everyLabel
import io.creies.keel.schedules.domain.formOf
import io.creies.keel.schedules.domain.frequencyText
import io.creies.keel.schedules.domain.inputOf
import io.creies.keel.schedules.domain.monthEndQuestion
import io.creies.keel.schedules.domain.percentUp
import io.creies.keel.schedules.domain.recurrenceOf
import io.creies.keel.schedules.domain.remindersOf
import io.creies.keel.schedules.domain.rounded
import io.creies.keel.schedules.domain.soonItems
import io.creies.keel.schedules.domain.weeksOf
import io.creies.keel.schedules.domain.withQueued
import io.creies.keel.schedules.reminderTitle
import io.creies.keel.transactions.account
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun r(unit: FrequencyUnit, start: String, every: Int = 1, monthEnd: Boolean = false, until: String? = null) = Recurrence(start, unit, every, monthEnd, until)

private fun schedule(
    id: String = "s", recurrence: Recurrence = r(FrequencyUnit.Month, "2027-01-05"), automatic: Boolean = false,
    pending: List<PendingOccurrence> = emptyList(), next: NextOccurrence? = null, kind: TransactionKind = TransactionKind.Expense,
) = Schedule(
    id, 1, "Internet", kind, "bank", chargesGmf = false, subscription = false, automatic = automatic, recurrence = recurrence,
    status = ScheduleStatus.Active, currency = Currency.COP, onCard = false, amount = 90_00, pending = pending, next = next, finished = false,
)

private fun item(
    id: String, date: String, amount: Long = 90_00, source: CalendarSource = CalendarSource.Schedule, status: CalendarStatus = CalendarStatus.Upcoming,
    flow: CalendarFlow = CalendarFlow.Pay, onCard: Boolean = false, estimated: Boolean = false,
) = CalendarItem(date, source, id, id, if (source == CalendarSource.Card) TransactionKind.Transfer else TransactionKind.Expense, flow, amount, Currency.COP, status, onCard, estimated)

private const val NOW = "2027-01-05"

/** The same cases as `web/src/schedules/model.test.ts`, and those of the app. */
class SchedulesTest {
    @Test
    fun `says how often it happens`() {
        assertEquals("Cada mes, el día 5", frequencyText(r(FrequencyUnit.Month, "2027-01-05")))
        assertEquals("Cada mes, el último día", frequencyText(r(FrequencyUnit.Month, "2027-01-31")))
        assertEquals("Cada 3 meses, el último día", frequencyText(r(FrequencyUnit.Month, "2027-02-28", every = 3, monthEnd = true)))
        assertEquals("Cada año, el 29 de febrero", frequencyText(r(FrequencyUnit.Year, "2028-02-29")))
        assertEquals("Cada 2 semanas", frequencyText(r(FrequencyUnit.Week, "2027-01-05", every = 2)))
        assertEquals("El 15 y el 30 de cada mes", frequencyText(r(FrequencyUnit.HalfMonth, "2027-01-15")))
        assertEquals("El 15 y el último día de cada mes", frequencyText(r(FrequencyUnit.HalfMonth, "2027-02-28", monthEnd = true)))
        assertEquals("El 5 y el 20 de cada mes", frequencyText(r(FrequencyUnit.HalfMonth, "2027-01-20")))
        assertEquals("Cada cuántas semanas", everyLabel(FrequencyUnit.Week))
        assertEquals("Cada cuántos días", everyLabel(FrequencyUnit.Day))
        assertNull(everyLabel(FrequencyUnit.HalfMonth))
    }

    @Test
    fun `asks about the end of the month only if there is a doubt`() {
        assertNotNull(monthEndQuestion(FrequencyUnit.Month, "2027-02-28"))
        assertNull(monthEndQuestion(FrequencyUnit.Month, "2028-02-28"))
        assertNull(monthEndQuestion(FrequencyUnit.Month, "2027-01-31"))
        assertNotNull(monthEndQuestion(FrequencyUnit.HalfMonth, "2027-01-15"))
        assertNull(monthEndQuestion(FrequencyUnit.Year, "2027-04-30"))
    }

    @Test
    fun `editing without touching the dates keeps the original ones`() {
        val recurrence = r(FrequencyUnit.Month, "2027-01-31")
        val s = schedule(recurrence = recurrence, next = NextOccurrence("2027-02-28", 1))
        val initial = datesOf(s, "2027-02-10")
        assertEquals("2027-02-28", initial.start)
        assertEquals(recurrence, recurrenceOf(initial, initial, s))
        assertEquals(recurrence.copy(until = "2027-12-31"), recurrenceOf(initial.copy(until = "2027-12-31"), initial, s))
        assertEquals(r(FrequencyUnit.Month, "2027-02-28", every = 2, monthEnd = true), recurrenceOf(initial.copy(every = "2"), initial, s))
        assertEquals(r(FrequencyUnit.Month, "2027-03-05"), recurrenceOf(initial.copy(start = "2027-03-05"), initial, s))
        assertNull(recurrenceOf(initial.copy(every = "0"), initial, s))
    }

    @Test
    fun `figures and days`() {
        assertEquals(15, percentUp(38_900_00, 44_900_00))
        assertEquals(1, percentUp(100_000_00, 100_001_00))
        assertEquals(43_452_00L, rounded(43_452_38, Currency.COP))
        assertEquals(9_99L, rounded(9_99, Currency.USD))
        assertEquals("mañana", relativeDay("2027-01-01", "2026-12-31"))
        assertEquals("en 2 días", relativeDay("2028-03-01", "2028-02-28"))
        assertEquals("hace 3 días", relativeDay("2026-12-20", "2026-12-23"))
    }

    @Test
    fun `the weeks go from Monday to Sunday`() {
        val w = weeksOf("2027-02-01")
        assertEquals(4, w.size)
        assertEquals("2027-02-01", w[0][0])
        assertTrue("2028-02-29" in weeksOf("2028-02-01").flatten())
        assertEquals((26..31).map { "2027-07-$it" } + "2027-08-01", weeksOf("2027-08-01")[0])
        val december = weeksOf("2026-12-01").flatten()
        assertEquals(listOf("2026-11-30", "2027-01-01", "2027-01-02", "2027-01-03"), listOf(december.first()) + december.takeLast(3))
        assertTrue(weeksOf("2027-08-01").all { it.size == 7 })
    }

    private val s = schedule(pending = listOf(PendingOccurrence(NOW, 90_00)))
    private val confirmed = Queued("s $NOW", inputOf(s, NOW, NOW, 90_00), "1", occurrence = Occurrence("s", NOW))
    private fun payment(amount: Long) = Queued("p", TransactionInput("p", NOW, TransactionKind.Transfer, "bank", "card", amount), "1")

    @Test
    fun `what was confirmed here is no longer due`() {
        val c = Calendar(emptyList(), listOf(item("s", NOW, status = CalendarStatus.Due), item("other", NOW)), listOf(CalendarTotal(Currency.COP, 180_00, 0)))
        val after = withQueued(c, listOf(confirmed), NOW)
        assertEquals(listOf("other"), soonItems(after).map { it.id })
        assertEquals(90_00L, after.totals.single().toPay)
        assertTrue(withQueued(s, setOf("s" to NOW)).pending.isEmpty())
        // Doing it again over what is already so changes nothing: it happens when it arrives.
        assertEquals(after, withQueued(after, listOf(confirmed), NOW))
        // Discarded, it is due again.
        assertEquals(c, withQueued(c, listOf(confirmed.copy(discarded = true)), NOW))
    }

    @Test
    fun `a payment that waits is taken off the card and off what is due`() {
        val card = CardSummary("card", "Card", Currency.COP, 500_00, CardStatus("", 1_000_00, 500_00, 200_00, "2027-01-08", false, "2027-01-20"))
        val part = withQueued(card, listOf(payment(150_00)), NOW)
        assertEquals(50_00L, part.status?.minimumPending)
        assertEquals("2027-01-08", part.status?.due)
        assertEquals(650_00L, part.status?.available)
        assertEquals(350_00L, part.debt)
        val whole = withQueued(card, listOf(payment(200_00)), NOW)
        assertEquals(0L, whole.status?.minimumPending)
        assertNull(whole.status?.due)

        val due = item("card", "2027-01-08", 200_00, CalendarSource.Card, CalendarStatus.Due)
        val next = item("card", "2027-02-08", 300_00, CalendarSource.Card, estimated = true)
        val c = Calendar(emptyList(), listOf(due, next), listOf(CalendarTotal(Currency.COP, 500_00, 0)))
        assertEquals(listOf(50_00L, 300_00L), withQueued(c, listOf(payment(150_00)), NOW).items.map { it.amount })
        val paid = withQueued(c, listOf(payment(200_00)), NOW)
        assertEquals(listOf(next), paid.items)
        assertEquals(300_00L, paid.totals.single().toPay)
    }

    @Test
    fun `reminds of what has to be paid by hand, and of nothing else`() {
        val list = listOf(schedule("auto", automatic = true), schedule("doubt", automatic = true), schedule("hand"))
        val c = Calendar(
            overdue = listOf(item("late card", "2027-01-04", source = CalendarSource.Card, status = CalendarStatus.Due), item("hand", "2027-01-04", status = CalendarStatus.Due)),
            items = listOf(
                item("auto", "2027-01-06"), item("doubt", NOW, status = CalendarStatus.Due), item("hand", "2027-01-06"), item("hand", "2027-01-07"),
                item("on card", "2027-01-06", onCard = true), item("salary", NOW, status = CalendarStatus.Due, flow = CalendarFlow.Receive),
                item("done", NOW, status = CalendarStatus.Recorded), item("card", "2027-01-06", source = CalendarSource.Card, status = CalendarStatus.Due),
            ),
            totals = emptyList(),
        )
        assertEquals(
            listOf("Ayer venció el pago de late card", "Hoy vence doubt", "Mañana vence hand", "Mañana vence el pago de card"),
            remindersOf(c, list, NOW).map(::reminderTitle),
        )
    }

    private fun account(id: String, kind: AccountKind, currency: Currency = Currency.COP, gmf: Boolean = false) =
        Account(id, id, kind, currency = currency, chargesGmf = gmf, archived = false, balance = 0, value = 0)
    private val accounts = listOf(
        account("bank", AccountKind.Bank, gmf = true), account("card", AccountKind.Card), account("usd", AccountKind.Bank, Currency.USD), account("wallet", AccountKind.Wallet),
    )

    @Test
    fun `a transfer is between accounts of the same currency and never to a card`() {
        val form = ScheduleForm(kind = TransactionKind.Transfer, name = " Savings ", amount = "100", account = "bank", category = "x", subscription = true, dates = datesOf(null, NOW))
        val read = ScheduleReading(form, null, accounts, emptyList(), null)
        assertEquals(listOf("wallet"), read.targets.map { it.id })
        assertTrue(read.isReady)
        val d = read.data()
        assertEquals("Savings", d.name)
        assertEquals("wallet", d.toAccountId)
        assertNull(d.categoryId)
        assertFalse(d.subscription)
        assertTrue(d.chargesGmf)
        assertEquals(r(FrequencyUnit.Month, NOW), d.recurrence)
        assertNotNull(ScheduleReading(form.copy(account = "usd"), null, accounts, emptyList(), null).targetError)
    }

    @Test
    fun `says what is missing, and editing does not ask for the amount`() {
        val empty = ScheduleReading(ScheduleForm(dates = datesOf(null, NOW)), null, accounts, emptyList(), null)
        assertNotNull(empty.nameError)
        assertNotNull(empty.amountError)
        assertFalse(empty.isReady)
        val s = schedule(next = NextOccurrence("2027-02-05", 90_00))
        val form = formOf(s, NOW)
        val read = ScheduleReading(form, s, accounts, emptyList(), null)
        assertTrue(read.isReady)
        assertEquals(s.recurrence, read.data().recurrence)
        assertNotNull(ScheduleReading(form.copy(dates = form.dates.copy(until = "2027-01-01")), s, accounts, emptyList(), null).untilError)
        assertNotNull(ScheduleReading(form.copy(dates = DatesForm(FrequencyUnit.Day, "400", NOW, false, null)), s, accounts, emptyList(), null).everyError)
    }

    @Test
    fun `answers are sent as the server reads them`() {
        fun text(x: Resolution) = json.encodeToString(Resolution.serializer(), x)
        assertEquals("""{"action":"record","date":"$NOW","amount":100,"update_price":false}""", text(Resolution.Record(NOW, 100, false)))
        assertEquals("""{"action":"link","transaction_id":"t","update_price":true}""", text(Resolution.Link("t", true)))
        assertEquals("""{"action":"skip"}""", text(Resolution.Skip))
    }
}
