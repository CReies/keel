package io.creies.keel.schedules.data

import io.creies.keel.core.language.tr
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleStatus
import io.creies.keel.schedules.domain.inputOf
import io.creies.keel.session.Session
import io.creies.keel.transactions.data.HERE
import io.creies.keel.transactions.domain.Occurrence

/** Answers a date, with a way back while it only affects that date. */
suspend fun answer(session: Session, s: Schedule, due: String, r: Resolution) {
    session.agenda.saw(session.client.schedules.answer(s.id, due, r))
    val said = when (r) {
        is Resolution.Record -> tr("{name} registrado", "name" to s.name)
        is Resolution.Link -> tr("{name} enlazado", "name" to s.name)
        Resolution.Skip -> tr("{name} omitido", "name" to s.name)
    }
    val changesPrice = r is Resolution.Link && r.updatePrice
    session.notices.say(said, if (changesPrice) null else suspend { reopen(session, s, due) })
}

suspend fun reopen(session: Session, s: Schedule, due: String) {
    session.agenda.saw(session.client.schedules.reopen(s.id, due))
    session.notices.say(tr("{name}: fecha abierta de nuevo", "name" to s.name))
}

/** Records a date, also without a connection. `others` are the similar ones the user already saw. */
suspend fun confirm(session: Session, s: Schedule, due: String, date: String, amount: Long, updatePrice: Boolean, others: List<String>) {
    val input = inputOf(s, due, date, amount)
    val o = Occurrence(s.id, due, updatePrice, others)
    val saved = session.outbox.confirm(input, o)
    if (saved != null) session.agenda.saw(saved)
    session.notices.say(
        if (saved != null) tr("{name} registrado", "name" to s.name) else HERE,
        if (updatePrice) null else suspend {
            if (saved != null) reopen(session, s, due)
            else {
                session.outbox.takeBack(input, o)
                session.notices.say(tr("{name} sin registrar", "name" to s.name))
            }
        },
    )
}

/** The amount of a similar one becomes the price only in a subscription, where another amount is a new price. */
fun linkTo(s: Schedule, due: String, c: Candidate): Resolution.Link {
    val expected = s.pending.find { it.date == due }?.amount ?: s.amount
    return Resolution.Link(c.transactionId, s.subscription && c.amount != expected)
}

suspend fun setStatus(session: Session, s: Schedule, status: ScheduleStatus) {
    session.agenda.saw(session.client.schedules.changeStatus(s, status))
    val said = when (status) {
        ScheduleStatus.Active -> tr("{name} activo de nuevo", "name" to s.name)
        ScheduleStatus.Paused -> tr("{name} en pausa", "name" to s.name)
        ScheduleStatus.Cancelled -> tr("{name} cancelado", "name" to s.name)
    }
    session.notices.say(said)
}
