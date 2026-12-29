package io.creies.keel.schedules.data

import io.creies.keel.cards.data.CardsApi
import io.creies.keel.cards.domain.CardSettings
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.CardView
import io.creies.keel.cards.domain.StatementInput
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import io.creies.keel.schedules.domain.Calendar
import io.creies.keel.schedules.domain.Reminder
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleData
import io.creies.keel.schedules.domain.ScheduleDetail
import io.creies.keel.schedules.domain.ScheduleList
import io.creies.keel.schedules.domain.answeredIn
import io.creies.keel.schedules.domain.remindersOf
import io.creies.keel.schedules.domain.withQueued
import io.creies.keel.transactions.data.MonthTransactions
import io.creies.keel.transactions.data.TransactionsClient
import io.creies.keel.transactions.domain.Queued
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.builtins.ListSerializer

/** How far «pronto» goes, as in the web. */
const val SOON_DAYS = 15

/** The cards, the schedules and the calendar. All of it stays on the phone, to see it without a connection. */
class Agenda(
    store: Store, private val scheduleApi: SchedulesClient, private val cardApi: CardsApi, transactionApi: TransactionsClient,
    private val queued: StateFlow<List<Queued>>, scope: CoroutineScope,
) {
    private val keptSoon = Kept(store, "soon", Calendar.serializer()) { today().let { scheduleApi.calendar(it, addDays(it, SOON_DAYS.toLong())) } }
    private val keptSchedules = Kept(store, "schedules", ScheduleList.serializer()) { scheduleApi.schedules() }
    private val keptCards = Kept(store, "cards", ListSerializer(CardSummary.serializer())) { cardApi.cards() }
    private val keptViews = KeptEach(store, "card", CardView.serializer()) { cardApi.card(it) }
    private val keptDetails = KeptEach(store, "schedule", ScheduleDetail.serializer()) { scheduleApi.schedule(it) }
    private val keptMonths = KeptEach(store, "month", Calendar.serializer(), { it in listOf(monthOffset(today(), 0), monthOffset(today(), 1)) }) {
        scheduleApi.calendar(it, addDays(monthOffset(it, 1), -1))
    }

    // With what is still to be sent already answered or paid. They are ready before a screen asks: nothing jumps when it opens.
    val soon = combine(keptSoon.value, queued) { c, q -> c?.let { withQueued(it, q, today()) } }.stateIn(scope, SharingStarted.Eagerly, null)
    val cards = combine(keptCards.value, queued) { l, q -> l?.map { withQueued(it, q, today()) } }.stateIn(scope, SharingStarted.Eagerly, null)
    val schedules = combine(keptSchedules.value, queued) { l, q ->
        val answered = answeredIn(q)
        l?.copy(schedules = l.schedules.map { withQueued(it, answered) })
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** What was recorded in them. Only the calendar asks for it: nothing of it is read when the app opens. */
    val recorded = MonthTransactions(store, transactionApi)

    /** By their first day. */
    val months = combine(keptMonths.value, queued) { all, q -> all.mapValues { withQueued(it.value, q, today()) } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** By their account. */
    val views: StateFlow<Map<String, CardView>> = keptViews.value
    val details: StateFlow<Map<String, ScheduleDetail>> = keptDetails.value

    fun restore() {
        restoreFirst()
        keptViews.restore()
        keptMonths.restore()
        keptDetails.restore()
    }

    /** What the first screen and the reminders show. */
    fun restoreFirst() {
        keptSoon.restore()
        keptSchedules.restore()
        keptCards.restore()
    }

    suspend fun refreshFirst() {
        keptSoon.refresh()
        keptSchedules.refresh()
        keptCards.refresh()
    }

    /** One at a time, like the rest. Only what is seen without a connection: the other months wait until they are opened. */
    suspend fun refreshRest() {
        val ids = keptCards.value.value.orEmpty().map { it.accountId }
        ids.forEach { keptViews.refresh(it) }
        keptViews.keepOnly { it in ids }
        val month = monthOffset(today(), 0)
        keptMonths.refresh(month)
        keptMonths.refresh(monthOffset(month, 1))
        val known = keptSchedules.value.value?.schedules.orEmpty().mapTo(HashSet()) { it.id }
        keptDetails.keepOnly { it in known }
    }

    suspend fun configure(id: String, settings: CardSettings) = saw(cardApi.configure(id, settings))
    suspend fun recordCosts(id: String, cutoff: String) = saw(cardApi.recordCosts(id, cutoff))
    suspend fun statement(id: String, cutoff: String, input: StatementInput?) {
        val result = if (input == null) cardApi.forgetStatement(id, cutoff) else cardApi.typeStatement(id, cutoff, input)
        saw(result)
    }

    suspend fun simulate(id: String, amount: Long, date: String, target: String?) = cardApi.simulate(id, amount, date, target)

    suspend fun changePrice(schedule: Schedule, amount: Long, from: String) = saw(scheduleApi.changePrice(schedule, amount, from))

    suspend fun save(schedule: Schedule?, id: String, data: ScheduleData, amount: Long?) {
        val changed = if (schedule == null) scheduleApi.schedule(id, data, amount!!) else scheduleApi.reschedule(schedule.id, data, schedule.version)
        saw(changed)
    }

    suspend fun delete(schedule: Schedule) {
        scheduleApi.deleteSchedule(schedule)
        forget(schedule)
    }

    suspend fun refreshDetail(id: String) = keptDetails.refresh(id)
    suspend fun refreshMonth(month: String) = keptMonths.refresh(month)

    /** What Keel answered to a change. */
    fun saw(d: ScheduleDetail) {
        keptDetails.put(d.schedule.id, d)
        keptSchedules.change { all ->
            val isNew = all.schedules.none { it.id == d.schedule.id }
            all.copy(schedules = if (isNew) all.schedules + d.schedule else all.schedules.map { if (it.id == d.schedule.id) d.schedule else it })
        }
    }

    fun saw(v: CardView) {
        keptViews.put(v.summary.accountId, v)
        keptCards.change { all -> all.map { if (it.accountId == v.summary.accountId) v.summary else it } }
    }

    /** One that was waiting arrived. If the connection is lost before asking again, it must not look unpaid. */
    fun arrived(q: Queued) {
        val now = today()
        val one = listOf(q)
        keptSoon.change { withQueued(it, one, now) }
        keptMonths.change { withQueued(it, one, now) }
        keptCards.change { all -> all.map { withQueued(it, one, now) } }
        val answered = answeredIn(one)
        if (answered.isNotEmpty()) keptSchedules.change { all -> all.copy(schedules = all.schedules.map { withQueued(it, answered) }) }
    }

    /** What the user has to pay by hand these days, and has not. */
    fun reminders(): List<Reminder> {
        val now = today()
        val c = keptSoon.value.value ?: return emptyList()
        return remindersOf(withQueued(c, queued.value, now), keptSchedules.value.value?.schedules.orEmpty(), now)
    }

    fun forget(s: Schedule) = keptSchedules.change { all -> all.copy(schedules = all.schedules.filter { it.id != s.id }) }

    fun forget() {
        listOf(keptSoon, keptSchedules, keptCards).forEach { it.forget() }
        listOf(keptViews, keptDetails, keptMonths).forEach { it.forget() }
        recorded.forget()
    }
}
