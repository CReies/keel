package io.creies.keel.schedules

import io.creies.keel.Keel
import io.creies.keel.api.Candidate
import io.creies.keel.api.Resolution
import io.creies.keel.api.Schedule
import io.creies.keel.api.ScheduleStatus
import io.creies.keel.offline.Occurrence
import io.creies.keel.transactions.HERE

/** Answers a date, with a way back while it only affects that date. */
suspend fun answer(keel: Keel, s: Schedule, due: String, r: Resolution) {
    keel.agenda.saw(keel.client.schedules.answer(s.id, due, r))
    val said = when (r) {
        is Resolution.Record -> "registrado"
        is Resolution.Link -> "enlazado"
        Resolution.Skip -> "omitido"
    }
    val changesPrice = r is Resolution.Link && r.updatePrice
    keel.notify("${s.name} $said", if (changesPrice) null else suspend { reopen(keel, s, due) })
}

suspend fun reopen(keel: Keel, s: Schedule, due: String) {
    keel.agenda.saw(keel.client.schedules.reopen(s.id, due))
    keel.notify("${s.name}: fecha abierta de nuevo")
}

/** Records a date, also without a connection. `others` are the similar ones the user already saw. */
suspend fun confirm(keel: Keel, s: Schedule, due: String, date: String, amount: Long, updatePrice: Boolean, others: List<String>) {
    val input = inputOf(s, due, date, amount)
    val o = Occurrence(s.id, due, updatePrice, others)
    val saved = keel.outbox.confirm(input, o)
    if (saved != null) keel.agenda.saw(saved)
    keel.notify(
        if (saved != null) "${s.name} registrado" else HERE,
        if (updatePrice) null else suspend {
            if (saved != null) reopen(keel, s, due)
            else {
                keel.outbox.takeBack(input, o)
                keel.notify("${s.name} sin registrar")
            }
        },
    )
}

/** The amount of a similar one becomes the price only in a subscription, where another amount is a new price. */
fun linkTo(s: Schedule, due: String, c: Candidate): Resolution.Link {
    val expected = s.pending.find { it.date == due }?.amount ?: s.amount
    return Resolution.Link(c.transactionId, s.subscription && c.amount != expected)
}

suspend fun setStatus(keel: Keel, s: Schedule, status: ScheduleStatus) {
    keel.agenda.saw(keel.client.schedules.changeStatus(s, status))
    val said = when (status) {
        ScheduleStatus.Active -> "activo de nuevo"
        ScheduleStatus.Paused -> "en pausa"
        ScheduleStatus.Cancelled -> "cancelado"
    }
    keel.notify("${s.name} $said")
}
