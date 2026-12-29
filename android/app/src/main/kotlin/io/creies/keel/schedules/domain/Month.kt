package io.creies.keel.schedules.domain

import io.creies.keel.core.format.dayAndMonth
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction

/** What asks for an answer, what is coming and what already happened. */
enum class DayState(val label: String) { Due(tr("Por confirmar")), Upcoming(tr("Programado")), Recorded(tr("Registrado")) }

/** What there is on a day. */
data class DayThings(val coming: List<CalendarItem> = emptyList(), val recorded: List<Transaction> = emptyList()) {
    val states: List<DayState>
        get() = listOfNotNull(
            DayState.Recorded.takeIf { recorded.isNotEmpty() },
            DayState.Upcoming.takeIf { coming.any { it.status == CalendarStatus.Upcoming } },
            DayState.Due.takeIf { coming.any { it.status == CalendarStatus.Due } },
        )
}

private val MOVEMENTS = setOf(TransactionKind.Expense, TransactionKind.Income, TransactionKind.Transfer)

/**
 * What is scheduled and what is recorded, by day. What a schedule already recorded is among the transactions, with the
 * date it really had: its item of the calendar is left out so it is not seen twice.
 */
fun thingsByDay(items: List<CalendarItem>, transactions: List<Transaction>): Map<String, DayThings> {
    val coming = items.filter { it.status != CalendarStatus.Recorded }.sortedBy { it.status != CalendarStatus.Due }.groupBy { it.date }
    val recorded = transactions.filter { it.kind in MOVEMENTS }.groupBy { it.date }
    return (coming.keys + recorded.keys).associateWith { DayThings(coming[it].orEmpty(), recorded[it].orEmpty()) }
}

/**
 * The transactions of a month: what Keel answered, and without a connection also the recent ones kept here. With what
 * is still to be sent. `null` while there is nothing to show.
 */
fun monthTransactions(month: String, asked: List<Transaction>?, recent: List<Transaction>?, queued: List<Queued>, isOnline: Boolean): List<Transaction>? {
    val prefix = month.take(8)
    val known = if (isOnline || (asked == null && recent == null)) asked
    else (recent.orEmpty().filter { it.date.startsWith(prefix) } + asked.orEmpty()).distinctBy { it.id }
    if (known == null) return null
    val changed = queued.filter { it.theirs == null }.mapTo(HashSet()) { it.id }
    val waiting = queued.filter { it.isWaiting && it.input.date.startsWith(prefix) }.map { asTransaction(it.input) }
    return known.filter { it.id !in changed } + waiting
}

/** `5 de enero: 1 programado, 2 registrados`. */
fun dayLabel(date: String, things: DayThings?): String {
    val due = things?.coming?.count { it.status == CalendarStatus.Due } ?: 0
    val upcoming = (things?.coming?.size ?: 0) - due
    val recorded = things?.recorded?.size ?: 0
    val parts = listOfNotNull(
        tr("{count} por confirmar", "count" to due).takeIf { due > 0 },
        pluralize(upcoming, "programado").takeIf { upcoming > 0 },
        pluralize(recorded, "registrado").takeIf { recorded > 0 },
    )
    return if (parts.isEmpty()) dayAndMonth(date) else "${dayAndMonth(date)}: ${parts.joinToString(", ")}"
}
