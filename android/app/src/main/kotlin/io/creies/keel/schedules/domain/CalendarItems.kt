package io.creies.keel.schedules.domain

import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.dayAndMonth
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.roundIn
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.entriesOf
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

/** The same rules as `web/src/schedules/model.ts`. */

private fun namesOf(u: FrequencyUnit): Pair<String, String>? = when (u) {
    FrequencyUnit.Day -> tr("día") to tr("días")
    FrequencyUnit.Week -> tr("semana") to tr("semanas")
    FrequencyUnit.Month -> tr("mes") to tr("meses")
    FrequencyUnit.Year -> tr("año") to tr("años")
    FrequencyUnit.Once, FrequencyUnit.HalfMonth -> null
}

/** What is asked about the number, if the unit admits one. */
fun everyLabel(u: FrequencyUnit): String? = when (u) {
    FrequencyUnit.Day -> tr("Cada cuántos días")
    FrequencyUnit.Week -> tr("Cada cuántas semanas")
    FrequencyUnit.Month -> tr("Cada cuántos meses")
    FrequencyUnit.Year -> tr("Cada cuántos años")
    else -> null
}

private fun dayIn(date: String) = date.takeLast(2).toInt()
private fun isMonthEnd(date: String) = addDays(date, 1).endsWith("-01")

/** `Cada mes, el día 5`, `El 15 y el último día de cada mes`. */
fun frequencyText(r: Recurrence): String {
    val day = dayIn(r.start)
    if (r.unit == FrequencyUnit.HalfMonth) {
        val (early, late) = if (r.monthEnd) 15 to 31 else if (day > 15) min(day - 15, 15) to day else day to day + 15
        return if (late == 31) tr("El {day} y el último día de cada mes", "day" to early) else tr("El {day} y el {day2} de cada mes", "day" to early, "day2" to late)
    }
    val (one, many) = namesOf(r.unit) ?: return tr("Una sola vez")
    val base = if (r.every == 1) tr("Cada {one}", "one" to one) else tr("Cada {every} {many}", "every" to r.every, "many" to many)
    return when (r.unit) {
        FrequencyUnit.Month -> if (r.monthEnd || day == 31) tr("{often}, el último día", "often" to base) else tr("{often}, el día {day}", "often" to base, "day" to day)
        FrequencyUnit.Year -> if (r.monthEnd) tr("{often}, el último día de febrero", "often" to base) else tr("{often}, el {date}", "often" to base, "date" to dayAndMonth(r.start))
        else -> base
    }
}

/** The question about the end of the month, only when the date leaves a doubt. */
fun monthEndQuestion(unit: FrequencyUnit, start: String): String? {
    val last = isMonthEnd(start)
    return when (unit) {
        FrequencyUnit.HalfMonth -> tr("El 15 y el último día del mes").takeIf { last || dayIn(start) == 15 }
        FrequencyUnit.Month -> tr("Siempre el último día del mes").takeIf { last && dayIn(start) < 31 }
        FrequencyUnit.Year -> tr("Siempre el último día de febrero").takeIf { last && start.substring(5, 7) == "02" }
        else -> null
    }
}

/** What is typed about the dates. */
@Serializable
data class DatesForm(val unit: FrequencyUnit, val every: String, val start: String, val monthEnd: Boolean, val until: String?)

/** Starts from the next date and not from the first one, which may be years behind. */
fun datesOf(s: Schedule?, today: String): DatesForm {
    if (s == null) return DatesForm(FrequencyUnit.Month, "1", today, monthEnd = false, until = null)
    val r = s.recurrence
    return DatesForm(
        unit = r.unit,
        every = r.every.toString(),
        start = s.pending.firstOrNull()?.date ?: s.next?.date ?: r.start,
        // A 31 seen from April is a 30: it still is the last day.
        monthEnd = r.monthEnd || (r.unit == FrequencyUnit.Month && dayIn(r.start) == 31),
        until = r.until,
    )
}

fun everyOf(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..366 }

/** Without changes in the dates, the original ones are sent: the 31st is not lost by editing in February. */
fun recurrenceOf(d: DatesForm, initial: DatesForm, s: Schedule?): Recurrence? {
    val until = d.until.takeIf { d.unit != FrequencyUnit.Once }
    if (s != null && d.copy(until = null) == initial.copy(until = null)) return s.recurrence.copy(until = until)
    val every = if (everyLabel(d.unit) != null) everyOf(d.every) ?: return null else 1
    return Recurrence(d.start, d.unit, every, d.monthEnd && monthEndQuestion(d.unit, d.start) != null, until)
}

/** How much it went up, in whole percent. Never zero. */
fun percentUp(previous: Long, amount: Long): Int = max(1, ((amount - previous) * 100.0 / previous).roundToInt())

/** An average does not need cents where a unit is worth little. */
fun rounded(value: Long, currency: Currency): Long = if (currency == Currency.COP) (value / 100.0).roundToLong() * 100 else roundIn(value, currency)

/** The weeks of a month from Monday to Sunday. `null` outside the month. */
fun weeksOf(month: String): List<List<String?>> {
    val length = daysBetween(month, monthOffset(month, 1))
    val lead = LocalDate.parse(month).dayOfWeek.value - 1
    val cells = List<String?>(lead) { null } + List(length) { addDays(month, it.toLong()) }
    return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

/** The transaction Keel will create for a date. Only to show it meanwhile. */
fun inputOf(s: Schedule, due: String, date: String, amount: Long) = TransactionInput(
    id = Occurrence(s.id, due).id,
    date = date,
    kind = s.kind,
    accountId = s.accountId,
    toAccountId = s.toAccountId,
    amount = amount,
    categoryId = s.categoryId,
    description = s.name,
    chargesGmf = s.chargesGmf,
)

/** The dates already confirmed on this phone, by schedule and day. */
fun answeredIn(queued: List<Queued>): Set<Pair<String, String>> =
    queued.filter { !it.discarded }.mapNotNullTo(HashSet()) { q -> q.occurrence?.let { it.schedule to it.due } }

/** Without the dates already confirmed on this phone. */
fun withQueued(s: Schedule, answered: Set<Pair<String, String>>): Schedule =
    if (s.pending.none { (s.id to it.date) in answered }) s else s.copy(pending = s.pending.filter { (s.id to it.date) !in answered })

/** What is still to be sent to a card: what it is paid, and how its debt moves with everything. */
class CardChange(val paid: Long, val net: Long)

fun changeOf(card: String, queued: List<Queued>, today: String): CardChange {
    var paid = 0L
    var net = 0L
    for (q in queued.filter { it.isWaiting }) {
        for (e in entriesOf(q.input)) {
            if (e.accountId != card || (e.date ?: q.input.date) > today) continue
            net += e.amount
            if (q.input.toAccountId == card) paid += e.amount
        }
    }
    return CardChange(paid, net)
}

/** A card with what is still to be sent: nobody pays twice because Keel has not heard of the first time. */
fun withQueued(c: CardSummary, queued: List<Queued>, today: String): CardSummary {
    val change = changeOf(c.accountId, queued, today)
    if (change.net == 0L && change.paid == 0L) return c
    val pending = c.status?.let { max(0, it.minimumPending - change.paid) } ?: 0
    return c.copy(
        debt = c.debt - change.net,
        status = c.status?.let {
            it.copy(
                available = (it.available + change.net).coerceIn(0, max(it.limit, it.available)),
                minimumPending = pending,
                due = it.due.takeIf { pending > 0 },
                overdue = it.overdue && pending > 0,
            )
        },
    )
}

/** A calendar with what is still to be sent already answered, also in its totals. */
fun withQueued(c: Calendar, queued: List<Queued>, today: String): Calendar {
    if (queued.none { it.isWaiting }) return c
    val answered = answeredIn(queued)
    val paid = HashMap<String, Long>()
    val less = HashMap<Currency, Pair<Long, Long>>()
    fun take(i: CalendarItem, amount: Long) {
        if (i.onCard) return
        val (pay, receive) = less[i.currency] ?: (0L to 0L)
        less[i.currency] = when (i.flow) {
            CalendarFlow.Pay -> pay + amount to receive
            CalendarFlow.Receive -> pay to receive + amount
            CalendarFlow.Move -> pay to receive
        }
    }
    fun settle(i: CalendarItem): CalendarItem? {
        if (i.status == CalendarStatus.Recorded) return i
        if (i.source == CalendarSource.Schedule && (i.id to i.date) in answered) {
            take(i, i.amount)
            return i.copy(status = CalendarStatus.Recorded)
        }
        // The estimated ones are of cutoffs to come: a payment made today is not for them.
        if (i.source == CalendarSource.Card && !i.estimated) {
            val left = paid.getOrPut(i.id) { changeOf(i.id, queued, today).paid }
            val part = min(left, i.amount)
            if (part <= 0) return i
            paid[i.id] = left - part
            take(i, part)
            return if (part == i.amount) null else i.copy(amount = i.amount - part)
        }
        return i
    }
    val overdue = c.overdue.mapNotNull(::settle)
    val items = c.items.mapNotNull(::settle)
    return Calendar(
        overdue = overdue.filter { it.status != CalendarStatus.Recorded },
        items = items,
        totals = c.totals.map { t -> less[t.currency]?.let { (pay, receive) -> CalendarTotal(t.currency, max(0, t.toPay - pay), max(0, t.toReceive - receive)) } ?: t },
    )
}

/** What has to be paid soon, or answered. Income only shows up if it waits for an answer or does not come from a schedule. */
fun soonItems(c: Calendar): List<CalendarItem> = (c.overdue + c.items).filter {
    it.status == CalendarStatus.Due || (it.status == CalendarStatus.Upcoming && (it.flow != CalendarFlow.Receive || it.source != CalendarSource.Schedule))
}

/** Something to remember this morning. */
data class Reminder(val item: CalendarItem, /** `Mañana`, `Hoy` or `Ayer`. */ val day: String)

/**
 * What the user has to pay by hand: the day before, the same day and, for a card, also the day after, when it starts to cost.
 * What Keel records on its own or is charged to a card asks for nothing.
 */
fun remindersOf(c: Calendar, schedules: List<Schedule>, today: String): List<Reminder> {
    val automatic = schedules.filter { it.automatic }.mapTo(HashSet()) { it.id }
    return (c.overdue + c.items).mapNotNull { i ->
        if (i.status == CalendarStatus.Recorded || i.flow != CalendarFlow.Pay || i.onCard) return@mapNotNull null
        // Once its date arrives without being recorded, it was because of a doubt: that is for the user.
        if (i.source == CalendarSource.Schedule && i.id in automatic && i.status != CalendarStatus.Due) return@mapNotNull null
        when (daysBetween(today, i.date)) {
            1 -> Reminder(i, tr("Mañana"))
            0 -> Reminder(i, tr("Hoy"))
            -1 -> if (i.source == CalendarSource.Card) Reminder(i, tr("Ayer")) else null
            else -> null
        }
    }
}
