package io.creies.keel.transactions.data

import io.creies.keel.core.language.tr
import io.creies.keel.session.Session
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind

private val SAVED = mapOf(
    TransactionKind.Expense to tr("Gasto guardado"),
    TransactionKind.Income to tr("Ingreso guardado"),
    TransactionKind.Transfer to tr("Transferencia guardada"),
    TransactionKind.Adjustment to tr("Ajuste guardado"),
    TransactionKind.Opening to tr("Saldo inicial guardado"),
)

val HERE = tr("Guardado en este celular. Se envía cuando haya conexión")

/** Saves what the form says, where it belongs. */
suspend fun send(session: Session, form: Form, input: TransactionInput, added: List<NewFile>, removed: List<String>) {
    val said = SAVED.getValue(input.kind)
    val original = form.original
    var id = input.id
    if (original == null || form.proposal || form.isWaiting) session.files.hold(id, added)
    when {
        form.proposal -> {
            // A correction of the Banker is saved in the transaction it corrects.
            id = session.client.assistant.confirm(input.id, input).id
            session.notices.say(said)
        }
        form.isWaiting -> {
            session.outbox.rewrite(input)
            session.notices.say(HERE)
        }
        original != null -> {
            session.client.transactions.replace(input, original.version)
            session.notices.say(said)
        }
        else -> record(session, input, form.notice)
    }
    session.changeFiles(id, added, removed)
}

/** A new one, that can be undone. If it comes from a notification of the bank, undoing it leaves it to be reviewed again. */
suspend fun record(session: Session, input: TransactionInput, notice: String? = null) {
    val saved = session.outbox.record(input)
    val next = notice?.let { session.bank.settle(it, input) }
    session.notices.say(listOfNotNull(if (saved != null) SAVED.getValue(input.kind) else HERE, next).joinToString(". ")) {
        if (saved != null) session.client.transactions.delete(saved.id, saved.version) else session.outbox.takeBack(input)
        if (notice != null) session.inbox.reopen(notice)
        session.notices.say(tr("{name} sin guardar", "name" to input.kind.label))
    }
}

suspend fun remove(session: Session, m: Transaction, waiting: Boolean) {
    if (waiting) {
        session.outbox.discard(m.id)
        session.notices.say(tr("Movimiento descartado"))
        return
    }
    session.client.transactions.delete(m.id, m.version)
    session.notices.say(tr("Movimiento eliminado")) {
        session.client.transactions.restore(m.id)
        session.notices.say(tr("Movimiento recuperado"))
    }
}
