package io.creies.keel.schedules

import io.creies.keel.core.format.Currency
import io.creies.keel.schedules.domain.CalendarFlow
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.CalendarStatus
import io.creies.keel.schedules.domain.DayState
import io.creies.keel.schedules.domain.DayThings
import io.creies.keel.schedules.domain.dayLabel
import io.creies.keel.schedules.domain.gridDays
import io.creies.keel.schedules.domain.inMonth
import io.creies.keel.schedules.domain.monthStep
import io.creies.keel.schedules.domain.monthTransactions
import io.creies.keel.schedules.domain.thingsByDay
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private fun item(name: String, status: CalendarStatus) = CalendarItem(
    "2027-01-05", CalendarSource.Schedule, name, name, TransactionKind.Expense, CalendarFlow.Pay, 100, Currency.COP, status, onCard = false, estimated = false,
)

private fun input(id: String, date: String = "2027-01-05") = TransactionInput(id, date, TransactionKind.Expense, "a", amount = 100)
private fun transaction(id: String, date: String = "2027-01-05") = asTransaction(input(id, date))

class MonthTest {
    @Test
    fun `what a schedule recorded is only seen as a transaction`() {
        val items = listOf(item("rent", CalendarStatus.Recorded), item("gym", CalendarStatus.Upcoming), item("power", CalendarStatus.Due))
        val day = thingsByDay(items, listOf(transaction("rent"))).getValue("2027-01-05")
        assertEquals(listOf("power", "gym"), day.coming.map { it.id })
        assertEquals(listOf("rent"), day.recorded.map { it.id })
        assertEquals(listOf(DayState.Recorded, DayState.Upcoming, DayState.Due), day.states)
        assertEquals("5 de enero: 1 por confirmar, 1 programado, 1 registrado", dayLabel("2027-01-05", day))
    }

    @Test
    fun `with a connection it is what Keel answered and what is still to be sent`() {
        val queued = listOf(Queued("new", input("new"), "1"), Queued("gone", input("gone"), "1", discarded = true))
        val list = monthTransactions("2027-01-01", listOf(transaction("a"), transaction("gone")), listOf(transaction("b")), queued, isOnline = true)
        assertEquals(listOf("a", "new"), list?.map { it.id })
        assertNull(monthTransactions("2027-01-01", null, listOf(transaction("b")), queued, isOnline = true))
    }

    @Test
    fun `without a connection the recent ones of the month are there too`() {
        val recent = listOf(transaction("b"), transaction("other", "2027-02-01"))
        assertEquals(listOf("b"), monthTransactions("2027-01-01", null, recent, emptyList(), isOnline = false)?.map { it.id })
        assertEquals(listOf("b", "a"), monthTransactions("2027-01-01", listOf(transaction("a")), recent, emptyList(), isOnline = false)?.map { it.id })
    }

    @Test
    fun `the days beside the month come from their own months`() {
        fun day(id: String) = DayThings(recorded = listOf(transaction(id)))
        val months = mapOf(
            "2026-11-01" to mapOf("2026-11-29" to day("far"), "2026-11-30" to day("before")),
            "2026-12-01" to mapOf("2026-12-31" to day("own")),
            "2027-01-01" to mapOf("2027-01-03" to day("after"), "2027-01-04" to day("late")),
        )
        val days = gridDays("2026-12-01") { months[it].orEmpty() }
        assertEquals(setOf("2026-11-30", "2026-12-31", "2027-01-03"), days.keys)
        assertEquals(listOf("2026-12-31"), days.keys.filter { inMonth(it, "2026-12-01") })
    }

    @Test
    fun `a finger goes to the next month up or to the left`() {
        assertEquals(listOf(1L, -1L, 1L, -1L), listOf(0f to -90f, 0f to 90f, -90f to 10f, 90f to 10f).map { monthStep(it.first, it.second, 56f) })
        assertEquals(0L, monthStep(10f, -30f, 56f))
    }
}
